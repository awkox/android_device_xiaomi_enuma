/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.dspvolume.xiaomi;

import android.app.Application;
import android.content.Intent;

public class DSPVolumeApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();

        startService(new Intent(this, VolumeListenerService.class));
    }
}
