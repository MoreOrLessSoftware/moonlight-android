package com.limelight.preferences;

import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.DisplayCutout;
import android.view.WindowInsets;

import com.limelight.R;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// The resolutions and frame rates this device's display offers, by value with their
// names. These are the resolution and frame rate lists until they're edited.
class DeviceDisplayOptions {
    // The resolutions the display supports, plus each one with any cutout's insets removed
    static Map<String, CharSequence> getResolutions(Activity activity) {
        Map<String, CharSequence> resolutions = new LinkedHashMap<>();
        Display display = activity.getWindowManager().getDefaultDisplay();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            // Add a native resolution with any insets included for users that don't want content
            // behind the notch of their display
            boolean hasInsets = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                DisplayCutout cutout = getCutout(activity, display);
                if (cutout != null) {
                    int widthInsets = cutout.getSafeInsetLeft() + cutout.getSafeInsetRight();
                    int heightInsets = cutout.getSafeInsetBottom() + cutout.getSafeInsetTop();

                    if (widthInsets != 0 || heightInsets != 0) {
                        DisplayMetrics metrics = new DisplayMetrics();
                        display.getRealMetrics(metrics);

                        int width = Math.max(metrics.widthPixels - widthInsets, metrics.heightPixels - heightInsets);
                        int height = Math.min(metrics.widthPixels - widthInsets, metrics.heightPixels - heightInsets);

                        addNativeResolutions(activity, resolutions, width, height, false);
                        hasInsets = true;
                    }
                }
            }

            for (Display.Mode candidate : display.getSupportedModes()) {
                // Some devices report their dimensions in the portrait orientation
                // where height > width. Normalize these to the conventional width > height
                // arrangement before we process them.
                int width = Math.max(candidate.getPhysicalWidth(), candidate.getPhysicalHeight());
                int height = Math.min(candidate.getPhysicalWidth(), candidate.getPhysicalHeight());
                addNativeResolutions(activity, resolutions, width, height, hasInsets);
            }
        }

        // Before Android 6, or if the display reports no modes, use its current size.
        // We can get the true metrics via the getRealMetrics() function (unlike the lies
        // that getWidth() and getHeight() tell to us).
        if (resolutions.isEmpty()) {
            DisplayMetrics metrics = new DisplayMetrics();
            display.getRealMetrics(metrics);
            int width = Math.max(metrics.widthPixels, metrics.heightPixels);
            int height = Math.min(metrics.widthPixels, metrics.heightPixels);
            addNativeResolutions(activity, resolutions, width, height, false);
        }

        // A standard step down from native: 1080p if the display is bigger than it, else
        // 720p if the display is bigger than that (a 1080p display gets neither)
        if (holdsResolution(resolutions, 1920, 1080, true)) {
            addStandardResolution(activity, resolutions, PreferenceConfiguration.RES_1080P, R.string.resolution_1080p);
        }
        else if (!holdsResolution(resolutions, 1920, 1080, false) &&
                holdsResolution(resolutions, 1280, 720, true)) {
            addStandardResolution(activity, resolutions, PreferenceConfiguration.RES_720P, R.string.resolution_720p);
        }

        return resolutions;
    }

    // Each of the display's resolutions scaled to 75% and 125%, for adding to the list
    static Map<String, CharSequence> getScaledResolutions(Activity activity) {
        Map<String, CharSequence> resolutions = new LinkedHashMap<>();
        Display display = activity.getWindowManager().getDefaultDisplay();

        List<int[]> sizes = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            for (Display.Mode mode : display.getSupportedModes()) {
                sizes.add(new int[] {mode.getPhysicalWidth(), mode.getPhysicalHeight()});
            }
        }
        if (sizes.isEmpty()) {
            DisplayMetrics metrics = new DisplayMetrics();
            display.getRealMetrics(metrics);
            sizes.add(new int[] {metrics.widthPixels, metrics.heightPixels});
        }

        for (float scale : new float[] {0.75f, 1.25f}) {
            String name = activity.getString(R.string.resolution_scaled_native, Math.round(scale * 100));
            for (int[] size : sizes) {
                int width = scaleDimension(Math.max(size[0], size[1]), scale);
                int height = scaleDimension(Math.min(size[0], size[1]), scale);
                if (width > ResolutionListPreference.MAX_WIDTH || height > ResolutionListPreference.MAX_HEIGHT) {
                    continue;
                }
                if (PreferenceConfiguration.isSquarishScreen(width, height)) {
                    addScaledResolution(resolutions, height + "x" + width, name);
                }
                addScaledResolution(resolutions, width + "x" + height, name);
            }
        }

        return resolutions;
    }

    // Rounded to an even number, which video encoders need
    private static int scaleDimension(int dimension, float scale) {
        return Math.round(dimension * scale / 2) * 2;
    }

    private static void addScaledResolution(Map<String, CharSequence> resolutions, String value, String name) {
        if (!resolutions.containsKey(value)) {
            resolutions.put(value, ResolutionListPreference.getEntryName(value, name));
        }
    }

    // Whether any of the resolutions holds the given size, and with bigger, is bigger than it
    private static boolean holdsResolution(Map<String, CharSequence> resolutions, int width, int height,
                                           boolean bigger) {
        for (String value : resolutions.keySet()) {
            String[] parts = value.split("x");
            if (parts.length != 2) {
                continue;
            }
            int w = PreferenceHelp.parsePositiveInt(parts[0]);
            int h = PreferenceHelp.parsePositiveInt(parts[1]);
            int longSide = Math.max(w, h);
            int shortSide = Math.min(w, h);
            if (longSide >= width && shortSide >= height && (!bigger || longSide > width || shortSide > height)) {
                return true;
            }
        }
        return false;
    }

    private static void addStandardResolution(Context context, Map<String, CharSequence> resolutions,
                                              String value, int nameId) {
        if (!resolutions.containsKey(value)) {
            resolutions.put(value, ResolutionListPreference.getEntryName(value, context.getString(nameId)));
        }
    }

    // The refresh rates the display supports, and half of each one from 60 Hz up
    @SuppressWarnings("deprecation")
    static Map<String, CharSequence> getFrameRates(Activity activity) {
        Map<String, CharSequence> frameRates = new LinkedHashMap<>();
        Display display = activity.getWindowManager().getDefaultDisplay();

        addRefreshRate(activity, frameRates, display.getRefreshRate());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            for (Display.Mode mode : display.getSupportedModes()) {
                addRefreshRate(activity, frameRates, mode.getRefreshRate());
            }
        }
        else {
            for (float refreshRate : display.getSupportedRefreshRates()) {
                addRefreshRate(activity, frameRates, refreshRate);
            }
        }

        // In case the display reports no usable rate at all
        if (frameRates.isEmpty()) {
            addRefreshRate(activity, frameRates, 60);
        }

        return frameRates;
    }

    private static DisplayCutout getCutout(Activity activity, Display display) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Use the much nicer Display.getCutout() API on Android 10+
            return display.getCutout();
        }

        // Android 9 only: the window's insets, once it's attached, or the ones the
        // settings saw when they were opened
        WindowInsets insets = activity.getWindow().getDecorView().getRootWindowInsets();
        if (insets != null && insets.getDisplayCutout() != null) {
            return insets.getDisplayCutout();
        }
        return StreamSettings.displayCutoutP;
    }

    private static void addNativeResolution(Context context, Map<String, CharSequence> resolutions,
                                            int nativeWidth, int nativeHeight, boolean insetsRemoved, boolean portrait) {
        String newName = context.getString(insetsRemoved ?
                R.string.resolution_prefix_native_fullscreen :
                R.string.resolution_prefix_native);

        if (PreferenceConfiguration.isSquarishScreen(nativeWidth, nativeHeight)) {
            // These names come in parentheses, like "(Landscape)"
            newName += " " + context.getString(portrait ?
                    R.string.resolution_prefix_native_portrait :
                    R.string.resolution_prefix_native_landscape).trim();
        }

        String newValue = nativeWidth + "x" + nativeHeight;
        if (!resolutions.containsKey(newValue)) {
            resolutions.put(newValue, ResolutionListPreference.getEntryName(newValue, newName));
        }
    }

    private static void addNativeResolutions(Context context, Map<String, CharSequence> resolutions,
                                             int nativeWidth, int nativeHeight, boolean insetsRemoved) {
        if (PreferenceConfiguration.isSquarishScreen(nativeWidth, nativeHeight)) {
            addNativeResolution(context, resolutions, nativeHeight, nativeWidth, insetsRemoved, true);
        }
        addNativeResolution(context, resolutions, nativeWidth, nativeHeight, insetsRemoved, false);
    }

    private static void addFrameRate(Context context, Map<String, CharSequence> frameRates, int frameRate) {
        if (frameRate <= 0) {
            return;
        }

        String value = Integer.toString(frameRate);
        if (!frameRates.containsKey(value)) {
            frameRates.put(value, FpsListPreference.getEntryName(context, value));
        }
    }

    // A refresh rate, and half of it from 60 Hz up for streaming at every other refresh
    private static void addRefreshRate(Context context, Map<String, CharSequence> frameRates, float refreshRate) {
        int rounded = Math.round(refreshRate);
        addFrameRate(context, frameRates, rounded);
        if (rounded >= 60) {
            addFrameRate(context, frameRates, Math.round(refreshRate / 2));
        }
    }
}
