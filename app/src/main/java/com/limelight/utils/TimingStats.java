package com.limelight.utils;

import com.limelight.LimeLog;

import java.util.Locale;

/**
 * Distribution of a duration, for a summary in the log. Written from one thread at a time.
 */
public class TimingStats {
    private static final int BUCKET_US = 50;

    private final String name;
    private final int[] buckets = new int[1000]; // the last one also takes everything longer
    private int count;
    private long maxUs;

    public TimingStats(String name) {
        this.name = name;
    }

    public void addNanos(long nanos) {
        long us = Math.max(nanos, 0) / 1000;
        buckets[(int) Math.min(us / BUCKET_US, buckets.length - 1)]++;
        count++;
        maxUs = Math.max(maxUs, us);
    }

    // Upper edge of the percentile's bucket
    private long percentileUs(int percent) {
        long target = ((long) count * percent + 99) / 100;
        long seen = 0;
        for (int i = 0; i < buckets.length - 1; i++) {
            seen += buckets[i];
            if (seen >= target) {
                return Math.min((long) (i + 1) * BUCKET_US, maxUs);
            }
        }
        return maxUs;
    }

    public void log() {
        if (count > 0) {
            LimeLog.info(String.format((Locale) null,
                    "Input timing: %s: p50 %d us, p99 %d us, max %d us (%d samples)",
                    name, percentileUs(50), percentileUs(99), maxUs, count));
        }
    }
}
