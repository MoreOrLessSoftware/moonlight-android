package com.limelight.binding.video;

import java.util.ArrayList;

/**
 * Works out the refresh rate from vsync times, once they show a steady one.
 *
 * Vsync times can shift by a few milliseconds while an app is opening or the display changes
 * mode, even between modes with the same rate. A line fitted across a 3 ms shift was 0.7 Hz off
 * at 120 Hz, which costs a frame every 1.3 seconds for the whole stream. So the latest vsyncs
 * only count when their two halves and the whole all give the same rate, and the window moves
 * on until they do.
 *
 * How exact the times are depends on the device: an iPlay 70 mini Ultra's fit a line to about
 * 1 ppm over half a second, while a Pixel 10 Pro's and a Shield's are often 0.2 ms off and take
 * a second to average out.
 */
class VsyncRateEstimator {
    private static final long SHORT_WINDOW_NS = 500_000_000L;
    private static final double SHORT_WINDOW_SPREAD = 20e-6;
    private static final long LONG_WINDOW_NS = 1_000_000_000L;
    private static final double LONG_WINDOW_SPREAD = 300e-6;
    // How far any vsync may be from the line. A shift in the middle of the window leaves about
    // half its size here.
    private static final double MAX_RESIDUAL_NS = 600_000;
    // Displays run a little off their nominal rate (143.65 Hz for 144), but not by this much
    private static final double MAX_NOMINAL_ERROR = 0.01;
    private static final int MIN_VSYNCS = 12;

    private final double nominalPeriodNs;
    private final ArrayList<Long> times = new ArrayList<>();
    // Which vsync each time is, as callbacks the main thread missed leave gaps
    private final ArrayList<Long> indexes = new ArrayList<>();

    VsyncRateEstimator(double nominalHz) {
        nominalPeriodNs = 1e9 / nominalHz;
    }

    // Takes the next vsync's time. Returns the refresh rate in Hz, or 0 if it isn't clear yet.
    double add(long vsyncNs) {
        if (times.isEmpty()) {
            indexes.add(0L);
        }
        else {
            // Counted from the previous vsync, so a rate off nominal doesn't add up to a vsync
            int last = times.size() - 1;
            long vsyncs = Math.round((vsyncNs - times.get(last)) / nominalPeriodNs);
            if (vsyncs < 1) {
                return 0;
            }
            indexes.add(indexes.get(last) + vsyncs);
        }
        times.add(vsyncNs);

        double hz = rateOver(SHORT_WINDOW_NS, SHORT_WINDOW_SPREAD);
        return hz > 0 ? hz : rateOver(LONG_WINDOW_NS, LONG_WINDOW_SPREAD);
    }

    // The rate over the latest windowNs, or 0 if there isn't that much yet or it isn't steady
    private double rateOver(long windowNs, double maxSpread) {
        int end = times.size();
        int start = end - 1;
        while (start >= 0 && times.get(end - 1) - times.get(start) < windowNs) {
            start--;
        }
        if (start < 0 || end - start < MIN_VSYNCS) {
            return 0;
        }

        int middle = (start + end) / 2;
        double whole = period(start, end);
        double first = period(start, middle + 1);
        double second = period(middle, end);
        double spread = Math.max(whole, Math.max(first, second)) - Math.min(whole, Math.min(first, second));
        if (spread > nominalPeriodNs * maxSpread || maxResidual(start, end, whole) > MAX_RESIDUAL_NS) {
            return 0;
        }
        return Math.abs(nominalPeriodNs / whole - 1) <= MAX_NOMINAL_ERROR ? 1e9 / whole : 0;
    }

    private double meanTime(int start, int end) {
        double sum = 0;
        for (int i = start; i < end; i++) {
            sum += times.get(i) - times.get(start);
        }
        return sum / (end - start);
    }

    private double meanIndex(int start, int end) {
        double sum = 0;
        for (int i = start; i < end; i++) {
            sum += indexes.get(i) - indexes.get(start);
        }
        return sum / (end - start);
    }

    // Least squares fit of vsync time against index, over [start, end)
    private double period(int start, int end) {
        double meanTime = meanTime(start, end);
        double meanIndex = meanIndex(start, end);
        double sxx = 0, sxy = 0;
        for (int i = start; i < end; i++) {
            double x = indexes.get(i) - indexes.get(start) - meanIndex;
            sxx += x * x;
            sxy += x * (times.get(i) - times.get(start) - meanTime);
        }
        return sxy / sxx;
    }

    private double maxResidual(int start, int end, double period) {
        double meanTime = meanTime(start, end);
        double meanIndex = meanIndex(start, end);
        double max = 0;
        for (int i = start; i < end; i++) {
            double expected = meanTime + period * (indexes.get(i) - indexes.get(start) - meanIndex);
            max = Math.max(max, Math.abs(times.get(i) - times.get(start) - expected));
        }
        return max;
    }
}
