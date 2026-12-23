package com.limelight.utils;

import android.annotation.SuppressLint;

/**
 * Switches for comparing behavior during development: adb shell setprop [name] 0
 */
public class DebugProperty {
    @SuppressLint("PrivateApi")
    public static boolean isEnabled(String name) {
        try {
            Object value = Class.forName("android.os.SystemProperties")
                    .getMethod("get", String.class)
                    .invoke(null, name);
            return !"0".equals(value);
        } catch (Exception e) {
            return true;
        }
    }
}
