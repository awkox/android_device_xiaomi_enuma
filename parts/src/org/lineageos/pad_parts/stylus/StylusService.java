/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pad_parts.stylus;

import android.app.Service;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.UserHandle;
import android.util.Log;

public class StylusService extends Service implements StylusObserver.StylusListener {

    private static final String TAG = "StylusService";
    private static final boolean DEBUG = true;

    private static final int MAX_PUSH_ATTEMPTS = 5;
    private static final long PUSH_RETRY_DELAY_MS = 2000;

    private StylusObserver mObserver;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private int mPushAttempts = 0;

    private String mCurrentMac = null;

    @Override
    public void onCreate() {
        if (DEBUG) Log.d(TAG, "Creating service");
        super.onCreate();

        mObserver = new StylusObserver(this);
        mObserver.startListening();

        pushStylusCompatible();
    }

    /**
     * Send the stylus compatibility setting to the HAL.
     */
    private void pushStylusCompatible() {
        if (StylusUtils.pushStylusCompatible(this)) {
            mPushAttempts = 0;
            return;
        }
        if (++mPushAttempts < MAX_PUSH_ATTEMPTS) {
            if (DEBUG) Log.d(TAG, "Retrying push in " + PUSH_RETRY_DELAY_MS + " ms");
            mHandler.postDelayed(this::pushStylusCompatible, PUSH_RETRY_DELAY_MS);
        } else {
            Log.w(TAG, "Failed to update stylus setting after " + mPushAttempts + " attempts");
        }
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

        mHandler.removeCallbacksAndMessages(null);
        mObserver.stopListening();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onVisibilityChanged(boolean visibility, String mac) {
        if (DEBUG) Log.d(TAG, String.format("onVisibilityChanged %b %s", visibility, mac));
        mCurrentMac = visibility ? mac : null;

        // Re-send the setting in case the HAL has restarted.
        pushStylusCompatible();

        if (mCurrentMac != null) {
            if (DEBUG) Log.d(TAG, "updateBluetoothDeviceInfo");
            StylusUtils.updateBluetoothDeviceInfo(mCurrentMac);
        }

        Intent receiverIntent = new Intent(StylusReceiver.INTENT_ACTION_STYLUS_VISIBILITY_CHANGED)
                .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY_BEFORE_BOOT)
                .setPackage(StylusUtils.RECEIVER_PACKAGE)
                .putExtra(StylusReceiver.EXTRA_MAC_ADDRESS, mac);

        sendBroadcastAsUser(receiverIntent, UserHandle.CURRENT);
    }

}
