/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pad_parts.keyboard;

import android.content.Context;
import android.content.Intent;
import android.os.UserHandle;
import android.provider.Settings.Secure;
import android.util.Log;

import org.lineageos.pad_parts.utils.SettingsUtils;

import vendor.xiaomi_enuma.peripherals.V1_0.IPeripherals;

public class KeyboardUtils {

    private static final String TAG = "KeyboardUtils";
    private static final boolean DEBUG = true;

    private static volatile boolean sConnected = false;

    public static void startService(Context context) {
        if (DEBUG) Log.d(TAG, "Starting service");
        context.startService(new Intent(context, KeyboardService.class));
    }

    protected static void stopService(Context context) {
        if (DEBUG) Log.d(TAG, "Stopping service");
        context.stopService(new Intent(context, KeyboardService.class));
    }

    public static void checkKeyboardService(Context context) {
        if (SettingsUtils.isSettingEnabled(context, SettingsUtils.KEYBOARD_ENABLE)) {
            startService(context);
        } else {
            stopService(context);
        }
    }

    protected static boolean enableKeyboard(boolean enable) {
        boolean result = false;
        try {
            IPeripherals peripherals = IPeripherals.getService();
            result = peripherals.setKeyboardEnable(enable);
        } catch (Exception e) {
            if (DEBUG) Log.e(TAG, e.toString());
        }

        if (DEBUG) Log.d(TAG, String.format("setKeyboardEnable flag: %b, result: %b", enable, result));
        return result;
    }

    public static boolean isKeyboardConnected() {
        return sConnected;
    }

    protected static void setKeyboardConnected(boolean connected) {
        sConnected = connected;
    }

    protected static void setShowImeWithHardKeyboard(Context context, boolean show) {
        Secure.putIntForUser(context.getContentResolver(), Secure.SHOW_IME_WITH_HARD_KEYBOARD,
                show ? 1 : 0, UserHandle.USER_CURRENT);
    }

}
