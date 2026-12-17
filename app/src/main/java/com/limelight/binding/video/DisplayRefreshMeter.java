package com.limelight.binding.video;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Choreographer;
import android.view.Display;

import com.limelight.LimeLog;

import java.util.Locale;

/**
 * Measures the display's actual refresh rate from vsync times.
 *
 * Android reports the nominal rate of the display mode (144 Hz), while the panel may run a
 * little off it (143.65 Hz on an iPlay 70 mini Ultra). A host that paces its frames to the
 * nominal rate drifts against our vsyncs, costing a repeated or skipped frame every few
 * seconds.
 *
 * Runs on the main thread. The display mode may still be switching when the stream starts, so
 * this waits for the mode that was asked for, starts over if the mode changes, and takes a rate
 * only once VsyncRateEstimator finds the vsyncs steady. If they never are, it goes by the rate
 * last measured in the same mode.
 */
public class DisplayRefreshMeter implements Choreographer.FrameCallback {
    public interface Listener {
        // Measured refresh rate, or 0 if it couldn't be measured
        void onMeasured(double refreshHz);
    }

    private static final String PREFS = "DisplayRefreshRate";

    // Frames right after starting can be delivered late while the main thread is busy
    private static final int SKIP_FRAMES = 5;
    // The mode asked for may never come (Battery Saver keeps 60 Hz), so don't wait long for it
    private static final long MODE_WAIT_NS = 1_000_000_000L;
    private static final long TIMEOUT_MS = 3000;

    private final Context context;
    private final Display display;
    private final int expectedModeId;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private VsyncRateEstimator estimator;
    private float nominalHz;
    private int modeId;
    private int skipped;
    private long firstFrameNs;
    private boolean done;

    private DisplayRefreshMeter(Context context, Display display, int expectedModeId, Listener listener) {
        this.context = context;
        this.display = display;
        this.expectedModeId = expectedModeId;
        this.listener = listener;
    }

    // expectedModeId is the display mode the window asked for, or 0 if it didn't ask for one
    public static DisplayRefreshMeter measure(Context context, Display display, int expectedModeId, Listener listener) {
        DisplayRefreshMeter meter = new DisplayRefreshMeter(context, display, expectedModeId, listener);
        meter.restart();
        Choreographer.getInstance().postFrameCallback(meter);
        meter.handler.postDelayed(meter::timedOut, TIMEOUT_MS);
        return meter;
    }

    // Stops the measurement without calling the listener
    public void cancel() {
        done = true;
        Choreographer.getInstance().removeFrameCallback(this);
        handler.removeCallbacksAndMessages(null);
    }

    /**
     * The frame rate for the host to run at so that its frames line up with our vsyncs: the
     * refresh rate divided by the whole number of vsyncs each frame is shown for. Returns 0
     * when the stream's frame rate doesn't divide the refresh rate (60 fps at 144 Hz), since
     * no host rate lines up with our vsyncs then.
     */
    public static double streamMatchedRate(double refreshHz, int streamFps) {
        if (refreshHz <= 0 || streamFps <= 0) {
            return 0;
        }
        long vsyncsPerFrame = Math.round(refreshHz / streamFps);
        if (vsyncsPerFrame < 1) {
            return 0;
        }
        double rate = refreshHz / vsyncsPerFrame;
        return Math.abs(rate - streamFps) <= streamFps * 0.02 ? rate : 0;
    }

    /**
     * Whether a stream faster than the display drops the same number of frames per vsync:
     * its frame rate is a whole multiple of the refresh rate (120 fps at 60 Hz). 144 fps at
     * 120 Hz isn't, so some vsyncs show a frame that was up longer than the others.
     */
    public static boolean streamIsRefreshMultiple(double refreshHz, int streamFps) {
        if (refreshHz <= 0 || streamFps <= 0) {
            return false;
        }
        long framesPerVsync = Math.round(streamFps / refreshHz);
        if (framesPerVsync < 1) {
            return false;
        }
        return Math.abs(refreshHz * framesPerVsync - streamFps) <= streamFps * 0.02;
    }

    private void restart() {
        nominalHz = display.getRefreshRate();
        modeId = currentModeId();
        skipped = 0;
        estimator = nominalHz > 0 ? new VsyncRateEstimator(nominalHz) : null;
    }

    private int currentModeId() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? display.getMode().getModeId() : 0;
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (done) {
            return;
        }
        if (firstFrameNs == 0) {
            firstFrameNs = frameTimeNanos;
        }

        boolean waitingForMode = expectedModeId != 0 && currentModeId() != expectedModeId &&
                frameTimeNanos - firstFrameNs < MODE_WAIT_NS;
        if (waitingForMode || estimator == null || currentModeId() != modeId || display.getRefreshRate() != nominalHz) {
            restart();
        }
        else if (skipped < SKIP_FRAMES) {
            skipped++;
        }
        else {
            double hz = estimator.add(frameTimeNanos);
            if (hz > 0) {
                LimeLog.info(String.format(Locale.ROOT, "Measured display refresh rate: %.4f Hz (nominal %.3f Hz) in %d ms",
                        hz, nominalHz, (frameTimeNanos - firstFrameNs) / 1_000_000));
                preferences().edit().putFloat(modeKey(), (float) hz).apply();
                finish(hz);
                return;
            }
        }
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void timedOut() {
        if (done) {
            return;
        }
        // The mode may have changed since the last vsync callback
        restart();
        double hz = preferences().getFloat(modeKey(), 0);
        if (hz > 0) {
            LimeLog.warning(String.format(Locale.ROOT, "Display refresh rate didn't settle; using %.4f Hz from last time", hz));
        }
        else {
            LimeLog.warning("Display refresh rate didn't settle; not measured");
        }
        finish(hz);
    }

    private SharedPreferences preferences() {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // Names the display and its mode, as mode IDs can change between boots
    private String modeKey() {
        String size = "";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            size = display.getMode().getPhysicalWidth() + "x" + display.getMode().getPhysicalHeight();
        }
        return String.format(Locale.ROOT, "%s %s@%.3f", display.getName(), size, nominalHz);
    }

    private void finish(double hz) {
        cancel();
        listener.onMeasured(hz);
    }
}
