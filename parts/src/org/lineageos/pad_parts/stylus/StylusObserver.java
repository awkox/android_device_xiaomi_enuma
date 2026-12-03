/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pad_parts.stylus;

import android.os.UEventObserver;
import android.util.Log;

import java.util.Objects;

public class StylusObserver extends UEventObserver {

    private static final String TAG = "StylusObserver";
    private static final boolean DEBUG = true;

    interface StylusListener {
        void onVisibilityChanged(boolean visibility, String mac);
    }

    private final StylusListener mListener;

    private String mCurrentMac = null;

    public StylusObserver(StylusListener listener) {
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

    public void startListening() {
        super.startObserving("POWER_SUPPLY_PEN_MAC");
    }

    public void stopListening() {
        super.stopObserving();
    }
}
