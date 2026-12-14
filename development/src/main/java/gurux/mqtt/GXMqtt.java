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

import gurux.common.GXMediaBase;

import java.util.concurrent.atomic.AtomicInteger;

import java.util.concurrent.CompletableFuture;

import java.io.StringReader;
import java.util.Locale;
import java.util.UUID;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.eclipse.paho.client.mqttv3.IMqttToken;
import org.eclipse.paho.client.mqttv3.MqttAsyncClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import com.google.gson.Gson;

import gurux.common.GXCommon;
import gurux.common.GXSynchronousMediaBase;
import gurux.common.IGXMedia2;
import gurux.common.ReceiveEventArgs;
import gurux.common.TraceEventArgs;
import gurux.common.enums.MediaState;
import gurux.common.enums.TraceLevel;
import gurux.common.enums.TraceTypes;
import gurux.mqtt.enums.AvailableMediaSettings;

/**
 * The GXMqtt component determines methods that make the communication possible
 * using Internet.
 *
 */
public class GXMqtt extends GXMediaBase implements IGXMedia2 {
    /** Protects native client ownership; never held while waiting or publishing. */
    private final Object mqttLifecycle = new Object();
    /** Native client owned even when its connection attempt failed. */
    private volatile MqttAsyncClient publisher;
    /** True only after connect, subscribe and the bridge OPEN acknowledgement. */
    private volatile boolean opened;
    /** Request IDs persist across reopen so delayed bridge replies are not immediately reused. */
    private final AtomicInteger messageIds = new AtomicInteger();
    /**
     * Delay between receive polls, in milliseconds.
     */
    private int receiveDelay;

    /** Shared operation deadline in seconds; zero selects the ten-second default. */
    private int asyncWaitTime;
    /**
     * Server address.
     */
    private String serverAddress;
    /**
     * Host port.
     */
    private int port = 1883;
    /**
     * Topic.
     */
    private String topic;

    /**
     * Used client ID.
     */
    private String clientId;

    /**
     * Client ID that user want's to use.
     */
    private String userClientId;

    /**
     * MQTT callback bound to the current connection lifecycle.
     */
    private volatile GXListener listener;

    /**
     * Trace level.
     */
    private TraceLevel trace = TraceLevel.OFF;
    /**
     * Used end of packet.
     */
    private Object eop;
    /**
     * Configurable settings.
     */
    private int configurableSettings;

    /**
     * Used locale.
     */
    private Locale locale;

    /**
     * Constructor.
     */
    public GXMqtt() {
        syncBase = new ReceiveBuffer(1024);
        listener = new GXListener(this);
        setConfigurableSettings(AvailableMediaSettings.ALL.getValue());
        locale = Locale.getDefault(Locale.Category.DISPLAY);
    }

    /**
     * Client Constructor.
     *
     * @param name
     *            Host name.
     * @param portNo
     *            Client port number.
     */
    public GXMqtt(final String name, final int portNo) {
        this();
        serverAddress = name;
        setPort(portNo);
    }

    /**
     * Returns synchronous class used to communicate synchronously.
     *
     * @return Synchronous class.
     */
    final ReceiveBuffer getSyncBase() {
        return syncBase;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final TraceLevel getTrace() {
        return trace;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final void setTrace(final TraceLevel value) {
        trace = value;
        syncBase.setTrace(value);
    }

    /**
     * Notify clients from error occurred.
     *
     * @param ex
     *            Occurred error.
     */
    final void notifyError(final RuntimeException ex) {
        dispatchError(ex);
    }

    /**
     * Notify clients from new data received.
     *
     * @param e
     *            Received event argument.
     */
    final void notifyReceived(final ReceiveEventArgs e) {
        dispatchReceived(e);
    }

    /**
     * Notify clients from trace events.
     *
     * @param e
     *            Trace event argument.
     */
    final void notifyTrace(final TraceEventArgs e) {
        dispatchTrace(e);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final int getConfigurableSettings() {
        return configurableSettings;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final void setConfigurableSettings(final int value) {
        this.configurableSettings = value;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final boolean properties(final javax.swing.JFrame parent) {
        GXSettings dlg = new GXSettings(parent, true, this, locale);
        dlg.pack();
        dlg.setVisible(true);
        return dlg.isAccepted();
    }

    /**
     * Displays the copyright of the control, user license, and version
     * information, in a dialog box.
     */
    public final void aboutBox() {
        throw new UnsupportedOperationException();
    }

    /**
     * Publishes user data and waits for the broker's own delivery token.
     * @param expires absolute monotonic deadline including writer wait time
     * @param payload protocol message to send
     * @throws MqttException if publishing fails
     * @throws InterruptedException if cancellation interrupts publishing
     * @throws java.util.concurrent.TimeoutException if the operation deadline expires
     */
    private void publishMessageAsync(final GXMessage payload, final long expires)
            throws MqttException, InterruptedException, java.util.concurrent.TimeoutException {
        final MqttAsyncClient active = publisher;
        if (!isOpen() || active == null) {
            throw new IllegalStateException(GXMessages.get(locale, "MediaClosed"));
        }
        publishOn(active, topic, payload, expires);
    }

    /**
     * Publishes on an explicitly owned native client, including during acquisition.
     * @param client native client owned by this operation
     * @param destination captured bridge topic
     * @param payload protocol message
     * @param deadline monotonic operation deadline in nanoseconds
     * @throws MqttException if the broker rejects publishing
     * @throws InterruptedException if interrupted
     * @throws java.util.concurrent.TimeoutException if the deadline expires
     */
    private void publishOn(final MqttAsyncClient client, final String destination,
            final GXMessage payload, final long deadline)
            throws MqttException, InterruptedException, java.util.concurrent.TimeoutException {
        MqttMessage message = new MqttMessage(new Gson().toJson(payload)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        message.setQos(1);
        awaitToken(client.publish(destination, message), deadline);
    }

    /**
     * Creates the native client with memory persistence; override only in package tests.
     * @param uri broker URI
     * @param id client identifier for this connection
     * @return owned client which must be closed even if connecting fails
     * @throws MqttException if the client cannot initialize
     */
    MqttAsyncClient createClient(final String uri, final String id) throws MqttException {
        return new MqttAsyncClient(uri, id,
                new org.eclipse.paho.client.mqttv3.persist.MemoryPersistence());
    }

    /**
     * Computes one deadline shared by every stage of an operation.
     * @return monotonic deadline; a zero legacy wait setting uses ten seconds
     */
    private long deadline() {
        long seconds = asyncWaitTime > 0 ? asyncWaitTime : 10;
        return System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(seconds);
    }

    /**
     * Returns the remaining nonzero wait without restarting the operation timeout.
     * @param deadline monotonic operation deadline
     * @return remaining milliseconds, rounded up to at least one
     * @throws java.util.concurrent.TimeoutException if the deadline expired
     */
    private long remaining(final long deadline) throws java.util.concurrent.TimeoutException {
        long left = deadline - System.nanoTime();
        if (left <= 0) {
            throw new java.util.concurrent.TimeoutException(GXMessages.get(locale, "OperationTimeout"));
        }
        return Math.max(1, java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(left));
    }

    /**
     * Waits for the exact native connect, subscribe or publish token.
     * @param token operation token
     * @param deadline shared operation deadline
     * @throws MqttException if the broker operation fails
     * @throws InterruptedException if cancellation interrupts the wait
     * @throws java.util.concurrent.TimeoutException if the deadline expires
     */
    private void awaitToken(final IMqttToken token, final long deadline)
            throws MqttException, InterruptedException, java.util.concurrent.TimeoutException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException();
        }
        try {
            token.waitForCompletion(remaining(deadline));
        } catch (MqttException ex) {
            if (ex.getCause() instanceof InterruptedException) {
                Thread.currentThread().interrupt();
                throw new InterruptedException();
            }
            throw ex;
        }
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException();
        }
        if (!token.isComplete()) {
            throw new java.util.concurrent.TimeoutException(GXMessages.get(locale, "OperationTimeout"));
        }
    }

    /**
     * Allocates one wire-compatible nonzero identifier across connection generations.
     * @return the next identifier in the range 1 through 65535
     */
    int nextMessageId() {
        return messageIds.updateAndGet(value -> value >= 65535 ? 1 : value + 1);
    }

    /**
     * Reports whether callback data still belongs to the currently owned client.
     * @param source listener which received the callback
     * @return true only while this exact listener owns a native client
     */
    boolean ownsListener(final GXListener source) {
        return source == listener && publisher != null;
    }

    /**
     * Cleans a failed listener without allowing a delayed callback to close a new client.
     * @param source listener owning the failed session
     * @param error reported transport error
     */
    void listenerFailed(final GXListener source, final RuntimeException error) {
        synchronized (mqttLifecycle) {
            if (listener != source || publisher == null) {
                return;
            }
            // Reserve cleanup while identity is stable; no I/O runs in this monitor.
            closeAsync();
        }
        CompletableFuture.runAsync(() -> {
            if (listener == source) {
                notifyError(error);
            }
        });
    }

    /**
     * Publishes one frame within the original operation budget.
     * @param data outgoing payload
     * @param expires absolute monotonic deadline in nanoseconds
     * @throws Exception if conversion, publication or the deadline check fails
     */
    private void sendFrame(final Object data, final long expires) throws Exception {
        if (trace == TraceLevel.VERBOSE) {
            notifyTrace(new TraceEventArgs(TraceTypes.SENT, data));
        }
        // Reset last position if end of packet is used.
        synchronized (syncBase.getSync()) {
            syncBase.resetLastPosition();
        }
        byte[] buff = GXSynchronousMediaBase.getAsByteArray(data);
        if (buff == null) {
            throw new IllegalArgumentException(
                    GXMessages.get(locale, "InvalidData"));
        }
        GXMessage msg = new GXMessage();
        msg.setId(listener.getMessageId());
        msg.setType(MessageType.SEND);
        msg.setSender(clientId);
        msg.setFrame(GXCommon.bytesToHex(buff));
        publishMessageAsync(msg, expires);
        addBytesSent(buff.length);
    }

    /**
     * Acquires the transport on the lifecycle worker and publishes readiness.
     * @throws Exception if configuration or connection acquisition fails
     */
    @Override
    protected final void openTransport() throws Exception {
        closeTransport();
        syncBase = new ReceiveBuffer(1024);
        syncBase.open();
        syncBase.setTrace(trace);
        clientId = userClientId == null || userClientId.isEmpty()
                ? UUID.randomUUID().toString() : userClientId;
        final String destination = topic;
        final GXListener owner = new GXListener(this, clientId, destination);
        MqttAsyncClient candidate = null;
        try {
            notifyMediaStateChange(MediaState.OPENING);
            final long expires = deadline();
            candidate = createClient("tcp://" + serverAddress + ":" + port, clientId);
            synchronized (mqttLifecycle) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedException();
                }
                publisher = candidate;
                listener = owner;
            }
            candidate.setCallback(owner);
            MqttConnectOptions options = new MqttConnectOptions();
            options.setAutomaticReconnect(false);
            options.setCleanSession(true);
            options.setConnectionTimeout(10);
            awaitToken(candidate.connect(options), expires);
            IMqttToken subscribed = candidate.subscribe(clientId, 2);
            awaitToken(subscribed, expires);
            int[] granted = subscribed.getGrantedQos();
            if (granted != null && granted.length != 0 && granted[0] == 128) {
                throw new IllegalStateException(GXMessages.get(locale, "SubscriptionRejected"));
            }
            GXMessage request = new GXMessage();
            request.setId(owner.getMessageId());
            request.setType(MessageType.OPEN);
            request.setSender(clientId);
            CompletableFuture<Void> acknowledged = owner.expect(request.getId(), MessageType.OPEN);
            try {
                publishOn(candidate, destination, request, expires);
                acknowledged.get(remaining(expires), java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (java.util.concurrent.TimeoutException ex) {
                java.util.concurrent.TimeoutException timeout = new java.util.concurrent.TimeoutException(
                        GXMessages.get(locale, "OperationTimeout"));
                timeout.initCause(ex);
                throw timeout;
            } finally {
                owner.forget(request.getId());
            }
            synchronized (mqttLifecycle) {
                if (publisher != candidate || Thread.currentThread().isInterrupted()) {
                    throw new java.util.concurrent.CancellationException();
                }
                opened = true;
            }
            notifyMediaStateChange(MediaState.OPEN);
        } catch (Exception ex) {
            owner.stop();
            // A candidate interrupted before ownership installation still needs release.
            try {
                if (candidate != null && publisher != candidate) {
                    candidate.close(true);
                }
                closeSession(owner);
            } catch (Exception cleanupError) {
                ex.addSuppressed(cleanupError);
            }
            throw ex;
        }
    }

    /** Releases transport resources, including a partially acquired connection. */
    @Override
    protected final void closeTransport() {
        closeSession(null);
    }

    /**
     * Detaches and releases one session, optionally requiring exact listener identity.
     * @param expected owning listener, or null to close the currently owned session
     */
    private void closeSession(final GXListener expected) {
        final MqttAsyncClient active;
        final GXListener owner;
        final boolean wasOpen;
        final String sender;
        final String destination;
        final GXSynchronousMediaBase buffer;
        synchronized (mqttLifecycle) {
            if (expected != null && listener != expected) {
                return;
            }
            active = publisher;
            publisher = null;
            owner = listener;
            wasOpen = opened;
            opened = false;
            sender = clientId;
            destination = topic;
            buffer = syncBase;
        }
        buffer.close();
        owner.stop();
        if (active == null) {
            owner.awaitStopped();
            return;
        }
        try {
            notifyMediaStateChange(MediaState.CLOSING);
        } finally {
            try {
                if (wasOpen && active.isConnected()) {
                    try {
                        GXMessage request = new GXMessage();
                        request.setId(owner.getMessageId());
                        request.setType(MessageType.CLOSE);
                        request.setSender(sender);
                        publishOn(active, destination, request,
                                System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(1));
                    } catch (Exception ex) {
                        if (ex instanceof InterruptedException) {
                            Thread.currentThread().interrupt();
                        }
                        // Missing bridge replies cannot prevent local resource release.
                    }
                }
                if (active.isConnected()) {
                    try {
                        active.disconnectForcibly(0, 1000, false);
                    } catch (MqttException ex) {
                        // Forced native close below also handles a failed disconnect.
                    }
                }
            } finally {
                try {
                    active.close(true);
                } catch (MqttException ex) {
                    throw new RuntimeException(ex);
                } finally {
                    owner.awaitStopped();
                    notifyMediaStateChange(MediaState.CLOSED);
                }
            }
        }
    }

    /** {@inheritDoc} */
    @Override
    public final boolean isOpen() {
        MqttAsyncClient active = publisher;
        return opened && active != null && active.isConnected();
    }

    /**
     * Returns used topic.
     *
     * @return Used topic.
     * @see #open
     * @see #port
     * @see #serverAddress
     */
    public final String getTopic() {
        return topic;
    }

    /**
     *
     * Sets used topic.
     *
     * @param value
     *            Used topic.
     * @see #open
     * @see #port
     * @see #serverAddress
     */
    public final void setTopic(final String value) {
        if (topic == null || !topic.equals(value)) {
            topic = value;
            notifyPropertyChanged("Topic");
        }
    }

    /**
     * Retrieves the name or IP address of the host.
     *
     * @return The name of the host.
     *
     * @see #open
     * @see #port
     * @see #topic
     */
    public final String getServerAddress() {
        return serverAddress;
    }

    /**
     * Sets the name or IP address of the host.
     *
     * @param value
     *            The name of the host.
     */
    public final void setServerAddress(final String value) {
        if (serverAddress == null || !serverAddress.equals(value)) {
            serverAddress = value;
            notifyPropertyChanged("ServerAddress");
        }
    }

    /**
     * Retrieves or sets the host or server port number.
     *
     * @return Host or server port number.
     *
     * @see #open
     * @see #serverAddress
     * @see #topic
     */
    public final int getPort() {
        return port;
    }

    /**
     * Retrieves or sets the host or server port number.
     *
     * @param value
     *            Host or server port number
     * @see #open
     * @see #serverAddress
     * @see #topic
     */
    public final void setPort(final int value) {
        if (port != value) {
            port = value;
            notifyPropertyChanged("Port");
        }
    }

    /**
     * Media settings as a XML string.
     *
     * @return Media settings as a XML string.
     */
    @Override
    public final String getSettings() {
        StringBuilder sb = new StringBuilder();
        String nl = System.getProperty("line.separator");
        if (serverAddress != null && !serverAddress.isEmpty()) {
            sb.append("<IP>");
            sb.append(serverAddress);
            sb.append("</IP>");
            sb.append(nl);
        }
        if (port != 0) {
            sb.append("<Port>");
            sb.append(String.valueOf(port));
            sb.append("</Port>");
            sb.append(nl);
        }
        sb.append("<Topic>");
        sb.append(topic);
        sb.append("</Topic>");
        sb.append(nl);
        if (userClientId != null && !userClientId.isEmpty()) {
            sb.append("<ClientId>");
            sb.append(clientId);
            sb.append("</ClientId>");
            sb.append(nl);
        }
        return sb.toString();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final void setSettings(final String value) {
        // Reset to default values.
        topic = "";
        clientId = "";
        serverAddress = "";
        port = 0;
        userClientId = "";
        if (value != null && !value.isEmpty()) {
            try {
                DocumentBuilderFactory factory =
                        DocumentBuilderFactory.newInstance();
                DocumentBuilder builder = factory.newDocumentBuilder();
                StringBuilder sb = new StringBuilder();
                if (value.startsWith("<?xml version=\"1.0\"?>")) {
                    sb.append(value);
                } else {
                    String nl = System.getProperty("line.separator");
                    sb.append("<?xml version=\"1.0\"?>\r\n");
                    sb.append(nl);
                    sb.append("<Mqtt>");
                    sb.append(value);
                    sb.append(nl);
                    sb.append("</Mqtt>");
                }
                InputSource is =
                        new InputSource(new StringReader(sb.toString()));
                Document doc = builder.parse(is);
                doc.getDocumentElement().normalize();
                NodeList nList = doc.getChildNodes();
                if (nList.getLength() != 1) {
                    throw new IllegalArgumentException(
                            GXMessages.get(locale, "InvalidXmlRoot"));
                }
                nList = nList.item(0).getChildNodes();
                for (int pos = 0; pos < nList.getLength(); ++pos) {
                    Node it = nList.item(pos);
                    if (it.getNodeType() == Node.ELEMENT_NODE) {
                        if ("topic".equalsIgnoreCase(it.getNodeName())) {
                            setTopic(it.getFirstChild().getNodeValue());
                        } else if ("IP".equalsIgnoreCase(it.getNodeName())) {
                            setServerAddress(it.getFirstChild().getNodeValue());
                        } else if ("Port".equalsIgnoreCase(it.getNodeName())) {
                            setPort(Integer.parseInt(
                                    it.getFirstChild().getNodeValue()));
                        } else if ("ClientId"
                                .equalsIgnoreCase(it.getNodeName())) {
                            userClientId = it.getFirstChild().getNodeValue();
                        }
                    }
                }
            } catch (Exception e) {
                throw new RuntimeException(e.getMessage());
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final void copy(final Object target) {
        GXMqtt tmp = (GXMqtt) target;
        setPort(tmp.getPort());
        setServerAddress(tmp.getServerAddress());
        setTopic(tmp.getTopic());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final String getName() {
        return getServerAddress() + " " + getPort() + " MQTT";
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final String getMediaType() {
        return "MQTT";
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final void validate() {
        if (getPort() == 0) {
            // Localize strings.
            throw new RuntimeException(GXMessages.get(locale, "InvalidPortName"));
        }
        if (serverAddress == null || "".equals(serverAddress)) {
            throw new RuntimeException(GXMessages.get(locale, "InvalidHostName"));
        }
        if (topic == null || "".equals(topic)) {
            throw new RuntimeException(GXMessages.get(locale, "InvalidTopic"));
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final Object getEop() {
        return eop;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final void setEop(final Object value) {
        eop = value;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int getReceiveDelay() {
        return receiveDelay;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setReceiveDelay(final int value) {
        receiveDelay = value;
    }

    /**
     * Returns the total deadline for connect, subscribe, publish and bridge reply.
     * @return configured seconds, or zero to use the ten-second default
     */
    @Override
    public int getAsyncWaitTime() {
        return asyncWaitTime;
    }

    /**
     * Sets the total deadline applied to asynchronous MQTT operations.
     * @param value timeout in seconds; zero selects the ten-second default
     * @throws IllegalArgumentException if value is negative
     */
    @Override
    public void setAsyncWaitTime(final int value) {
        if (value < 0) {
            throw new IllegalArgumentException(GXMessages.get(locale, "InvalidAsyncWait"));
        }
        asyncWaitTime = value;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Object getAsyncWaitHandle() {
        return null;
    }

    /**
     *
     * Returns used locale.
     *
     * @return Used locale.
     */
    public Locale getLocale() {
        return locale;
    }

    /**
     *
     * Sets used locale.
     *
     * @param value
     *            Used locale.
     */
    public void setLocale(final Locale value) {
        locale = value;
    }

    /**
     *
     * Returns optional client ID.
     *
     * @return Optional client ID.
     */
    public String getUserClientId() {
        return userClientId;
    }

    /**
     *
     * Sets optional client ID.
     *
     * @param value
     *            Optional client ID.
     */
    public void setUserClientId(final String value) {
        userClientId = value;
    }

    /** {@inheritDoc} */
    @Override
    public final CompletableFuture<Void> sendAsync(final byte[] data, final String receiver) {
        if (!isOpen() || (receiver != null && !receiver.equals(topic)) || data == null) {
            CompletableFuture<Void> rejected = new CompletableFuture<>();
            rejected.completeExceptionally(!isOpen()
                    ? new IllegalStateException(GXMessages.get(locale, "MediaClosed"))
                    : new IllegalArgumentException(GXMessages.get(locale, data == null ? "InvalidData" : "InvalidTopic")));
            return rejected;
        }
        final byte[] owned = data.clone();
        final long expires = deadline();
        return executeTimedWrite(() -> {
            remaining(expires);
            sendFrame(owned, expires);
            return null;
        }, asyncWaitTime > 0 ? asyncWaitTime : 10, java.util.concurrent.TimeUnit.SECONDS);
    }

    /** {@inheritDoc} */
    @Override
    protected final String mediaMessage(final String key) {
        return GXMessages.get(locale, key);
    }

    /** {@inheritDoc} */
    @Override
    protected final boolean shareOpening() {
        return true;
    }
}
