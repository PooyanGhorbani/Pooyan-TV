package com.pooyan.namakadetv;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Short-term, bounded LRU cache for series metadata and episode lists.
 * Strictly excludes short-lived playable media URLs (publicStream, candidates, trialStreams).
 */
final class DetailCache {
    static final long DEFAULT_TTL_MS = 3L * 60L * 1000L;
    static final int DEFAULT_MAX_ENTRIES = 48;

    private static final class Entry {
        final long storedAt;
        final FarsiPlexTitle snapshot;
        Entry(long storedAt, FarsiPlexTitle snapshot) {
            this.storedAt = storedAt;
            this.snapshot = snapshot;
        }
    }

    private final long ttlMs;
    private final int maxEntries;
    private final Map<String, Entry> entries = new LinkedHashMap<>();

    DetailCache() {
        this(DEFAULT_TTL_MS, DEFAULT_MAX_ENTRIES);
    }

    DetailCache(long ttlMs, int maxEntries) {
        this.ttlMs = Math.max(1000L, ttlMs);
        this.maxEntries = Math.max(4, maxEntries);
    }

    synchronized FarsiPlexTitle get(String url, long now) {
        if (url == null || url.isEmpty()) return null;
        Entry entry = entries.get(url);
        if (entry == null) return null;
        if (!ResultPolicy.fresh(now, entry.storedAt, ttlMs)) {
            entries.remove(url);
            return null;
        }
        // Promote to MRU
        entries.remove(url);
        entries.put(url, entry);
        return cloneMetadataOnly(entry.snapshot);
    }

    synchronized void put(String url, FarsiPlexTitle title, long now) {
        if (url == null || url.isEmpty() || title == null) return;
        // Only cache series detail pages with a populated episode list; never cache playable streams.
        if (!"series".equals(title.kind) || title.episodes.isEmpty()) return;
        FarsiPlexTitle sanitized = cloneMetadataOnly(title);
        if (entries.containsKey(url)) entries.remove(url);
        else if (entries.size() >= maxEntries) entries.remove(entries.keySet().iterator().next());
        entries.put(url, new Entry(now, sanitized));
    }

    synchronized void clear() {
        entries.clear();
    }

    synchronized int size() {
        return entries.size();
    }

    static FarsiPlexTitle cloneMetadataOnly(FarsiPlexTitle src) {
        FarsiPlexTitle copy = new FarsiPlexTitle(src.url, src.kind, src.name);
        copy.poster = src.poster;
        copy.description = src.description;
        copy.year = src.year;
        copy.genre = src.genre;
        copy.rating = src.rating;
        copy.cast = src.cast;
        copy.runtime = src.runtime;
        copy.director = src.director;
        copy.country = src.country;
        copy.ageRating = src.ageRating;
        copy.trailerUrl = src.trailerUrl;
        copy.season = src.season;
        copy.episode = src.episode;
        copy.stableId = src.stableId;
        copy.aliases.addAll(src.aliases);
        copy.availableSeasons.addAll(src.availableSeasons);
        for (FarsiPlexTitle ep : src.episodes) {
            if (ep == null) continue;
            FarsiPlexTitle epCopy = new FarsiPlexTitle(ep.url, ep.kind, ep.name);
            epCopy.poster = ep.poster;
            epCopy.year = ep.year;
            epCopy.season = ep.season;
            epCopy.episode = ep.episode;
            epCopy.stableId = ep.stableId;
            for (FarsiPlexTitle alt : ep.alternatePages) {
                if (alt == null) continue;
                FarsiPlexTitle altCopy = new FarsiPlexTitle(alt.url, alt.kind, alt.name);
                altCopy.season = alt.season;
                altCopy.episode = alt.episode;
                epCopy.alternatePages.add(altCopy);
            }
            copy.episodes.add(epCopy);
        }
        return copy;
    }
}
