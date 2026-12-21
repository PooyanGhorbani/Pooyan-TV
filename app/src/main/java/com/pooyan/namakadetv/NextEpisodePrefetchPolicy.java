package com.pooyan.namakadetv;

/** Pure timing rules for background prefetch of the next episode during final 2 minutes. */
final class NextEpisodePrefetchPolicy {
    static final long PREFETCH_WINDOW_MS = 120_000L;
    static final long MIN_EPISODE_DURATION_MS = 180_000L;

    private NextEpisodePrefetchPolicy() {}

    static boolean shouldPrefetch(long positionMs, long durationMs, boolean live,
                                  boolean autoplayEnabled, boolean hasNextEpisode, boolean alreadyStarted) {
        if (alreadyStarted || !hasNextEpisode || !autoplayEnabled || live) return false;
        if (durationMs < MIN_EPISODE_DURATION_MS || positionMs <= 0 || positionMs >= durationMs) return false;
        return (durationMs - positionMs) <= PREFETCH_WINDOW_MS;
    }
}
