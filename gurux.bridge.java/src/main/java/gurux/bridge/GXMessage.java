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
 * Carries the JSON bridge protocol identifier, type, sender, frame and remote error.
 */
public class GXMessage {
    /**
     * Message Id.
     */
    private short id;

    /**
     * Message type.
     */
    private byte type;

    /**
     * Sender ID.
     */
    private String sender;

    /**
     * Sent or received frame.
     */
    private String frame;
    /**
     * Occurred exception.
     */
    private String exception;

    /**
     * Returns message Id.
     *
     * @return Message Id.
     */
    public final short getId() {
        return id;
    }

    /**
     * Sets message Id.
     *
     * @param value Message Id.
     */
    public final void setId(final short value) {
        id = value;
    }

    /**
     * Returns message type.
     *
     * @return Message type.
     */
    public final byte getType() {
        return type;
    }

    /**
     * Sets message type.
     *
     * @param value Message type.
     */
    public final void setType(final byte value) {
        type = value;
    }

    /**
     * Returns sender ID.
     *
     * @return Sender ID.
     */
    public final String getSender() {
        return sender;
    }

    /**
     * Sets sender ID.
     *
     * @param value Sender ID.
     */
    public final void setSender(final String value) {
        sender = value;
    }

    /**
     * Returns sent or received frame.
     *
     * @return Sent or received frame.
     */
    public final String getFrame() {
        return frame;
    }

    /**
     * Sets sent or received frame.
     *
     * @param value Sent or received frame.
     */
    public final void setFrame(final String value) {
        frame = value;
    }

    /**
     * Returns occurred exception.
     *
     * @return Occurred exception.
     */
    public final String getException() {
        return exception;
    }

    /**
     * Sets occurred exception.
     *
     * @param value Occurred exception.
     */
    public final void setException(String value) {
        exception = value;
    }
    /** Creates a bridge message with zero numeric values and unset text fields. */
    public GXMessage() {
    }
}
