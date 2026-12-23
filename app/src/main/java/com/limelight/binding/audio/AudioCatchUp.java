package com.limelight.binding.audio;

import java.util.Locale;

/**
 * Brings the audio delay back down after it has grown.
 *
 * Audio plays as fast as it arrives, so whatever a stall leaves in the queue stays there. The
 * least that was queued over a few seconds was never needed: when that is more than the reserve
 * for the next stall, playback runs 0.4% faster (one frame less in every 240) until it's gone.
 *
 * Used from the audio decoder thread only. moonlight-qt has the same logic in audiocatchup.h.
 */
class AudioCatchUp {
    // After this long without a packet, the host wasn't playing anything (it sends no audio then),
    // or the connection was gone for longer than any reserve could cover. Not a dropout.
    static final int PAUSE_MS = 100;

    private static final int WINDOW_MS = 5000;
    private static final int STARTUP_MS = 2000;
    private static final int FRAMES_PER_REMOVED_FRAME = 240;

    // The reserve grows when dropouts repeat, and shrinks again when there are none. A single one
    // isn't worth a longer delay for the rest of the stream.
    private static final int MIN_RESERVE_MS = 10;
    private static final int MAX_RESERVE_MS = 30;
    private static final int RESERVE_STEP_MS = 10;
    private static final int SAME_DROPOUT_MS = 1000;
    private static final int REPEATED_DROPOUT_MS = 60 * 1000;
    private static final int RESERVE_DECAY_MS = 3 * 60 * 1000;

    // Don't bother with less than this
    private static final int MIN_EXCESS_MS = 5;

    private final boolean enabled;
    private final int framesPerMs;
    private final int samplesPerFrame;
    private final double packetMs;

    private double elapsedMs;
    private double windowMs;
    private double windowLowMs = Double.MAX_VALUE;
    private double sinceDropoutMs = REPEATED_DROPOUT_MS;
    private double sinceReserveChangeMs;
    private int reserveMs = MIN_RESERVE_MS;
    private int framesToRemove;
    private double sinceCatchUpMs = -1;

    // For the summary
    private final int[] queuedHistogram = new int[250]; // 1 ms each, the last one also takes everything longer
    private int packets;
    private int dropouts;
    private int discardedPackets;
    private long removedFrames;
    private double firstLowMs = -1;
    private double lastLowMs;
    private double highestLowMs;

    AudioCatchUp(int sampleRate, int samplesPerFrame, boolean enabled) {
        this.framesPerMs = sampleRate / 1000;
        this.samplesPerFrame = samplesPerFrame;
        this.packetMs = (double) samplesPerFrame / framesPerMs;
        this.enabled = enabled;
    }

    /**
     * Call for each packet, before it's queued.
     *
     * @param queuedMs audio still waiting to be played
     * @param dropout  whether playback ran out of audio since the last packet
     * @return how many frames to leave out of this packet
     */
    int onPacket(double queuedMs, boolean dropout) {
        elapsedMs += packetMs;
        if (elapsedMs <= STARTUP_MS) {
            return 0;
        }

        packets++;
        queuedHistogram[(int) Math.max(0, Math.min(queuedMs, queuedHistogram.length - 1))]++;

        sinceDropoutMs += packetMs;
        sinceReserveChangeMs += packetMs;
        if (dropout && sinceDropoutMs < SAME_DROPOUT_MS) {
            // The queue is still filling up again after the last one
            startWindow();
        }
        else if (dropout) {
            dropouts++;
            if (sinceDropoutMs < REPEATED_DROPOUT_MS) {
                reserveMs = Math.min(reserveMs + RESERVE_STEP_MS, MAX_RESERVE_MS);
            }
            sinceDropoutMs = 0;
            sinceReserveChangeMs = 0;
            framesToRemove = 0;
            startWindow();
        }
        else if (sinceReserveChangeMs >= RESERVE_DECAY_MS) {
            sinceReserveChangeMs = 0;
            reserveMs = Math.max(reserveMs - RESERVE_STEP_MS, MIN_RESERVE_MS);
        }

        if (framesToRemove > 0) {
            int frames = Math.min(Math.max(samplesPerFrame / FRAMES_PER_REMOVED_FRAME, 1), framesToRemove);
            framesToRemove -= frames;
            removedFrames += frames;
            sinceCatchUpMs = 0;
            return frames;
        }

        if (sinceCatchUpMs >= 0) {
            sinceCatchUpMs += packetMs;
        }

        windowLowMs = Math.min(windowLowMs, queuedMs);
        windowMs += packetMs;
        if (windowMs >= WINDOW_MS) {
            if (firstLowMs < 0) {
                firstLowMs = windowLowMs;
            }
            lastLowMs = windowLowMs;
            highestLowMs = Math.max(highestLowMs, windowLowMs);

            double excessMs = windowLowMs - reserveMs;
            if (enabled && excessMs >= MIN_EXCESS_MS) {
                framesToRemove = (int) (excessMs * framesPerMs);
            }
            startWindow();
        }
        return 0;
    }

    private void startWindow() {
        windowMs = 0;
        windowLowMs = Double.MAX_VALUE;
    }

    /** @return how much is still to be removed */
    double getRemainingMs() {
        return (double) framesToRemove / framesPerMs;
    }

    /** @return how long ago the last catch-up was, or negative if there hasn't been one */
    double getSinceCatchUpMs() {
        return sinceCatchUpMs;
    }

    double getLastLowMs() {
        return lastLowMs;
    }

    int getReserveMs() {
        return reserveMs;
    }

    int getDropouts() {
        return dropouts;
    }

    void onPacketDiscarded() {
        discardedPackets++;
    }

    /**
     * Squeezes a packet into fewer frames. It starts exactly on the first frame and ends one step
     * before the next packet's, so there's no seam between packets.
     *
     * @return the number of samples written to output
     */
    static int shorten(short[] input, int length, int channels, int framesToRemove, short[] output) {
        int frames = length / channels;
        int outputFrames = frames - framesToRemove;
        double step = (double) frames / outputFrames;

        for (int i = 0; i < outputFrames; i++) {
            double position = i * step;
            int frame = (int) position;
            float t = (float) (position - frame);

            int before = Math.max(frame - 1, 0) * channels;
            int from = frame * channels;
            int to = Math.min(frame + 1, frames - 1) * channels;
            int after = Math.min(frame + 2, frames - 1) * channels;

            for (int c = 0; c < channels; c++) {
                // Catmull-Rom: straight lines between samples would audibly dull the treble
                float p0 = input[before + c], p1 = input[from + c], p2 = input[to + c], p3 = input[after + c];
                float value = p1 + 0.5f * t * (p2 - p0 + t * (2 * p0 - 5 * p1 + 4 * p2 - p3 + t * (3 * (p1 - p2) + p3 - p0)));
                output[i * channels + c] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(value)));
            }
        }
        return outputFrames * channels;
    }

    private int percentileMs(int percent) {
        long target = ((long) packets * percent + 99) / 100;
        long seen = 0;
        for (int i = 0; i < queuedHistogram.length; i++) {
            seen += queuedHistogram[i];
            if (seen >= target) {
                return i;
            }
        }
        return queuedHistogram.length - 1;
    }

    /** @return the summary for the log, or null if the stream was too short for one */
    String getSummary() {
        if (packets == 0) {
            return null;
        }
        return String.format((Locale) null,
                "Audio queue: p1 %d ms, p50 %d ms, p99 %d ms; low point first %.0f ms, highest %.0f ms, last %.0f ms; " +
                "%d dropouts, %d packets discarded, reserve %d ms, caught up %d ms (%s, %d s)",
                percentileMs(1), percentileMs(50), percentileMs(99),
                Math.max(firstLowMs, 0), highestLowMs, lastLowMs,
                dropouts, discardedPackets, reserveMs, removedFrames / framesPerMs,
                enabled ? "on" : "off", (int) (elapsedMs / 1000));
    }
}
