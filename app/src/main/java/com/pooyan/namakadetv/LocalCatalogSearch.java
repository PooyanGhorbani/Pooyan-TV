package com.pooyan.namakadetv;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Instant local catalog search and deduplicated remote+local merging. */
final class LocalCatalogSearch {
    private LocalCatalogSearch() {}

    static List<FarsiPlexTitle> search(List<FarsiPlexTitle> inMemory,
                                       List<FarsiPlexTitle> cachedMovies,
                                       List<FarsiPlexTitle> cachedSeries,
                                       String query, int limit) {
        List<FarsiPlexTitle> out = new ArrayList<>();
        if (query == null || query.trim().isEmpty() || limit <= 0) return out;
        Set<String> seen = new HashSet<>();
        collect(inMemory, query, limit, seen, out);
        collect(cachedMovies, query, limit, seen, out);
        collect(cachedSeries, query, limit, seen, out);
        out.sort((a, b) -> Integer.compare(SearchPolicy.score(b, query), SearchPolicy.score(a, query)));
        return out;
    }

    private static void collect(List<FarsiPlexTitle> source, String query, int limit,
                                Set<String> seen, List<FarsiPlexTitle> out) {
        if (source == null) return;
        for (FarsiPlexTitle item : source) {
            if (out.size() >= limit) return;
            if (item == null || item.url == null || item.url.isEmpty()) continue;
            if (SearchPolicy.matches(item, query) && seen.add(item.url)) out.add(item);
        }
    }

    /** Keeps remote results first and appends non-duplicate local matches up to limit. */
    static List<FarsiPlexTitle> merge(List<FarsiPlexTitle> remote, List<FarsiPlexTitle> local, int limit) {
        List<FarsiPlexTitle> merged = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (remote != null) {
            for (FarsiPlexTitle item : remote) {
                if (merged.size() >= limit) break;
                if (item != null && item.url != null && !item.url.isEmpty() && seen.add(item.url)) merged.add(item);
            }
        }
        if (local != null) {
            for (FarsiPlexTitle item : local) {
                if (merged.size() >= limit) break;
                if (item != null && item.url != null && !item.url.isEmpty() && seen.add(item.url)) merged.add(item);
            }
        }
        return merged;
    }
}
