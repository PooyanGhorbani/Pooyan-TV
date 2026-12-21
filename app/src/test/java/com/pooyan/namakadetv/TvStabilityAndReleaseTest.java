package com.pooyan.namakadetv;

import static org.junit.Assert.*;

import android.app.AlertDialog;
import android.content.ComponentCallbacks2;
import android.content.Intent;
import android.content.SharedPreferences;
import androidx.test.core.app.ApplicationProvider;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/** Tests for LibraryStore cache, DetailCache, InfiniteScrollPolicy, DialogTracker, onTrimMemory, and modular dialogs. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w960dp-h540dp-land-xhdpi")
public final class TvStabilityAndReleaseTest {

    @Test public void libraryStoreCacheReturnsDefensiveCopiesAndStaysConsistentAcrossInstances() {
        SharedPreferences prefs = LibraryStoreTest.memory();
        LibraryStore first = new LibraryStore(prefs);
        LibraryStore second = new LibraryStore(prefs);
        String page = "https://farsiplex.com/movie/cache-demo/";
        first.savePlayback("Cache Demo", "https://cdn.example.org/demo.mp4", page, 45_000L, 600_000L);

        List<LibraryStore.Entry> read1 = first.resumeList();
        assertEquals(1, read1.size());
        // Mutating caller's returned list/entry must never corrupt the internal cache.
        read1.get(0).title = "Mutated";
        read1.clear();

        List<LibraryStore.Entry> read2 = second.resumeList();
        assertEquals(1, read2.size());
        assertEquals("Cache Demo", read2.get(0).title);

        second.clearHistory();
        assertTrue(first.resumeList().isEmpty());
        assertTrue(first.watched().isEmpty());
    }

    @Test public void detailCacheCachesSeriesMetadataOnlyAndStripsPlayableStreams() {
        DetailCache cache = new DetailCache(180_000L, 4);
        FarsiPlexTitle series = new FarsiPlexTitle("https://farsiplex.com/tvshow/demo/", "series", "Demo Show");
        series.year = "2026";
        series.publicStream = "https://pl.farsiplex.buzz/movies/secret.mp4?md5=tmp";
        series.candidates.add(new PlaybackCandidate(series.publicStream, series.url, 720, true));
        FarsiPlexTitle ep1 = new FarsiPlexTitle("https://farsiplex.com/episode/demo-01/", "episode", "Ep 1");
        ep1.season = 1; ep1.episode = 1;
        series.episodes.add(ep1);

        // Movies are never cached (their playback URLs are short-lived).
        FarsiPlexTitle movie = new FarsiPlexTitle("https://farsiplex.com/movie/film/", "movie", "Film");
        cache.put(movie.url, movie, 1_000L);
        assertNull(cache.get(movie.url, 2_000L));

        cache.put(series.url, series, 1_000L);
        FarsiPlexTitle hit = cache.get(series.url, 10_000L);
        assertNotNull(hit);
        assertEquals("Demo Show", hit.name);
        assertEquals(1, hit.episodes.size());
        assertEquals("", hit.publicStream);
        assertTrue(hit.candidates.isEmpty());
        assertTrue(hit.trialStreams.isEmpty());

        // Mutating returned snapshot must not affect cached copy.
        hit.episodes.clear();
        assertEquals(1, cache.get(series.url, 11_000L).episodes.size());

        // TTL expiry evicts stale series.
        assertNull(cache.get(series.url, 200_000L));
    }

    @Test public void infiniteScrollPolicyTriggersOnlyNearBottomWhenMorePagesExist() {
        assertFalse(InfiniteScrollPolicy.shouldLoadMore(0, 20, 4, false, true));
        assertFalse(InfiniteScrollPolicy.shouldLoadMore(15, 20, 4, false, true));
        assertTrue(InfiniteScrollPolicy.shouldLoadMore(16, 20, 4, false, true));
        assertTrue(InfiniteScrollPolicy.shouldLoadMore(19, 20, 4, false, true));
        assertFalse(InfiniteScrollPolicy.shouldLoadMore(19, 20, 4, true, true));
        assertFalse(InfiniteScrollPolicy.shouldLoadMore(19, 20, 4, false, false));
        assertFalse(InfiniteScrollPolicy.shouldLoadMore(-1, 20, 4, false, true));
    }

    @Test public void mainActivityDismissesTrackedDialogsAndHandlesTrimMemoryCleanly() {
        Intent offline = new Intent(ApplicationProvider.getApplicationContext(), MainActivity.class)
                .putExtra(MainActivity.EXTRA_OFFLINE_UI_TEST, true);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, offline).setup();
        MainActivity activity = controller.get();
        ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS);

        DialogTracker tracker = new DialogTracker(activity);
        AlertDialog shown = tracker.show(new AlertDialog.Builder(activity).setTitle("Test Dialog"));
        assertNotNull(shown);
        assertTrue(shown.isShowing());
        tracker.dismissAll();
        assertFalse(shown.isShowing());

        // Exercise onTrimMemory & onLowMemory without crashing.
        activity.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN);
        activity.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL);
        activity.onLowMemory();
        assertFalse(activity.isFinishing());

        controller.stop().destroy();
    }
}
