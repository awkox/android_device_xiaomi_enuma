/*
 * Copyright (C) 2024 The Android Open Source Project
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

package org.lineageos.pad_parts;

import android.content.Context;

import com.android.settingslib.drawer.DynamicSummary;
import com.android.settingslib.drawer.EntriesProvider;
import com.android.settingslib.drawer.EntryController;
import com.android.settingslib.drawer.ProviderSwitch;

import java.util.ArrayList;
import java.util.List;

import org.lineageos.pad_parts.keyboard.KeyboardUtils;
import org.lineageos.pad_parts.utils.SettingsUtils;

public class SettingsProvider extends EntriesProvider {

    private static final String CATEGORY_KEYBOARD =
            "com.android.settings.category.ia.connect";
    private static final String CATEGORY_STYLUS =
            "com.android.settings.category.ia.development";

    @Override
    protected List<? extends EntryController> createEntryControllers() {
        final List<EntryController> controllers = new ArrayList<>(2);
        controllers.add(new KeyboardEntry());
        controllers.add(new StylusEntry());
        return controllers;
    }

    private final class KeyboardEntry extends EntryController
            implements ProviderSwitch, DynamicSummary {

        @Override
        public String getKey() {
            return SettingsUtils.KEYBOARD_ENABLE;
        }

        @Override
        protected MetaData getMetaData() {
            return new MetaData(CATEGORY_KEYBOARD)
                    .setTitle(R.string.keyboard_title)
                    .setOrder(3);
        }

        @Override
        public boolean isSwitchChecked() {
            return SettingsUtils.isSettingEnabled(
                    getContext(), SettingsUtils.KEYBOARD_ENABLE);
        }

        @Override
        public boolean onSwitchCheckedChanged(boolean checked) {
            SettingsUtils.setSettingEnabled(
                    getContext(), SettingsUtils.KEYBOARD_ENABLE, checked);
            return true;
        }

        @Override
        public String getSwitchErrorMessage(boolean attemptedChecked) {
            return null;
        }

        @Override
        public String getDynamicSummary() {
            final Context context = getContext();
            final boolean enabled = SettingsUtils.isSettingEnabled(
                    context, SettingsUtils.KEYBOARD_ENABLE);

            if (!enabled) {
                return context.getString(R.string.summary_disabled);
            }

            final boolean connected = KeyboardUtils.isKeyboardConnected();
            return context.getString(
                    connected
                            ? R.string.keyboard_connected
                            : R.string.keyboard_disconnected);
        }
    }

    private final class StylusEntry extends EntryController
            implements ProviderSwitch, DynamicSummary {

        @Override
        public String getKey() {
            return SettingsUtils.COMPATIBLE_STYLUS_ENABLE;
        }

        @Override
        protected MetaData getMetaData() {
            return new MetaData(CATEGORY_STYLUS)
                    .setTitle(R.string.stylus_enable_compatible_stylus_title);
        }

        @Override
        public boolean isSwitchChecked() {
            return SettingsUtils.isSettingEnabled(
                    getContext(), SettingsUtils.COMPATIBLE_STYLUS_ENABLE);
        }

        @Override
        public boolean onSwitchCheckedChanged(boolean checked) {
            return SettingsUtils.setSettingEnabled(
                    getContext(), SettingsUtils.COMPATIBLE_STYLUS_ENABLE, checked);
        }

        @Override
        public String getSwitchErrorMessage(boolean attemptedChecked) {
            return getContext().getString(R.string.stylus_enable_compatible_stylus_error);
        }

        @Override
        public String getDynamicSummary() {
            final Context context = getContext();
            final boolean enabled = SettingsUtils.isSettingEnabled(
                    context, SettingsUtils.COMPATIBLE_STYLUS_ENABLE);
            return context.getString(
                    enabled ? R.string.summary_enabled : R.string.summary_disabled);
        }
    }
}
