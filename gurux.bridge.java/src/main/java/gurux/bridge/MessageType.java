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

/**
 * Describes message types.
 */
public final class MessageType {
    /**
     * Connection is open.
     */
    public static final byte OPEN = 0;
    /**
     * Message is sent by client.
     */
    public static final byte SEND = 1;
    /**
     * Message is received from the meter/device.
     */
    public static final byte RECEIVE = 2;
    /**
     * Connection is closed.
     */
    public static final byte CLOSE = 3;
    /**
     * Occurred exception.
     */
    public static final byte EXCEPTION = 4;
    /** Creates an instance with the documented default settings. */
    public MessageType() {
    }
}
