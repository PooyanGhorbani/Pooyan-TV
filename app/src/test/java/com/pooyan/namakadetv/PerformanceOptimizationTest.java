package com.pooyan.namakadetv;

import static org.junit.Assert.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Test;

/** Unit tests for poster disk cache, seek debouncing, and RecyclerView grid focus policy. */
public final class PerformanceOptimizationTest {

    @Test public void posterDiskCacheStoresEvictsExpiresAndClearsSafely() throws Exception {
        File dir = Files.createTempDirectory("pooyan-poster-cache").toFile();
        try {
            PosterDiskCache cache = new PosterDiskCache(dir, 262_144L, 4, 60_000L);
            byte[] a = new byte[1024];
            byte[] b = "poster-bytes-b".getBytes(StandardCharsets.UTF_8);
            cache.put("https://farsiplex.com/wp-content/uploads/a.jpg?token=secret", a, 10_000L);
            cache.put("https://farsiplex.com/wp-content/uploads/b.jpg", b, 11_000L);

            // Opaque hashed filenames must never leak raw query strings or URLs.
            File[] stored = dir.listFiles();
            assertNotNull(stored);
            assertEquals(2, stored.length);
            for (File f : stored) {
                assertFalse(f.getName().contains("secret"));
                assertTrue(f.getName().endsWith(".img"));
            }

            assertArrayEquals(a, cache.get("https://farsiplex.com/wp-content/uploads/a.jpg?token=secret", 12_000L));
            assertArrayEquals(b, cache.get("https://farsiplex.com/wp-content/uploads/b.jpg", 12_000L));

            // Entry count cap (4) evicts oldest untouched entry.
            for (int i = 0; i < 6; i++) {
                cache.put("https://farsiplex.com/wp-content/uploads/p" + i + ".jpg", b, 20_000L + i * 100L);
            }
            File[] afterTrim = dir.listFiles();
            assertNotNull(afterTrim);
            assertTrue("file count must stay within cap", afterTrim.length <= 4);

            // Expired entry returns null and is removed.
            assertNull(cache.get("https://farsiplex.com/wp-content/uploads/p5.jpg", 200_000L));

            // Oversized payload is rejected.
            cache.put("https://farsiplex.com/wp-content/uploads/huge.jpg", new byte[PosterDiskCache.MAX_ENTRY_BYTES + 1], 21_000L);
            assertNull(cache.get("https://farsiplex.com/wp-content/uploads/huge.jpg", 21_001L));

            cache.clear();
            File[] empty = dir.listFiles();
            assertTrue(empty == null || empty.length == 0);
        } finally {
            File[] leftover = dir.listFiles();
            if (leftover != null) for (File f : leftover) f.delete();
            dir.delete();
        }
    }

    @Test public void seekDebouncerCoalescesRapidStepsClampsAndConsumesOnce() {
        SeekDebouncer debouncer = new SeekDebouncer();
        assertFalse(debouncer.isPending());
        assertEquals(-1L, debouncer.consume());

        assertEquals(70_000L, debouncer.step(60_000L, 10_000L, 120_000L));
        assertEquals(100_000L, debouncer.step(60_000L, 30_000L, 120_000L));
        assertEquals(120_000L, debouncer.step(60_000L, 50_000L, 120_000L));
        assertTrue(debouncer.isPending());
        assertEquals(60_000L, debouncer.totalDelta());
        assertEquals("+01:00", SeekDebouncer.formatDelta(debouncer.totalDelta()));
        assertEquals(120_000L, debouncer.consume());
        assertFalse(debouncer.isPending());
        assertEquals(-1L, debouncer.consume());

        assertEquals(0L, debouncer.step(5_000L, -10_000L, 120_000L));
        assertEquals("−5 ثانیه", SeekDebouncer.formatDelta(debouncer.totalDelta()));
        debouncer.cancel();
        assertFalse(debouncer.isPending());
    }

    @Test public void posterGridPolicyHandlesPartialRowsEdgesAndBoundedViewport() {
        // 10 items in 4 columns: rows [0,1,2,3], [4,5,6,7], [8,9]
        assertEquals(1, PosterGridPolicy.nextHorizontal(0, 10, 4, true));
        assertEquals(-1, PosterGridPolicy.nextHorizontal(0, 10, 4, false));
        assertEquals(-1, PosterGridPolicy.nextHorizontal(3, 10, 4, true));
        assertTrue(PosterGridPolicy.opensMenuAtRightEdge(3, 10, 4, true));
        assertFalse(PosterGridPolicy.opensMenuAtRightEdge(2, 10, 4, true));

        // Partial last row right edge opens sidebar menu cleanly.
        assertEquals(-1, PosterGridPolicy.nextHorizontal(9, 10, 4, true));
        assertTrue(PosterGridPolicy.opensMenuAtRightEdge(9, 10, 4, true));
        assertEquals(8, PosterGridPolicy.nextHorizontal(9, 10, 4, false));

        // Vertical traversal clamps to last item on partial bottom row and exits at boundaries.
        assertEquals(7, PosterGridPolicy.nextVertical(3, 10, 4, true));
        assertEquals(9, PosterGridPolicy.nextVertical(7, 10, 4, true));
        assertEquals(-1, PosterGridPolicy.nextVertical(8, 10, 4, true));
        assertEquals(-1, PosterGridPolicy.nextVertical(9, 10, 4, true));
        assertEquals(-1, PosterGridPolicy.nextVertical(2, 10, 4, false));
        assertEquals(2, PosterGridPolicy.nextVertical(6, 10, 4, false));

        // Viewport height is bounded for large catalogs so RecyclerView recycles ViewHolders.
        int oneRow = PosterGridPolicy.gridViewportHeightDp(540, 3, 4, 318);
        int hugeGrid = PosterGridPolicy.gridViewportHeightDp(540, 400, 4, 318);
        assertEquals(334, oneRow);
        assertTrue("large grid must stay bounded for recycling", hugeGrid <= 400 && hugeGrid >= 350);
    }
}
