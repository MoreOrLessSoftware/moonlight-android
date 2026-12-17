package com.limelight.binding.video;

/**
 * Fits the refresh rate to vsync times taken about a second apart over a whole stream.
 *
 * A vsync time that is 0.2 ms off puts a one second measurement 100 ppm or more out, but matters
 * little over a minute. Times that stop following the line (vsync shifted) start a new one, so
 * only an unbroken stretch counts.
 */
class LongRefreshFit {
    // Shorter stretches aren't enough better than the measurement made before the stream
    private static final double MIN_SPAN_NS = 30e9;
    private static final double MAX_DEVIATION_NS = 1_000_000;
    // Before this many, the line is too rough to tell whether a time follows it
    private static final int MIN_CHECKED_SAMPLES = 5;

    // Close enough to count the vsyncs between two times
    private final double roughPeriodNs;

    private long firstNs;
    private long lastNs;
    private long index;
    private int samples;
    private double sumX, sumY, sumXX, sumXY;

    private double bestSpanNs;
    private double bestHz;

    LongRefreshFit(double roughHz) {
        roughPeriodNs = 1e9 / roughHz;
    }

    void add(long vsyncNs) {
        if (samples > 0) {
            long vsyncs = Math.round((vsyncNs - lastNs) / roughPeriodNs);
            if (vsyncs < 1) {
                return;
            }
            index += vsyncs;
            if (samples >= MIN_CHECKED_SAMPLES) {
                double period = periodNs();
                double expected = sumY / samples + period * (index - sumX / samples);
                if (Math.abs(vsyncNs - firstNs - expected) > MAX_DEVIATION_NS) {
                    samples = 0;
                }
            }
        }
        if (samples == 0) {
            firstNs = vsyncNs;
            index = 0;
            sumX = sumY = sumXX = sumXY = 0;
        }

        double y = vsyncNs - firstNs;
        sumX += index;
        sumY += y;
        sumXX += (double) index * index;
        sumXY += index * y;
        samples++;
        lastNs = vsyncNs;

        if (y >= MIN_SPAN_NS && y >= bestSpanNs && samples >= MIN_CHECKED_SAMPLES) {
            bestSpanNs = y;
            bestHz = 1e9 / periodNs();
        }
    }

    private double periodNs() {
        return (samples * sumXY - sumX * sumY) / (samples * sumXX - sumX * sumX);
    }

    // The rate over the longest unbroken stretch, or 0 if none has been long enough
    double hz() {
        return bestHz;
    }

    double spanSeconds() {
        return bestSpanNs / 1e9;
    }
}
