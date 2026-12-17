package com.limelight.binding.video;

import android.content.Context;
import android.view.Choreographer;
import android.view.Display;

/**
 * Measures the display's refresh rate over a stream, for later streams in the same display mode
 * to ask the host for a closer frame rate (DisplayRefreshRates).
 *
 * Only looks at a vsync about once a second. Starts over when the display mode changes, saving
 * what it had for the mode before. Runs on the main thread.
 */
public class DisplayRefreshTracker implements Choreographer.FrameCallback {
    private static final long SAMPLE_INTERVAL_MS = 1000;

    private final Context context;
    private final Display display;
    private String modeKey;
    // Finds a rough rate first, to count the vsyncs between samples with
    private VsyncRateEstimator estimator;
    private LongRefreshFit fit;
    private boolean saved;
    private boolean stopped;

    private DisplayRefreshTracker(Context context, Display display) {
        this.context = context;
        this.display = display;
    }

    public static DisplayRefreshTracker start(Context context, Display display) {
        DisplayRefreshTracker tracker = new DisplayRefreshTracker(context, display);
        tracker.restart(DisplayRefreshRates.key(display));
        Choreographer.getInstance().postFrameCallback(tracker);
        return tracker;
    }

    // Saves the rate if the stream was long enough for one
    public void stop() {
        if (!stopped) {
            stopped = true;
            save();
        }
    }

    private void restart(String key) {
        modeKey = key;
        fit = null;
        saved = false;
        float nominalHz = display.getRefreshRate();
        estimator = nominalHz > 0 ? new VsyncRateEstimator(nominalHz) : null;
    }

    private void save() {
        if (fit != null && fit.hz() > 0) {
            DisplayRefreshRates.saveFromStream(context, modeKey, fit.hz(), fit.spanSeconds());
            saved = true;
        }
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (stopped) {
            return;
        }

        String key = DisplayRefreshRates.key(display);
        if (!key.equals(modeKey) || (fit == null && estimator == null)) {
            save();
            restart(key);
        }
        else if (fit == null) {
            double roughHz = estimator.add(frameTimeNanos);
            if (roughHz > 0) {
                fit = new LongRefreshFit(roughHz);
                estimator = null;
            }
        }
        else {
            fit.add(frameTimeNanos);
            // As soon as there's a rate, in case the stream doesn't end cleanly
            if (!saved) {
                save();
            }
        }

        if (fit == null) {
            Choreographer.getInstance().postFrameCallback(this);
        }
        else {
            Choreographer.getInstance().postFrameCallbackDelayed(this, SAMPLE_INTERVAL_MS);
        }
    }
}
