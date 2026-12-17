package com.limelight.binding.video;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.view.Display;

import com.limelight.LimeLog;

import java.util.Locale;

/**
 * The refresh rates measured for each display mode, remembered for later streams.
 *
 * A measurement before a stream takes about a second, and on displays with noisy vsync times it
 * comes out up to 0.03 Hz off at 120 Hz. One made over a whole stream (DisplayRefreshTracker) is
 * good to a few thousandths, which is also about as much as a Pixel 10 Pro's real rate wanders, so
 * the next stream in the same mode goes by that.
 */
final class DisplayRefreshRates {
    private static final String BEFORE_STREAM_PREFS = "DisplayRefreshRate";
    private static final String STREAM_PREFS = "StreamRefreshRate";

    // Further apart than the noise in a measurement before a stream, it's a different display with
    // the same name and mode, or the display has changed
    private static final double MAX_DIFFERENCE = 600e-6;

    private DisplayRefreshRates() {
    }

    // Names the display and its mode, as mode IDs can change between boots
    static String key(Display display) {
        String size = "";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            size = display.getMode().getPhysicalWidth() + "x" + display.getMode().getPhysicalHeight();
        }
        return String.format(Locale.ROOT, "%s %s@%.3f", display.getName(), size, display.getRefreshRate());
    }

    private static SharedPreferences prefs(Context context, String name) {
        return context.getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    static void saveFromStream(Context context, String key, double hz, double seconds) {
        LimeLog.info(String.format(Locale.ROOT, "Display refreshed at %.4f Hz over %.0f s of the stream", hz, seconds));
        prefs(context, STREAM_PREFS).edit().putFloat(key, (float) hz).apply();
    }

    // Takes the rate measured before a stream, and returns the one to go by
    static double choose(Context context, String key, double measuredHz) {
        prefs(context, BEFORE_STREAM_PREFS).edit().putFloat(key, (float) measuredHz).apply();
        double streamHz = prefs(context, STREAM_PREFS).getFloat(key, 0);
        if (streamHz <= 0) {
            return measuredHz;
        }
        if (Math.abs(measuredHz / streamHz - 1) > MAX_DIFFERENCE) {
            LimeLog.warning(String.format(Locale.ROOT, "Not using %.4f Hz from an earlier stream, as it's too far off", streamHz));
            return measuredHz;
        }
        LimeLog.info(String.format(Locale.ROOT, "Using %.4f Hz, measured over an earlier stream", streamHz));
        return streamHz;
    }

    // The best rate known when the display couldn't be measured before a stream, or 0
    static double last(Context context, String key) {
        double streamHz = prefs(context, STREAM_PREFS).getFloat(key, 0);
        return streamHz > 0 ? streamHz : prefs(context, BEFORE_STREAM_PREFS).getFloat(key, 0);
    }
}
