/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pad_parts.keyboard;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.IBinder;
import android.util.Log;

import org.lineageos.pad_parts.utils.SettingsUtils;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

public class KeyboardService extends Service {

    private static final String TAG = "KeyboardService";
    private static final boolean DEBUG = true;

    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();

    private KeyboardLink mLink;

    private final BroadcastReceiver mUsbReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            final UsbDevice device =
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice.class);
            if (!KeyboardLink.isKeyboard(device)) {
                return;
            }

            final String action = intent.getAction();
            if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(action)) {
                if (DEBUG) Log.d(TAG, "USB attached: " + device.getDeviceName());
                post(() -> onUsbAttached(device));
            } else if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(action)) {
                if (DEBUG) Log.d(TAG, "USB detached: " + device.getDeviceName());
                post(KeyboardService.this::onUsbDetached);
            }
        }
    };

    private void post(Runnable task) {
        try {
            mExecutor.execute(task);
        } catch (RejectedExecutionException e) {
            // service is shutting down
        }
    }

    @Override
    public void onCreate() {
        if (DEBUG) Log.d(TAG, "Creating service");
        super.onCreate();

        mLink = new KeyboardLink(this);

        // Register before powering the case so its enumeration is not missed.
        final IntentFilter filter = new IntentFilter();
        filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        registerReceiver(mUsbReceiver, filter, Context.RECEIVER_EXPORTED);

        KeyboardUtils.enableKeyboard(true);
        // Reapply the state in case the service was restarted.
        applyConnectedState();
        mExecutor.execute(this::scanAttached);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (DEBUG) Log.d(TAG, "Starting service");
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (DEBUG) Log.d(TAG, "Destroying service");
        super.onDestroy();

        unregisterReceiver(mUsbReceiver);
        mExecutor.shutdownNow();
        mLink.close();
        updateConnected(false);
        KeyboardUtils.enableKeyboard(false);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // Check for an already connected keyboard when the service starts.
    private void scanAttached() {
        final UsbDevice device = mLink.findKeyboard();
        if (device == null) {
            updateConnected(false);
            return;
        }
        if (DEBUG) Log.d(TAG, "keyboard already attached: " + device.getDeviceName());
        onUsbAttached(device);
    }

    private void onUsbAttached(UsbDevice device) {
        final Boolean connected = mLink.readConnectionState(device);
        if (connected == null) {
            // No verdict: the official path does not notify, keep the state.
            Log.i(TAG, "no connect state heard from " + device.getDeviceName());
            return;
        }
        updateConnected(connected);
    }

    private void onUsbDetached() {
        mLink.close();
        updateConnected(false);
    }

    private void updateConnected(boolean connected) {
        if (KeyboardUtils.isKeyboardConnected() == connected) {
            return;
        }

        KeyboardUtils.setKeyboardConnected(connected);
        if (DEBUG) Log.d(TAG, "connected: " + connected);
        applyConnectedState();
    }

    /** Apply the IME and Settings updates for the current connection state. */
    private void applyConnectedState() {
        final boolean connected = KeyboardUtils.isKeyboardConnected();
        KeyboardUtils.setShowImeWithHardKeyboard(this, !connected);
        SettingsUtils.notifySettingChange(this, SettingsUtils.KEYBOARD_ENABLE);
    }
}
