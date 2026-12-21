package com.pooyan.namakadetv;

import java.util.List;

/** Pure delivery rules for progressive multi-source catalog and search aggregation. */
final class ProgressiveDeliveryPolicy {
    static final long COALESCE_MS = 350L;

    private ProgressiveDeliveryPolicy() {}

    /** True when partial results should be queued/flushed before slow secondary sources finish. */
    static boolean hasPartialData(int totalItems, boolean allDone) {
        return !allDone && totalItems > 0;
    }

    /** True when the callback should be invoked now (either all done, or partial flush with items). */
    static boolean shouldEmit(int totalItems, boolean allDone, boolean flushDue) {
        if (allDone) return true;
        return flushDue && totalItems > 0;
    }

    /** Stable structural fingerprint to skip redundant UI callbacks when slow sources add nothing. */
    static String signature(List<FarsiPlexTitle> items) {
        if (items == null || items.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(items.size() * 40);
        for (FarsiPlexTitle item : items) {
            if (item == null) continue;
            sb.append(item.url).append('|').append(item.name).append('|').append(item.poster).append(';');
        }
        return sb.toString();
    }
}
