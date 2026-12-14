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

import gurux.common.enums.TraceLevel;

/** Checks bridge configuration compatibility without a live broker or hardware. */
public final class GXBridgeCompatibilityCheck {
    /** Prevents construction of the standalone checks. */
    private GXBridgeCompatibilityCheck() { }

    /**
     * Verifies the legacy optical flag, formatted errors and reusable cleanup.
     * @param args unused command line arguments
     * @throws Exception if bridge setup produces an unexpected checked failure
     */
    public static void main(final String[] args) throws Exception {
        GXMedia media = new GXMedia();
        for (boolean value : new boolean[] { true, false }) {
            media.setUseOpticalHead(value);
            require(media.isUseOpticalHead() == value && media.getUseOpticalHead() == value,
                    "Legacy optical flag must observe the same state");
        }
        require(GXMedia.class.getMethod("getUseOpticalHead").isAnnotationPresent(Deprecated.class),
                "Legacy optical flag must advertise its replacement");
        media.setType("unsupported-test-media");
        Connection connection = new Connection();
        connection.getConnections().add(media);
        GXBridge bridge = new GXBridge();
        try {
            bridge.start(TraceLevel.OFF, "localhost", 1883, connection);
            throw new AssertionError("Unknown media must be rejected before connecting to a broker");
        } catch (RuntimeException expected) {
            require(expected.getMessage().contains("unsupported-test-media"),
                    "The localized error must identify the unsupported media");
        } finally {
            bridge.close();
            bridge.close();
        }
        require(!GXConsoleMessages.get("DeviceReplyTimeout").contains("{0}"),
                "The device timeout message must be available from the packaged bundle");
    }

    /**
     * Checks one bridge invariant.
     * @param condition expected invariant
     * @param message failure diagnostic
     * @throws AssertionError if the invariant does not hold
     */
    private static void require(final boolean condition, final String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}