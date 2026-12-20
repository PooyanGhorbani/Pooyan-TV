package com.pooyan.namakadetv;

/** Bounded, deterministic D-pad focus traversal; no Android dependencies. */
public final class NavigationFocusPolicy {
    private NavigationFocusPolicy() {}

    /** Returns a valid index for focusable items, or -1 for an empty menu. */
    public static int next(int current, int count, boolean down) {
        if (count <= 0) return -1;
        if (current < 0 || current >= count) return down ? 0 : count - 1;
        if (down) return current + 1 < count ? current + 1 : current;
        return current > 0 ? current - 1 : current;
    }

    /**
     * Picks the item a key press starts from. The view that currently has focus wins; if focus
     * was momentarily lost (re-layout, animation) the last known item is used, then the item of
     * the active screen, then the first item. Always returns -1 only for an empty menu.
     */
    public static int resolveCurrent(int focusedIndex, int trackedIndex, int activeIndex, int count) {
        if (count <= 0) return -1;
        if (focusedIndex >= 0 && focusedIndex < count) return focusedIndex;
        if (trackedIndex >= 0 && trackedIndex < count) return trackedIndex;
        if (activeIndex >= 0 && activeIndex < count) return activeIndex;
        return 0;
    }
}
