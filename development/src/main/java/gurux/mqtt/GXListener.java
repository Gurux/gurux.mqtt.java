// --------------------------------------------------------------------------
// Gurux Ltd
//
// Copyright (c) Gurux Ltd.
//
// This file is part of Gurux Device Framework.
//
// Commit: $Format:%H$
// Date:   $Format:%cI$
//
// This software is available under either of the following licenses:
//
// 1. GNU General Public License, version 2 only (GPL-2.0-only).
//    See the LICENSE file included with this distribution.
//
// 2. A commercial license granted by Gurux Ltd under a separate written
//    agreement. Use under this option requires a valid commercial license
//    and is governed by the terms of that agreement.
//
// If you have not obtained a commercial license from Gurux Ltd,
// use of this software is governed by GPL-2.0-only.
//
// Commercial licensing: https://www.gurux.fi/
//
// SPDX-License-Identifier: GPL-2.0-only OR LicenseRef-Gurux-Commercial
// --------------------------------------------------------------------------

package gurux.mqtt;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.Semaphore;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.eclipse.paho.client.mqttv3.IMqttActionListener;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.IMqttToken;
import org.eclipse.paho.client.mqttv3.MqttCallback;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import com.google.gson.Gson;
import gurux.common.GXCommon;
import gurux.common.GXMediaBase.ReceiveBuffer;
import gurux.common.ReceiveEventArgs;
import gurux.common.ReceiveParameters;
import gurux.common.TraceEventArgs;
import gurux.common.enums.TraceLevel;
import gurux.common.enums.TraceTypes;

/**
 * Owns one MQTT session's reply correlation and ordered receive dispatch.
 * Broker acknowledgements never satisfy bridge control replies. Stopped or old
 * listeners cannot signal a later session. Application events run off Paho's
 * callback thread, with a bounded backlog and no lifecycle lock held.
 */
class GXListener implements MqttCallback, IMqttActionListener {
    /** Session receive storage; never follows a reopened connection. */
    private final ReceiveBuffer receiveBuffer;
    /** Owning component. */
    final GXMqtt parentMedia;
    /** Exact response topic, or null before the first connection is acquired. */
    private final String responseTopic;
    /** Expected bridge sender, captured before opening. */
    private final String bridgeTopic;
    /** Indicates that no more replies or data are accepted. */
    private final AtomicBoolean stopped = new AtomicBoolean();
    /** Protects request IDs and pending replies; never surrounds callbacks. */
    private final Object repliesLock = new Object();
    /** Bounded history of accepted wire identifiers for delayed data replies. */
    private final ArrayDeque<Integer> history = new ArrayDeque<>();
    /** Identifiers still valid for data replies from this session. */
    private final Set<Integer> accepted = new HashSet<>();
    /** Pending bridge control acknowledgements indexed by wire request ID. */
    private final Map<Integer, PendingReply> replies = new HashMap<>();

    /** Limits pending payloads to 16 MiB and charges small frames at least 4 KiB. */
    private final Semaphore inputBudget = new Semaphore(16 * 1024 * 1024);

    /** Serializes data events away from MQTT callback dispatch. */
    private final ThreadPoolExecutor incoming = new ThreadPoolExecutor(0, 1, 1,
            TimeUnit.SECONDS, new LinkedBlockingQueue<Runnable>(), runnable -> {
                Thread thread = new Thread(runnable, "GXMqtt-receive");
                thread.setDaemon(true);
                return thread;
            });

    /**
     * Creates an idle listener before the component has a native client.
     * @param parent component owning the receive buffer
     */
    GXListener(final GXMqtt parent) {
        this(parent, null, null);
    }

    /**
     * Creates a listener for one immutable response-topic/bridge identity.
     * @param parent owning media
     * @param responseTopic exact client response topic
     * @param bridgeTopic expected bridge sender
     */
    GXListener(final GXMqtt parent, final String responseTopic, final String bridgeTopic) {
        parentMedia = parent;
        receiveBuffer = parent.getSyncBase();
        this.responseTopic = responseTopic;
        this.bridgeTopic = bridgeTopic;
    }

    /**
     * Allocates a nonzero 16-bit ID and remembers up to 256 recent requests.
     * @return next wire identifier
     */
    int getMessageId() {
        synchronized (repliesLock) {
            int messageId = parentMedia.nextMessageId();
            accepted.add(messageId);
            history.addLast(messageId);
            if (history.size() > 256) {
                accepted.remove(history.removeFirst());
            }
            return messageId;
        }
    }

    /**
     * Registers an expected bridge acknowledgement before publishing the command.
     * @param id request identifier
     * @param type expected OPEN or CLOSE reply
     * @return internal future completing with null on the matching acknowledgement
     */
    CompletableFuture<Void> expect(final int id, final byte type) {
        PendingReply reply = new PendingReply(type);
        synchronized (repliesLock) {
            if (stopped.get()) {
                reply.completion.completeExceptionally(new java.util.concurrent.CancellationException());
            } else {
                replies.put(id, reply);
            }
        }
        return reply.completion;
    }

    /**
     * Removes an acknowledged or timed-out control exchange.
     * @param id completed request identifier
     */
    void forget(final int id) {
        synchronized (repliesLock) {
            replies.remove(id);
        }
    }

    /** Stops this listener and wakes control waits without failing ordinary closed receives. */
    void stop() {
        terminate(new java.util.concurrent.CancellationException());
    }

    /** Waits for dispatch termination after shutdown without losing interruption. */
    void awaitStopped() {
        boolean interrupted = false;
        while (!incoming.isTerminated()) {
            try {
                incoming.awaitTermination(Long.MAX_VALUE, TimeUnit.NANOSECONDS);
            } catch (InterruptedException ex) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Invalidates replies and dispatch work without invoking callbacks under a lock.
     * @param error reason pending control operations cannot complete
     */
    private void terminate(final Throwable error) {
        if (!stopped.compareAndSet(false, true)) {
            return;
        }
        ArrayList<PendingReply> pending;
        synchronized (repliesLock) {
            pending = new ArrayList<>(replies.values());
            replies.clear();
        }
        for (PendingReply reply : pending) {
            reply.completion.completeExceptionally(error);
        }
        incoming.shutdownNow();
    }

    /**
     * Reports a session-specific failure and wakes buffered receives exceptionally.
     * @param cause transport or protocol failure
     */
    private void fail(final Throwable cause) {
        RuntimeException error = cause instanceof RuntimeException
                ? (RuntimeException) cause : new RuntimeException(
                        GXMessages.get(parentMedia.getLocale(), "BrokerDisconnected"), cause);
        receiveBuffer.setException(error);
        terminate(error);
        parentMedia.listenerFailed(this, error);
    }

    /** {@inheritDoc} */
    @Override
    public void connectionLost(final Throwable cause) {
        if (!stopped.get()) {
            fail(cause);
        }
    }

    /**
     * Publishes bytes through Common's bounded packet matcher and event routing.
     * @param bytes owned received bytes
     * @param sender originating bridge identity
     */
    private void handleReceivedData(final byte[] bytes, final String sender) {
        if (stopped.get() || !parentMedia.ownsListener(this)) {
            return;
        }
        receiveBuffer.record(bytes.length);
        receiveBuffer.appendData(bytes, 0, bytes.length);
        if (parentMedia.getTrace() == TraceLevel.VERBOSE) {
            parentMedia.notifyTrace(new TraceEventArgs(TraceTypes.RECEIVED, bytes));
        }
        if (parentMedia.isSynchronous()) {
            return;
        }
        while (!stopped.get()) {
            ReceiveParameters<byte[]> packet = new ReceiveParameters<>(byte[].class);
            packet.setWaitTime(0);
            Object eop = parentMedia.getEop();
            packet.setEop(eop);
            packet.setAllData(eop == null);
            if (!receiveBuffer.receive(packet)) {
                break;
            }
            parentMedia.notifyReceived(new ReceiveEventArgs(packet.getReply(), sender));
        }
    }

    /**
     * Admits messages in arrival order without blocking MQTT acknowledgements.
     * Budget exhaustion fails the session rather than losing part of a packet.
     * @param bytes owned payload
     * @param sender bridge identity
     * @throws RejectedExecutionException when overloaded or already stopped
     */
    void enqueue(final byte[] bytes, final String sender) {
        final int charge = Math.max(4096, bytes.length);
        if (!inputBudget.tryAcquire(charge)) {
            throw new RejectedExecutionException(
                    GXMessages.get(parentMedia.getLocale(), "IncomingQueueFull"));
        }
        try {
            incoming.execute(() -> {
                try {
                    handleReceivedData(bytes, sender);
                } catch (RuntimeException ex) {
                    fail(ex);
                } finally {
                    inputBudget.release(charge);
                }
            });
        } catch (RejectedExecutionException ex) {
            inputBudget.release(charge);
            throw ex;
        }
    }

    /** {@inheritDoc} */
    @Override
    public void messageArrived(final String topic, final MqttMessage message) {
        if (stopped.get() || !parentMedia.ownsListener(this)
                || responseTopic == null || !responseTopic.equals(topic) || message.isRetained()) {
            return;
        }
        try {
            GXMessage reply = new Gson().fromJson(
                    new String(message.getPayload(), StandardCharsets.UTF_8), GXMessage.class);
            if (reply == null || !java.util.Objects.equals(bridgeTopic, reply.getSender())) {
                return;
            }
            // Java bridges serialize short IDs as signed; C# bridges use ushort.
            int wireId = reply.getId();
            if (wireId < Short.MIN_VALUE || wireId > 65535) {
                return;
            }
            int replyId = wireId & 0xFFFF;
            PendingReply pending;
            boolean known;
            synchronized (repliesLock) {
                pending = replies.get(replyId);
                known = accepted.contains(replyId);
            }
            if (reply.getType() == MessageType.EXCEPTION && (known || replyId == 0)) {
                fail(new RuntimeException(reply.getException()));
            } else if (pending != null && pending.type == reply.getType()) {
                pending.completion.complete(null);
            } else if (known && reply.getType() == MessageType.RECEIVE) {
                final byte[] bytes = GXCommon.hexToBytes(reply.getFrame());
                enqueue(bytes, reply.getSender());
            }
        } catch (RuntimeException ex) {
            if (!stopped.get()) {
                fail(ex);
            }
        }
    }

    /** {@inheritDoc} */
    @Override
    public void deliveryComplete(final IMqttDeliveryToken token) {
        // PUBACK is transport confirmation, not a bridge OPEN/CLOSE reply.
    }

    /** {@inheritDoc} */
    @Override
    public void onSuccess(final IMqttToken token) {
        // Native connect/subscribe completion is observed through its own token.
    }

    /** {@inheritDoc} */
    @Override
    public void onFailure(final IMqttToken token, final Throwable error) {
        if (!stopped.get()) {
            fail(error);
        }
    }

    /** Correlation record for one expected bridge acknowledgement. */
    private static final class PendingReply {
        /** Expected wire reply type. */
        private final byte type;
        /** Internal result, never exposed as an application lifecycle future. */
        private final CompletableFuture<Void> completion = new CompletableFuture<>();
        /**
         * Creates a pending control acknowledgement.
         * @param type expected wire reply type
         */
        private PendingReply(final byte type) {
            this.type = type;
        }
    }
}
