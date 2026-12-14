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

import gurux.common.IGXMedia;

/**
 * Describes a bridge media endpoint and its transport settings.
 */
public class GXMedia {
    /**
     * Media name.
     */
    private String name;
    /**
     * Media type.
     */
    private String type;

    /**
     * Media settings.
     */
    private String settings;

    /**
     * Wait time in seconds if optical head is used. Default is 5 seconds
     */
    private int waitTime;
    /**
     * Maximum baud rate. It's not used if value is Zero.
     */
    private int maximumBaudRate;

    /*
     * Media.
     */
    /**
     * Concrete transport associated with this bridge media configuration.
     */
    private IGXMedia target;
    /**
     * Last received message.
     */
    private GXMessage message;

    /**
     * Returns media name.
     *
     * @return Media name.
     */
    public final String getName() {
        return name;
    }

    /**
     * Sets media name.
     *
     * @param value Media name.
     */
    public final void setName(final String value) {
        name = value;
    }

    /**
     * Returns media type.
     *
     * @return Media type.
     */
    public final String getType() {
        return type;
    }

    /**
     * Sets media type.
     *
     * @param value Media type.
     */
    public final void setType(final String value) {
        type = value;
    }

    /**
     * Returns media settings.
     *
     * @return Media settings.
     */
    public final String getSettings() {
        return settings;
    }

    /**
     * Sets media settings.
     *
     * @param value Media settings.
     */
    public final void setSettings(final String value) {
        settings = value;
    }

    /**
     * Is optical head (probe) used to read the meter.
     */
    private boolean useOpticalHead;

    /**
     * Returns is optical head (probe) used to read the meter.
     *
     * @return Is optical head (probe) used to read the meter.
     */
    public final boolean isUseOpticalHead() {
        return useOpticalHead;
    }

    /**
     * Returns the value using the legacy accessor.
     * @return the same value as {@link #isUseOpticalHead()}
     * @deprecated Use {@link #isUseOpticalHead()} instead.
     */
    @Deprecated
    public final boolean getUseOpticalHead() {
        return isUseOpticalHead();
    }

    /**
     * Sets is optical head (probe) used to read the meter.
     *
     * @param value Is optical head (probe) used to read the meter.
     */
    public final void setUseOpticalHead(boolean value) {
        useOpticalHead = value;
    }

    /**
     * Returns wait time in seconds if optical head is used. Default is 5
     *         seconds.
     *
     * @return Wait time in seconds if optical head is used. Default is 5
     *         seconds
     */
    public final int getWaitTime() {
        return waitTime;
    }

    /**
     * Sets wait time in seconds if optical head is used. Default is 5
     *            seconds.
     *
     * @param value Wait time in seconds if optical head is used. Default is 5
     *            seconds
     */
    public final void setWaitTime(final int value) {
        waitTime = value;
    }

    /**
     * Returns maximum baud rate. It's not used if value is Zero.
     *
     * @return Maximum baud rate. It's not used if value is Zero.
     */
    public final int getMaximumBaudRate() {
        return maximumBaudRate;
    }

    /**
     * Sets maximum baud rate. It's not used if value is Zero.
     *
     * @param value Maximum baud rate. It's not used if value is Zero.
     */
    public final void setMaximumBaudRate(final int value) {
        maximumBaudRate = value;
    }

    /*
     * Media.
     */
    /**
     * Returns target.
     *
     * @return target.
     */
    public final IGXMedia getTarget() {
        return target;
    }

    /*
     * Media.
     */
    /**
     * Sets target.
     *
     * @param value value
     */
    public final void setTarget(IGXMedia value) {
        target = value;
    }

    /**
     * Last received message.
     *
     * @return Last received message.
     */
    public final GXMessage getMessage() {
        return message;
    }

    /**
     * Last received message.
     *
     * @param value value
     */
    public final void setMessage(GXMessage value) {
        message = value;
    }
    /** Creates an instance with the documented default settings. */
    public GXMedia() {
    }
}