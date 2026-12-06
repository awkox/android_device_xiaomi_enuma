/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pad_parts.keyboard;

import android.util.Log;

/** Parses keyboard MCU reports. */
final class KeyboardProtocol {

    private static final String TAG = "KeyboardProtocol";
    private static final boolean DEBUG = true;

    private static final int REPORT_ID = 0x26;
    private static final int TARGET_KEYBOARD = 0x38;
    private static final int CMD_CONNECT_STATE = 0xA2;
    private static final int MIN_REPORT_LENGTH = 19;

    private KeyboardProtocol() {
    }

    /**
     * Parse the connection state from an MCU report.
     *
     * @return true if connected, false if disconnected, or null if the
     *         report does not contain a valid connection state
     */
    static Boolean parseReport(byte[] buf, int len) {
        // The original implementation does not validate the report checksum.
        if (len < MIN_REPORT_LENGTH) {
            return null;
        }
        if ((buf[0] & 0xFF) != REPORT_ID || (buf[2] & 0xFF) != TARGET_KEYBOARD) {
            return null;
        }
        if ((buf[4] & 0xFF) != CMD_CONNECT_STATE) {
            return null;
        }

        final int status = buf[9] & 0xFF;
        if (DEBUG) Log.d(TAG, String.format("connect state: %02x", status));

        if ((buf[18] & 0xFF) == 1) {           // overcharged
            return null;
        }
        if ((status & 0x03) == 1) {            // TRX check failed
            return null;
        }
        if ((status & 0x63) == 0x43) {         // pin connect failed
            return null;
        }
        if ((status & 0x03) == 0) {            // disconnected
            return Boolean.FALSE;
        }
        if ((status & 0x63) == 0x23) {         // connected
            return Boolean.TRUE;
        }
        return null;                           // unhandled
    }
}
