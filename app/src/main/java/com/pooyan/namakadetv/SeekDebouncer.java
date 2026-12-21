package com.pooyan.namakadetv;

import java.util.Locale;

/**
 * Coalesces rapid remote D-pad / FF / REW presses into a single Media3 seek and progress write.
 * Pure Java, independent of Android.
 */
final class SeekDebouncer {
    static final long DEFAULT_DELAY_MS = 350L;

    private boolean active;
    private long basePosition;
    private long targetPosition;
    private long totalDelta;

    long step(long currentPosition, long deltaMs, long durationMs) {
        if (!active) {
            active = true;
            basePosition = Math.max(0L, currentPosition);
            targetPosition = basePosition;
            totalDelta = 0L;
        }
        long next = PlaybackResumePolicy.seek(targetPosition, deltaMs, durationMs);
        targetPosition = next;
        totalDelta = targetPosition - basePosition;
        return targetPosition;
    }

    boolean isPending() { return active; }
    long target() { return targetPosition; }
    long totalDelta() { return totalDelta; }

    long consume() {
        if (!active) return -1L;
        long result = targetPosition;
        cancel();
        return result;
    }

    void cancel() {
        active = false;
        basePosition = 0L;
        targetPosition = 0L;
        totalDelta = 0L;
    }

    static String formatDelta(long deltaMs) {
        long seconds = Math.abs(deltaMs) / 1000L;
        String sign = deltaMs >= 0 ? "+" : "−";
        if (seconds < 60L) return sign + seconds + " ثانیه";
        long mins = seconds / 60L;
        long rem = seconds % 60L;
        return String.format(Locale.US, "%s%02d:%02d", sign, mins, rem);
    }
}
