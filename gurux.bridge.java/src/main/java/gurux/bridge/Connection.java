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

import java.util.List;

/**
 * Connection settings.
 */
public class Connection {
    /**
     * Broker address.
     */
    private String brokerAddress;
    /**
     * Broker port.
     */
    private int brokerPort;

    /**
     * (Unique) Bridge name.
     */
    private String name;

    /**
     * Configured media endpoints; the owning connection retains the mutable list.
     */
    private java.util.ArrayList<GXMedia> connections;

    /**
     * Constructor.
     */
    public Connection() {
        connections = new java.util.ArrayList<GXMedia>();
    }

    /**
     * Returns broker address.
     *
     * @return Broker address.
     */
    public final String getBrokerAddress() {
        return brokerAddress;
    }

    /**
     * Sets broker address.
     *
     * @param value Broker address.
     */
    public final void setBrokerAddress(final String value) {
        brokerAddress = value;
    }

    /**
     * Returns broker port.
     *
     * @return Broker port.
     */
    public final int getBrokerPort() {
        return brokerPort;
    }

    /**
     * Sets broker port.
     *
     * @param value Broker port.
     */
    public final void setBrokerPort(final int value) {
        brokerPort = value;
    }

    /**
     * Returns (Unique) Bridge name.
     *
     * @return (Unique) Bridge name.
     */
    public final String getName() {
        return name;
    }

    /**
     * Sets (Unique) Bridge name.
     *
     * @param value (Unique) Bridge name.
     */
    public final void setName(final String value) {
        name = value;
    }

    /**
     * Returns connections.
     *
     * @return the mutable list of configured media endpoints
     */
    public final List<GXMedia> getConnections() {
        return connections;
    }
}
