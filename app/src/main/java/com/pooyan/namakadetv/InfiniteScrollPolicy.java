package com.pooyan.namakadetv;

/** Pure threshold logic for auto-loading the next browse page on RecyclerView grids. */
final class InfiniteScrollPolicy {
    private InfiniteScrollPolicy() {}

    static boolean shouldLoadMore(int lastVisiblePosition, int totalItems, int spanCount,
                                  boolean fetching, boolean hasMore) {
        if (fetching || !hasMore || totalItems <= 0 || spanCount <= 0 || lastVisiblePosition < 0) return false;
        int threshold = Math.max(0, totalItems - spanCount);
        return lastVisiblePosition >= threshold;
    }
}
