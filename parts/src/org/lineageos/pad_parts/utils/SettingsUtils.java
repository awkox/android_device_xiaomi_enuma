/*
 * Copyright (C) 2024 The CyanogenMod Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.lineageos.pad_parts.utils;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.preference.PreferenceManager;
import android.util.Log;

import org.lineageos.pad_parts.keyboard.KeyboardUtils;
import org.lineageos.pad_parts.stylus.StylusUtils;

import static com.android.settingslib.drawer.SwitchesProvider.METHOD_GET_DYNAMIC_SUMMARY;
// import static com.android.settingslib.drawer.SwitchesProvider.METHOD_IS_CHECKED;

public final class SettingsUtils {

    private static final boolean DEBUG = true;
    private static final String TAG = "SettingsUtils";

    public static final String AUTHORITY_SETTINGS = "org.lineageos.pad_parts.settings";

    public static final String KEYBOARD_ENABLE = "keyboard_enable";
    public static final String COMPATIBLE_STYLUS_ENABLE = "compatible_stylus_enable";

    public static boolean isValidSwitchKey(String key) {
        return KEYBOARD_ENABLE.equals(key)
                || COMPATIBLE_STYLUS_ENABLE.equals(key);
    }

    public static boolean isSettingEnabled(Context context, String prefKey) {
        if (context == null || !isValidSwitchKey(prefKey)) {
            return false;
        }

        return PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(prefKey, false);
    }

    public static boolean setSettingEnabled(Context context, String prefKey, boolean enabled) {
        if (DEBUG) Log.d(TAG, "setSettingEnabled: " + prefKey + " enabled: " + enabled);
        if (context == null || !isValidSwitchKey(prefKey)) {
            return false;
        }

        final boolean previous = isSettingEnabled(context, prefKey);
        PreferenceManager.getDefaultSharedPreferences(context)
                .edit().putBoolean(prefKey, enabled).commit();

        if (checkService(context, prefKey)) {
            return true;
        }

        // Restore the previous value if the update fails.
        Log.w(TAG, "checkService failed for " + prefKey + ", reverting to " + previous);
        PreferenceManager.getDefaultSharedPreferences(context)
                .edit().putBoolean(prefKey, previous).commit();
        return false;
    }

    /** @return whether the setting was applied */
    private static boolean checkService(Context context, String key) {
        if (DEBUG) Log.d(TAG, "checkService: " + key);
        if (context == null || !isValidSwitchKey(key)) {
            return false;
        }

        switch (key) {
            case KEYBOARD_ENABLE:
                KeyboardUtils.checkKeyboardService(context);
                return true;
            case COMPATIBLE_STYLUS_ENABLE:
                return StylusUtils.applyStylusEnableState(context);
            default:
                return false;
        }
    }

    public static void notifySettingChange(Context context, String key) {
        if (DEBUG) Log.d(TAG, "notifyChange: " + key);
        if (context == null || !isValidSwitchKey(key)) {
            return;
        }

        ContentResolver resolver = context.getContentResolver();
        resolver.notifyChange(buildSettingProviderUri(METHOD_GET_DYNAMIC_SUMMARY, key), null);
        // resolver.notifyChange(buildSettingProviderUri(METHOD_IS_CHECKED, key), null);
    }

    private static Uri buildSettingProviderUri(String method, String key) {
        return new Uri.Builder()
                .scheme(ContentResolver.SCHEME_CONTENT)
                .authority(AUTHORITY_SETTINGS)
                .appendPath(method)
                .appendPath(key)
                .build();
    }

}
