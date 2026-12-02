/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pad_parts.stylus;

import android.content.Context;
import android.hardware.input.InputManager;
import android.os.UEventObserver;
import android.util.Log;
import android.view.InputDevice;

import java.util.Objects;

public class StylusObserver extends UEventObserver implements InputManager.InputDeviceListener {

    private static final String TAG = "StylusObserver";
    private static final boolean DEBUG = true;

    interface StylusListener {
        void onStylusConnected(boolean connected, int version);

        void onVisibilityChanged(boolean visibility, String mac);
    }

    private final InputManager mInputManager;
    private final StylusListener mListener;

    private boolean mConnected = false;
    private String mCurrentMac = null;

    public StylusObserver(Context context, StylusListener listener) {
        this.mInputManager = context.getSystemService(InputManager.class);
        this.mListener = listener;
    }

    @Override
    public void onUEvent(UEvent event) {
        String mac = StylusUtils.macFormat(event.get("POWER_SUPPLY_PEN_MAC"));

        if (!Objects.equals(mCurrentMac, mac)) {
            if (DEBUG) Log.d(TAG, String.format("stylus mac changed: %s", mac));

            mListener.onVisibilityChanged(mac != null, mac);
        }

        mCurrentMac = mac;
    }

    @Override
    public void onInputDeviceAdded(int deviceId) {
        if (mConnected) {
            return;
        }
        final InputDevice device = InputDevice.getDevice(deviceId);
        if (device == null) {
            return;
        }
        final int stylus = StylusUtils.getStylusVersion(device);
        if (stylus == -1) {
            return;
        }
        if (DEBUG) Log.d(TAG, "stylus connected");

        mConnected = true;
        mListener.onStylusConnected(true, stylus);
    }

    @Override
    public void onInputDeviceRemoved(int deviceId) {
        if (!mConnected) {
            return;
        }
        // Re-scan to account for other connected styluses.
        if (StylusUtils.getStylusVersion() != -1) {
            return;
        }
        if (DEBUG) Log.d(TAG, "stylus disconnected");

        mConnected = false;
        mListener.onStylusConnected(false, -1);
    }

    @Override
    public void onInputDeviceChanged(int deviceId) {
        if (DEBUG) Log.d(TAG, "onInputDeviceChanged");
    }

    public void startListening() {
        super.startObserving("POWER_SUPPLY_PEN_MAC");

        mInputManager.registerInputDeviceListener(this, null);
        // Initialize the state for devices already connected.
        mConnected = StylusUtils.getStylusVersion() != -1;
        if (mConnected && DEBUG) {
            Log.d(TAG, "stylus already connected");
        }
    }

    public void stopListening() {
        super.stopObserving();

        mInputManager.unregisterInputDeviceListener(this);
    }
}
