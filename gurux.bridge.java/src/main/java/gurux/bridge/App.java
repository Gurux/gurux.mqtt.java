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

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.List;
import java.util.UUID;

import org.eclipse.paho.client.mqttv3.MqttException;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.stream.JsonWriter;

import gurux.common.GXCmdParameter;
import gurux.common.GXCommon;
import gurux.common.enums.TraceLevel;

/**
 * Gurux bridge for Java.
 */
public class App {
    /**
     * Starts the example application using the supplied command line options.
     *
     * @param args the command line arguments
     * @throws IOException if configuration or console input cannot be read
     * @throws MqttException if the MQTT client cannot be created or connected
     */
    public static void main(String args[]) throws IOException, MqttException {
        Gson g = new GsonBuilder().disableHtmlEscaping().create();
        Connection settings = null;
        File file = new File("connections.json");
        if (file.exists()) {
            settings = g.fromJson(new FileReader(file), Connection.class);
        }
        if (settings == null) {
            settings = new Connection();
            // Add TCP/IP connection example.
            GXMedia m = new GXMedia();
            settings.setBrokerAddress("localhost");
            settings.setBrokerPort(1883);
            settings.setName(UUID.randomUUID().toString());
            m.setName("1");
            m.setType("Net");
            m.setSettings("<IP>localhost</IP><Port>4061</Port>");
            settings.getConnections().add(m);

            // Add serial port connection example
            m = new GXMedia();
            m.setName("2");
            m.setType("Serial");
            m.setSettings("<Port>COM1</Port>");
            settings.getConnections().add(m);
            FileWriter writer = new FileWriter(file);
            JsonWriter jWriter = new JsonWriter(writer);
            jWriter.setIndent("  ");
            try {
                g.toJson(settings, Connection.class, jWriter);
            } finally {
                writer.flush();
            }
            return;
        }
        String host = settings.getBrokerAddress();
        int port = settings.getBrokerPort();
        TraceLevel trace = TraceLevel.ERROR;
        List<GXCmdParameter> parameters = GXCommon.getParameters(args, "h:p:t:");
        for (GXCmdParameter it : parameters) {
            switch (it.getTag()) {
            case 'h':
                // Port.
                host = it.getValue();
                break;
            case 'p':
                // Port.
                port = Integer.parseInt(it.getValue());
                break;
            case 't':
                // Trace.
                try {
                    trace = TraceLevel.valueOf(it.getValue().toUpperCase());
                } catch (RuntimeException e) {
                    throw new IllegalArgumentException(
                            GXConsoleMessages.get("InvalidtraceleveloptionErrorWarningInfoVerboseOff"));
                }
                break;
            default:
                showHelp();
                return;
            }
        }
        if (host.equals("")) {
            throw new RuntimeException(GXConsoleMessages.get("BrokeraddressismissingExamplehlocalhost"));
        }
        if (port == 0) {
            throw new RuntimeException(GXConsoleMessages.get("BrokerportismissingExamplep1883"));
        }
        System.out.println(GXConsoleMessages.get("ConnectingtotheBrokerinaddress", host, port));
        GXBridge bridge = new GXBridge();
        try (GXBridge ownedBridge = bridge) {
        bridge.start(trace, host, port, settings);
        System.out.println(GXConsoleMessages.get("PressEntertoclose"));
        int input;
        while ((input = System.in.read()) != -1 && input != 13 && input != 10) {
            System.out.println(GXConsoleMessages.get("PressEntertoclose"));
        }
        }
    }

    /**
     * Prints command line usage and supported connection options.
     */
    static void showHelp() {
        System.out.println(GXConsoleMessages.get("GuruxBridgedistributereceivedconnectionstoseveralserver"));
        System.out.println(GXConsoleMessages.get("GuruxBridgehBrokerAddresspBrokerPortnumer"));
        System.out.println(GXConsoleMessages.get("hBrokerIPaddress"));
        System.out.println(GXConsoleMessages.get("pBrokerportnumber"));
        System.out.println(GXConsoleMessages.get("tErrorWarningInfoVerboseTracemessages"));
        System.out.println(GXConsoleMessages.get("Example"));
        System.out.println(GXConsoleMessages.get("GuruxBridgehlocalhostp1883"));
    }
    /** Creates an instance with the documented default settings. */
    public App() {
    }
}