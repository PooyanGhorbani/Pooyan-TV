package com.pooyan.namakadetv;

/** Escalating lock-out schedule for wrong PIN attempts. Pure logic, persisted by {@link ParentalPin}. */
public final class PinThrottle {
    private PinThrottle() {}

    /** Free attempts before the first delay. */
    public static final int FREE_ATTEMPTS = 4;
    /** Longest possible lock. */
    public static final long MAX_LOCK_MS = 60L * 60_000L;

    /** Delay to apply after the given number of consecutive failures (0 = no lock). */
    public static long lockAfterFailures(int failures) {
        if (failures <= FREE_ATTEMPTS) return 0L;
        switch (failures - FREE_ATTEMPTS) {
            case 1: return 30_000L;
            case 2: return 60_000L;
            case 3: return 5L * 60_000L;
            case 4: return 15L * 60_000L;
            default: return MAX_LOCK_MS;
        }
    }

    /** Milliseconds still to wait, tolerant of a wall clock that was moved backwards. */
    public static long remaining(long lockedUntil, long now) {
        if (lockedUntil <= now) return 0L;
        long left = lockedUntil - now;
        return Math.min(left, MAX_LOCK_MS);
    }

    public static String describe(long ms) {
        long seconds = (ms + 999) / 1000;
        if (seconds < 60) return seconds + " ثانیه";
        return ((seconds + 59) / 60) + " دقیقه";
    }
}
