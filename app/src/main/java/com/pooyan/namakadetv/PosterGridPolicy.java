package com.pooyan.namakadetv;

/** Pure TV-remote index traversal for RecyclerView grids and horizontal rails. */
public final class PosterGridPolicy {
    private PosterGridPolicy() {}

    public static int nextHorizontal(int position, int count, int spanCount, boolean right) {
        if (position < 0 || position >= count || spanCount <= 0) return -1;
        int col = position % spanCount;
        if (right) {
            if (col == spanCount - 1 || position == count - 1) return -1;
            return position + 1;
        }
        return col == 0 ? -1 : position - 1;
    }

    public static boolean opensMenuAtRightEdge(int position, int count, int spanCount, boolean right) {
        if (!right || position < 0 || position >= count || spanCount <= 0) return false;
        int col = position % spanCount;
        return col == spanCount - 1 || position == count - 1;
    }

    public static int nextVertical(int position, int count, int spanCount, boolean down) {
        if (position < 0 || position >= count || spanCount <= 0) return -1;
        if (down) {
            int row = position / spanCount;
            int lastRow = (count - 1) / spanCount;
            if (row >= lastRow) return -1;
            return Math.min(count - 1, position + spanCount);
        }
        return position < spanCount ? -1 : position - spanCount;
    }

    /** Bounded height in dp so a grid RecyclerView recycles ViewHolders cleanly inside TV screens. */
    public static int gridViewportHeightDp(int screenHeightDp, int itemCount, int spanCount, int rowHeightDp) {
        if (itemCount <= 0 || spanCount <= 0 || rowHeightDp <= 0) return rowHeightDp;
        int rows = (itemCount + spanCount - 1) / spanCount;
        int natural = rows * rowHeightDp + 16;
        int maxViewport = Math.max(rowHeightDp + 32, screenHeightDp - 140);
        return Math.min(natural, maxViewport);
    }
}
