/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pad_parts.keyboard;

import android.content.Context;
import android.hardware.usb.UsbConfiguration;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.os.SystemClock;
import android.util.Log;

import java.util.Arrays;

/** Handles USB communication with the keyboard MCU. */
final class KeyboardLink {

    private static final String TAG = "KeyboardLink";
    private static final boolean DEBUG = true;

    private static final int VENDOR_ID = 0x3206;
    private static final int PRODUCT_ID = 0x3FFC;

    private static final int REPORT_BUFFER_SIZE = 64;
    private static final int READ_BUDGET_MS = 20;
    private static final int READ_ATTEMPTS = 4;
    private static final long RETRY_INTERVAL_MS = 500;

    private final UsbManager mUsbManager;

    private UsbDeviceConnection mConnection;
    private UsbInterface mReportInterface;
    private UsbEndpoint mReportInEndpoint;

    KeyboardLink(Context context) {
        mUsbManager = (UsbManager) context.getSystemService(Context.USB_SERVICE);
    }

    static boolean isKeyboard(UsbDevice device) {
        return device != null
                && device.getVendorId() == VENDOR_ID
                && device.getProductId() == PRODUCT_ID;
    }

    UsbDevice findKeyboard() {
        for (UsbDevice device : mUsbManager.getDeviceList().values()) {
            if (isKeyboard(device)) {
                return device;
            }
        }
        return null;
    }

    /**
     * Read the keyboard connection state from the MCU.
     *
     * @return the connection state, or null if no valid state was received
     */
    Boolean readConnectionState(UsbDevice device) {
        if (!open(device)) {
            return null;
        }
        try {
            // The MCU may report its state several times during USB enumeration.
            for (int attempt = 0; attempt < READ_ATTEMPTS; attempt++) {
                if (attempt > 0) {
                    Thread.sleep(RETRY_INTERVAL_MS);
                }
                final Boolean state = readReports();
                if (state != null) {
                    return state;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            close();
        }
        return null;
    }

    synchronized void close() {
        if (mConnection == null) {
            return;
        }
        if (mReportInterface != null) {
            mConnection.releaseInterface(mReportInterface);
        }
        mConnection.close();
        mConnection = null;
        mReportInterface = null;
        mReportInEndpoint = null;
    }

    private synchronized boolean open(UsbDevice device) {
        close();
        if (!isKeyboard(device)) {
            return false;
        }

        final UsbInterface reportInterface = findReportInterface(device);
        if (reportInterface == null) {
            Log.i(TAG, "report interface not found");
            return false;
        }

        final UsbDeviceConnection connection = mUsbManager.openDevice(device);
        if (connection == null) {
            Log.i(TAG, "openDevice failed (permission?) for " + device.getDeviceName());
            return false;
        }
        if (!connection.claimInterface(reportInterface, true)) {
            Log.i(TAG, "claimInterface failed");
            connection.close();
            return false;
        }

        mConnection = connection;
        mReportInterface = reportInterface;
        mReportInEndpoint = reportInterface.getEndpoint(0);
        if (DEBUG) Log.d(TAG, "report channel open: " + device.getDeviceName());
        return true;
    }

    /**
     * Find the report interface, preferring interface ID 3 as the official
     * implementation does.
     */
    private static UsbInterface findReportInterface(UsbDevice device) {
        if (device.getConfigurationCount() == 0) {
            if (DEBUG) Log.i(TAG, "device has no configuration");
            return null;
        }
        final UsbConfiguration configuration = device.getConfiguration(0);

        UsbInterface fallback = null;
        for (int i = 0; i < configuration.getInterfaceCount(); i++) {
            final UsbInterface iface = configuration.getInterface(i);
            if (iface.getEndpointCount() != 1) {
                continue;
            }
            final UsbEndpoint endpoint = iface.getEndpoint(0);
            if (endpoint.getType() != UsbConstants.USB_ENDPOINT_XFER_BULK
                    || endpoint.getDirection() != UsbConstants.USB_DIR_IN) {
                continue;
            }
            if (iface.getId() == 3) {
                return iface;
            }
            if (fallback == null) {
                fallback = iface;
            }
        }
        return fallback;
    }

    /**
     * Read reports within the configured time budget.
     *
     * @return the last valid connection state, or null if none was received
     */
    private synchronized Boolean readReports() {
        final UsbDeviceConnection connection = mConnection;
        final UsbEndpoint endpoint = mReportInEndpoint;
        if (connection == null || endpoint == null) {
            return null;
        }

        final byte[] buf = new byte[REPORT_BUFFER_SIZE];
        final long deadline = SystemClock.uptimeMillis() + READ_BUDGET_MS;
        Boolean state = null;
        while (true) {
            final long remaining = deadline - SystemClock.uptimeMillis();
            if (remaining <= 0) {
                break;
            }
            Arrays.fill(buf, (byte) 0);
            // Limit each read to the remaining time budget.
            final int len = connection.bulkTransfer(endpoint, buf, buf.length,
                    (int) Math.max(1, remaining));
            if (len < 0) {
                break;
            }
            final Boolean frame = KeyboardProtocol.parseReport(buf, len);
            if (frame != null) {
                state = frame;
            }
        }
        return state;
    }
}
