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

package gurux.bridge;

import java.util.UUID;

import org.eclipse.paho.client.mqttv3.IMqttActionListener;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.IMqttToken;
import org.eclipse.paho.client.mqttv3.MqttAsyncClient;
import org.eclipse.paho.client.mqttv3.MqttCallback;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.MqttPersistenceException;

import com.google.gson.Gson;

import gurux.common.GXCommon;
import gurux.common.IGXMedia2;
import gurux.common.IGXMediaListener;
import gurux.common.MediaStateEventArgs;
import gurux.common.PropertyChangedEventArgs;
import gurux.common.ReceiveEventArgs;
import gurux.common.ReceiveParameters;
import gurux.common.TraceEventArgs;
import gurux.common.enums.TraceLevel;
import gurux.io.BaudRate;
import gurux.io.Parity;
import gurux.io.StopBits;
import gurux.net.GXNet;
import gurux.serial.GXSerial;

/**
 * Routes MQTT bridge requests and media events between configured endpoints.
 */
public class GXBridge implements MqttCallback, IGXMediaListener, IMqttActionListener, AutoCloseable {
    /**
     * Trace level controlling diagnostic output.
     */
    private TraceLevel trace;
    /**
     * Bridge configuration containing the configured media endpoints.
     */
    private Connection connection;
    /**
     * MQTT client owned by this bridge instance.
     */
    private volatile MqttAsyncClient publisher;

    /**
     * Prints the configured bridge and media topic names.
     *
     * @param connection bridge configuration and media endpoints
     */
    public static void showInformation(final Connection connection) {
        System.out.println(GXConsoleMessages.get("Bridgetopic", connection.getName()));
        // Subscribe to a topic
        for (GXMedia it : connection.getConnections()) {
            System.out.println(GXConsoleMessages.get("Mediatopic", it.getName()));
        }
    }

    /**
     * Initializes the configured media and starts the MQTT bridge connection.
     *
     * @param traceLevel diagnostic verbosity
     * @param server MQTT broker address
     * @param port MQTT broker port
     * @param c bridge configuration and media endpoints
     * @throws MqttException if connection setup, transport I/O or message processing fails
     */
    public void start(final TraceLevel traceLevel, final String server, final int port, final Connection c)
            throws MqttException {
        trace = traceLevel;
        connection = c;
        // Create a new MQTT client.
        String publisherId = UUID.randomUUID().toString();
        publisher = new MqttAsyncClient("tcp://" + server + ":" + port, publisherId);
        publisher.setCallback(this);
        int pos = 1;
        for (GXMedia it : connection.getConnections()) {
            if (it.getType().equals("Net")) {
                it.setTarget(new GXNet());
                it.getTarget().setSettings(it.getSettings());
            } else if (it.getType().equals("Serial")) {
                it.setTarget(new GXSerial());
                it.getTarget().setSettings(it.getSettings());
            } else {
                throw new RuntimeException(GXConsoleMessages.get("Unknownmediatype", it.getType()));
            }
            if (it.getName() == null || it.getName() == "") {
                it.setName(connection.getName() + "/" + String.valueOf(pos));
                ++pos;
            } else {
                it.setName(connection.getName() + "/" + it.getName());
            }
            it.getTarget().addListener(this);
            if (it.getTarget() instanceof IGXMedia2) {
                ((IGXMedia2) it.getTarget()).setReceiveDelay(100);
            }
        }
        showInformation(connection);
        MqttConnectOptions options = new MqttConnectOptions();
        options.setAutomaticReconnect(true);
        options.setCleanSession(true);
        options.setConnectionTimeout(10);
        publisher.connect(options, this);
    }

    /**
     * Performs the IEC optical handshake and configures the negotiated serial baud rate.
     *
     * @param trace diagnostic verbosity
     * @param media configured media endpoint
     * @throws Exception if connection setup, transport I/O or message processing fails
     */
    private static void initializeIEC(TraceLevel trace, GXMedia media) throws Exception {
        GXSerial serial = (GXSerial) media.getTarget();
        serial.setBaudRate(BaudRate.BAUD_RATE_300);
        serial.setDataBits(7);
        serial.setParity(Parity.EVEN);
        serial.setStopBits(StopBits.ONE);
        byte terminator = (byte) 0x0A;
        // Some meters need a little break.
        Thread.sleep(1000);
        // Query device information.
        String data = "/?!\r\n";
        writeLog(trace, "IEC Sending:" + data);
        if (media.getWaitTime() == 0) {
            media.setWaitTime(5);
        }
        ReceiveParameters<String> p = new ReceiveParameters<String>(String.class);
        p.setAllData(false);
        p.setEop(terminator);
        p.setWaitTime(media.getWaitTime() * 1000);
        try (gurux.common.IGXAsyncMedia.SynchronousScope scope =
                ((gurux.common.IGXAsyncMedia) media.getTarget()).beginSynchronous()) {
            media.getTarget().send(data, null);
            if (!media.getTarget().receive(p)) {
                discIEC(media);
                String str = GXConsoleMessages.get("DeviceReplyTimeout");
                writeLog(trace, str);
                media.getTarget().send(data, null);
                if (!media.getTarget().receive(p)) {
                    throw new RuntimeException(str);
                }
            }
            // If echo is used.
            if (data.equals(p.getReply())) {
                p.setReply(null);
                if (!media.getTarget().receive(p)) {
                    data = GXConsoleMessages.get("DeviceReplyTimeout");
                    writeLog(trace, data);
                    throw new RuntimeException(data);
                }
            }
        }
        writeLog(trace, "IEC received: " + p.getReply());
        if (p.getReply().charAt(0) != '/') {
            p.setWaitTime(100);
            media.getTarget().receive(p);
            throw new RuntimeException(GXConsoleMessages.get("Invalidresponce"));
        }
        String manufactureID = p.getReply().substring(1, 4);
        char baudrate = p.getReply().charAt(4);
        int baudRate = 0;
        switch (baudrate) {
        case '0':
            baudRate = 300;
            break;
        case '1':
            baudRate = 600;
            break;
        case '2':
            baudRate = 1200;
            break;
        case '3':
            baudRate = 2400;
            break;
        case '4':
            baudRate = 4800;
            break;
        case '5':
            baudRate = 9600;
            break;
        case '6':
            baudRate = 19200;
            break;
        default:
            throw new RuntimeException(GXConsoleMessages.get("Unknownbaudrate"));
        }
        if (media.getMaximumBaudRate() != 0) {
            baudRate = media.getMaximumBaudRate();
            baudrate = getIecBaudRate(baudRate);
            writeLog(trace, "Maximum BaudRate is set to : " + String.valueOf(baudRate));
        }
        writeLog(trace, "BaudRate is : " + String.valueOf(baudRate));
        // Send ACK
        // Send Protocol control character
        // "2" HDLC protocol procedure (Mode E)
        byte controlCharacter = (byte) '2';
        // Send Baud rate character
        // Mode control character
        byte modeControlCharacter = (byte) '2';
        // "2" //(HDLC protocol procedure) (Binary mode)
        // Set mode E.
        byte[] arr = new byte[] { 0x06, controlCharacter, (byte) baudrate, modeControlCharacter, 13, 10 };
        writeLog(trace, "Moving to mode E. " + GXCommon.bytesToHex(arr));
        try (gurux.common.IGXAsyncMedia.SynchronousScope scope =
                ((gurux.common.IGXAsyncMedia) media.getTarget()).beginSynchronous()) {
            p.setReply(null);
            media.getTarget().send(arr, null);
            p.setWaitTime(2000);
            // Note! All meters do not echo this.
            media.getTarget().receive(p);
            if (p.getReply() != null) {
                writeLog(trace, "Received: " + p.getReply());
            }
            media.getTarget().close();
            serial.setBaudRate(gurux.io.BaudRate.forValue(baudRate));
            serial.setDataBits(8);
            serial.setParity(Parity.NONE);
            serial.setStopBits(StopBits.ONE);
            serial.open();
            // Some meters need this sleep. Do not remove.
            Thread.sleep(1000);
        }
    }

    /**
     * Send IEC disconnect message.
     *
     * @throws Exception
     * @param media configured media endpoint
     */
    private static void discIEC(GXMedia media) throws Exception {
        ReceiveParameters<String> p = new ReceiveParameters<String>(String.class);
        p.setAllData(false);
        p.setEop((byte) 0x0A);
        p.setWaitTime(media.getWaitTime() * 1000);
        String data = (char) 0x01 + "B0" + (char) 0x03 + "\r\n";
        media.getTarget().send(data, null);
        p.setCount(1);
        media.getTarget().receive(p);
    }

    /**
     * Returns iec baud rate.
     *
     * @param baudrate baudrate
     * @return iec baud rate.
     */
    private static char getIecBaudRate(int baudrate) {
        char rate = '5';
        switch (baudrate) {
        case 300:
            rate = '0';
            break;
        case 600:
            rate = '1';
            break;
        case 1200:
            rate = '2';
            break;
        case 2400:
            rate = '3';
            break;
        case 4800:
            rate = '4';
            break;
        case 9600:
            rate = '5';
            break;
        case 19200:
            rate = '6';
            break;
        default:
            throw new RuntimeException(GXConsoleMessages.get("Unknownbaudrate"));
        }
        return rate;
    }

    /**
     * Prints a bridge diagnostic when the configured trace level includes information.
     *
     * @param trace diagnostic verbosity
     * @param message diagnostic text
     */
    private static void writeLog(TraceLevel trace, String message) {
        if (trace.ordinal() > TraceLevel.WARNING.ordinal()) {
            System.out.println(message);
        }
    }

    /**
     * {@inheritDoc}
     */
    public void connectionLost(Throwable cause) {
        if (trace.ordinal() > TraceLevel.WARNING.ordinal()) {
            System.out.println(GXConsoleMessages.get("Disconnectedfromtheserver", cause.getMessage()));
        }
    }

    /**
     * Returns message.
     *
     * @param data data
     * @return message.
     */
    private GXMessage getMessage(final String data) {
        Gson g = new Gson();
        GXMessage msg = g.fromJson(data, GXMessage.class);
        return msg;
    }

    /**
     * Dispatches an incoming bridge request to its configured media and publishes a reply.
     *
     * @param topic MQTT destination or source topic
     * @param message diagnostic text
     * @throws Exception if connection setup, transport I/O or message processing fails
     */
    public void messageArrived(String topic, MqttMessage message) throws Exception {
        String payload = new String(message.getPayload(), java.nio.charset.StandardCharsets.UTF_8);
        GXMessage msg = getMessage(payload);
        if (trace == TraceLevel.VERBOSE) {
            System.out.println(GXConsoleMessages.get("Receivedmessage"));
            System.out.println(GXConsoleMessages.get("Topic", topic));
            System.out.println(GXConsoleMessages.get("Payload", payload));
            System.out.println(GXConsoleMessages.get("QoS", message.getQos()));
            System.out.println(GXConsoleMessages.get("Retain", message.getQos()));
        }
        if (msg.getSender() != null) {
            GXMessage msg2;
            for (GXMedia it : connection.getConnections()) {
                if (it.getName().equals(topic)) {
                    it.setMessage(msg);
                    msg2 = new GXMessage();
                    msg2.setId(msg.getId());
                    msg2.setSender(topic);
                    try {
                        switch (msg.getType()) {
                        case MessageType.OPEN:
                            it.getTarget().open();
                            try {
                                // Move to mode E if optical head is used.
                                if (it.getTarget() instanceof GXSerial && it.isUseOpticalHead()) {
                                    initializeIEC(trace, it);
                                }
                                // Mark EOP so reading is faster.
                                it.getTarget().setEop((byte) 0x7e);
                            } catch (RuntimeException ex) {
                                it.getTarget().close();
                                throw ex;
                            }
                            msg2.setType(MessageType.OPEN);
                            publish(msg.getSender(), msg2);
                            break;
                        case MessageType.SEND:
                            it.getTarget().send(GXCommon.hexToBytes(msg.getFrame()), null);
                            // There is no need to send ACK.
                            break;
                        case MessageType.CLOSE:
                            it.getTarget().close();
                            msg2.setType(MessageType.CLOSE);
                            publish(msg.getSender(), msg2);
                            break;
                        }
                    } catch (Exception ex) {
                        msg2.setType(MessageType.EXCEPTION);
                        msg2.setException(ex.getMessage());
                        publish(msg.getSender(), msg2);
                    }
                    break;
                }
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    public void deliveryComplete(IMqttDeliveryToken token) {

    }

    /**
     * {@inheritDoc}
     */
    public void onError(final Object sender, final Exception ex) {
        if (trace != TraceLevel.OFF) {
            System.out.println(ex.getMessage());
        }
        for (GXMedia it : connection.getConnections()) {
            if (it.getTarget() == sender && it.getMessage().getSender() != null) {
                GXMessage msg = new GXMessage();
                msg.setId((short) 0);
                msg.setSender(it.getName());
                msg.setType(MessageType.EXCEPTION);
                msg.setException(ex.getMessage());
                try {
                    publish(it.getMessage().getSender(), msg);
                } catch (Exception e) {
                    System.out.println(e.getMessage());
                }
                break;
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    public void onReceived(final Object sender, final ReceiveEventArgs e) {
        String tmp = GXCommon.bytesToHex((byte[]) e.getData());
        if (trace == TraceLevel.VERBOSE) {
            System.out.println(GXConsoleMessages.get("Received", tmp));
        }
        for (GXMedia it : connection.getConnections()) {
            if (it.getTarget() == sender && it.getMessage().getSender() != null) {
                GXMessage msg = new GXMessage();
                msg.setId(it.getMessage().getId());
                msg.setType(MessageType.RECEIVE);
                msg.setSender(it.getName());
                msg.setFrame(tmp);
                try {
                    publish(it.getMessage().getSender(), msg);
                } catch (Exception ex) {
                    System.out.println(ex.getMessage());
                }
                break;
            }
        }
    }

    /**
     * Serializes a bridge reply as UTF-8 JSON and publishes it to the response topic.
     *
     * @param topic MQTT destination or source topic
     * @param payload bridge reply to publish
     * @throws MqttPersistenceException if connection setup, transport I/O or message processing fails
     * @throws MqttException if connection setup, transport I/O or message processing fails
     */
    private void publish(final String topic, final GXMessage payload) throws MqttPersistenceException, MqttException {
        MqttMessage msg = new MqttMessage();
        msg.setQos(1);
        msg.setRetained(true);
        Gson g = new Gson();
        String tmp = g.toJson(payload);
        msg.setPayload(tmp.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if (trace.ordinal() > TraceLevel.WARNING.ordinal()) {
            System.out.println(GXConsoleMessages.get("Sendingmessage", tmp));
        }
        MqttAsyncClient client = publisher;
        if (client != null) {
            client.publish(topic, msg);
        }
    }

    /**
     * {@inheritDoc}
     */
    public void onMediaStateChange(Object sender, MediaStateEventArgs e) {
    }

    /**
     * {@inheritDoc}
     */
    public void onTrace(Object sender, TraceEventArgs e) {
    }

    /**
     * {@inheritDoc}
     */
    public void onPropertyChanged(Object sender, PropertyChangedEventArgs e) {
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void onSuccess(IMqttToken asyncActionToken) {
        MqttAsyncClient client = publisher;
        if (client == null) {
            return;
        }
        if (trace.ordinal() > TraceLevel.WARNING.ordinal()) {
            System.out.println(GXConsoleMessages.get("Connectedwiththeserver"));
        }
        // Subscribe topics
        String[] topics = new String[connection.getConnections().size()];
        int[] list = new int[connection.getConnections().size()];
        int pos = 0;
        for (GXMedia it : connection.getConnections()) {
            list[pos] = 2;
            topics[pos] = it.getName();
            ++pos;
        }
        try {
            client.subscribe(topics, list);
        } catch (MqttException e) {
            System.out.println(GXConsoleMessages.get("FailedtoConnecttotheserver", e.getMessage()));
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void onFailure(IMqttToken asyncActionToken, Throwable exception) {
        System.out.println(GXConsoleMessages.get("FailedtoConnecttotheserver", exception.getMessage()));
    }
    /** Creates an instance with the documented default settings. */
    public GXBridge() {
    }
    /**
     * Releases every configured transport and the owned MQTT client.
     * This blocking operation must be called outside UI and MQTT callback threads.
     * Repeated calls are safe once the transports have closed.
     * @throws RuntimeException if a transport or MQTT client cannot be closed;
     *         remaining resources are still processed and failures are suppressed
     */
    @Override
    public void close() {
        RuntimeException failure = null;
        if (connection != null) {
            for (GXMedia media : connection.getConnections()) {
                try {
                    if (media.getTarget() != null) {
                        media.getTarget().close();
                    }
                } catch (RuntimeException error) {
                    if (failure == null) {
                        failure = error;
                    } else {
                        failure.addSuppressed(error);
                    }
                }
            }
        }
        MqttAsyncClient client = publisher;
        publisher = null;
        if (client != null) {
            try {
                client.close(true);
            } catch (MqttException error) {
                if (failure == null) {
                    failure = new IllegalStateException(error.getLocalizedMessage(), error);
                } else {
                    failure.addSuppressed(error);
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
    }
}