package com.pooyan.namakadetv;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/** One bounded recovery budget per interruption. All calls are on the player thread. */
final class PlaybackRecovery {
    enum Action { RETRY, REFRESH, FALLBACK, STOP }
    static final long STABLE_MS = 30_000L;
    static final long OFFLINE_MS = 120_000L;
    private static final long[] DELAYS = {1500, 4000, 10000};
    private int retries;
    private boolean refreshed;
    private long waitUntil;
    private long position = -1;
    private boolean pending;

    boolean pending() { return pending; }
    long delay() { return DELAYS[Math.max(0, Math.min(DELAYS.length - 1, retries - 1))]; }
    boolean waitingForNetwork(long now) { return pending && now < waitUntil; }

    /** Keep the VOD checkpoint if a failed prepare temporarily reports zero. */
    long checkpoint(long current) {
        return position >= 0 ? position : Math.max(0, current);
    }

    void seek(long value) {
        if (position >= 0) position = Math.max(0, value);
    }

    void reset() {
        position = -1;
        pending = refreshed = false;
        retries = 0;
        waitUntil = 0;
    }

    boolean ready() {
        boolean recovered = pending;
        pending = false;
        position = -1;
        return recovered;
    }

    Action failed(SourceHealth.Failure reason, int http, boolean allowRefresh, boolean played,
                  boolean tls, long current, long now) {
        if (!pending) {
            position = Math.max(0, current);
            waitUntil = now + OFFLINE_MS;
            pending = true;
        }
        // Never retry a login, payment requirement or certificate failure. A previously
        // working public link can expire with a 403. Re-read its page once, never replay it.
        if (tls || http == 401 || http == 402 || http == 429) return Action.STOP;
        if (allowRefresh && !refreshed && (http == 410 || http == 404 || (http == 403 && played))) {
            refreshed = true;
            return Action.REFRESH;
        }
        if (http == 403 || reason == SourceHealth.Failure.ACCESS) return Action.STOP;
        boolean transientError = reason == SourceHealth.Failure.NETWORK || reason == SourceHealth.Failure.TIMEOUT
                || http == 408 || http == 500 || http == 502 || http == 503 || http == 504;
        if (transientError && retries < DELAYS.length && now < waitUntil) {
            retries++;
            return Action.RETRY;
        }
        return Action.FALLBACK;
    }

    static boolean provider(PlaybackCandidate c) {
        if (c == null || !MediaProbe.providerMp4(c.url) || !StreamDetector.isHttpsUrl(c.page)) return false;
        String kind = FarsiPlexUrlPolicy.mediaType(c.page);
        return "movie".equals(kind) || "episode".equals(kind);
    }

    static boolean samePage(String a, String b) {
        return StreamDetector.isHttpsUrl(a) && StreamDetector.isHttpsUrl(b)
                && PlaybackResumePolicy.identity("", a).equals(PlaybackResumePolicy.identity("", b));
    }

    static boolean sameAsset(PlaybackCandidate a, PlaybackCandidate b) {
        return provider(a) && provider(b) && samePage(a.page, b.page) && a.height == b.height
                && java.util.Objects.equals(URI.create(a.url).getRawPath(), URI.create(b.url).getRawPath());
    }

    /** Replace only variants previously offered for this title. Keep all other providers isolated. */
    static List<PlaybackCandidate> replace(List<PlaybackCandidate> original, PlaybackCandidate expired,
                                           FarsiPlexPlayback.Result result, boolean selectedTrial) {
        List<PlaybackCandidate> updated = new ArrayList<>();
        for (PlaybackCandidate old : original) {
            if (!provider(old) || !samePage(expired.page, old.page)) {
                updated.add(old);
                continue;
            }
            List<PlaybackCandidate> pool = result.candidates;
            if (pool.isEmpty() && selectedTrial && !old.verified) pool = result.trials;
            for (PlaybackCandidate fresh : pool) {
                if (!sameAsset(old, fresh) || expired.url.equals(fresh.url)) continue;
                if (!fresh.verified && (!selectedTrial || old.verified)) continue;
                updated.add(fresh);
                break;
            }
        }
        return updated;
    }

    static PlaybackCandidate replacement(List<PlaybackCandidate> options, PlaybackCandidate expired) {
        for (PlaybackCandidate c : options)
            if (sameAsset(expired, c) && !expired.url.equals(c.url)) return c;
        return null;
    }
}
