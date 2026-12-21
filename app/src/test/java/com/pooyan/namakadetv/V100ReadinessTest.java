package com.pooyan.namakadetv;

import static org.junit.Assert.*;

import android.content.SharedPreferences;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

/** Unit tests for progressive delivery, instant local search, DiffUtil, SourceRules main branch, and modular stores. */
public final class V100ReadinessTest {

    @Test public void progressiveDeliveryEmitsPartialOnlyWithItemsAndDeduplicatesSignatures() {
        assertFalse(ProgressiveDeliveryPolicy.hasPartialData(0, false));
        assertTrue(ProgressiveDeliveryPolicy.hasPartialData(5, false));
        assertFalse(ProgressiveDeliveryPolicy.hasPartialData(5, true));

        assertFalse(ProgressiveDeliveryPolicy.shouldEmit(0, false, true));
        assertFalse(ProgressiveDeliveryPolicy.shouldEmit(5, false, false));
        assertTrue(ProgressiveDeliveryPolicy.shouldEmit(5, false, true));
        assertTrue(ProgressiveDeliveryPolicy.shouldEmit(0, true, false));

        FarsiPlexTitle a = new FarsiPlexTitle("https://farsiplex.com/movie/a/", "movie", "A");
        FarsiPlexTitle b = new FarsiPlexTitle("https://farsiplex.com/movie/b/", "movie", "B");
        assertEquals(
                ProgressiveDeliveryPolicy.signature(Arrays.asList(a, b)),
                ProgressiveDeliveryPolicy.signature(Arrays.asList(a, b)));
        assertNotEquals(
                ProgressiveDeliveryPolicy.signature(Arrays.asList(a)),
                ProgressiveDeliveryPolicy.signature(Arrays.asList(a, b)));
    }

    @Test public void localCatalogSearchRanksMatchesAndMergesRemoteFirstWithoutDuplicates() {
        FarsiPlexTitle exact = new FarsiPlexTitle("https://farsiplex.com/series/paytakht/", "series", "پایتخت");
        FarsiPlexTitle partial = new FarsiPlexTitle("https://farsiplex.com/movie/paytakht-story/", "movie", "داستان پایتخت");
        FarsiPlexTitle other = new FarsiPlexTitle("https://farsiplex.com/movie/unrelated/", "movie", "دیگر");

        List<FarsiPlexTitle> local = LocalCatalogSearch.search(
                Collections.singletonList(partial),
                Collections.singletonList(other),
                Arrays.asList(exact, partial),
                "پایتخت", 20);
        assertEquals(2, local.size());
        assertEquals(exact.url, local.get(0).url);
        assertEquals(partial.url, local.get(1).url);

        FarsiPlexTitle remoteOnly = new FarsiPlexTitle("https://namakadeh.com/serieses/paytakht", "series", "پایتخت");
        List<FarsiPlexTitle> merged = LocalCatalogSearch.merge(Arrays.asList(remoteOnly, exact), local, 20);
        assertEquals(3, merged.size());
        assertEquals(remoteOnly.url, merged.get(0).url);
        assertEquals(exact.url, merged.get(1).url);
        assertEquals(partial.url, merged.get(2).url);
    }

    @Test public void posterDiffCallbackDetectsIdentityAndContentChanges() {
        FarsiPlexTitle a1 = new FarsiPlexTitle("https://farsiplex.com/movie/a/", "movie", "Film A");
        a1.poster = "https://farsiplex.com/a.jpg";
        a1.year = "2024";
        FarsiPlexTitle a2 = new FarsiPlexTitle("https://farsiplex.com/movie/a/", "movie", "Film A");
        a2.poster = "https://farsiplex.com/a-new.jpg";
        a2.year = "2024";
        FarsiPlexTitle b = new FarsiPlexTitle("https://farsiplex.com/movie/b/", "movie", "Film B");

        PosterRecyclerAdapter.PosterDiffCallback diff = new PosterRecyclerAdapter.PosterDiffCallback(
                Arrays.asList(a1, b), Arrays.asList(a2, b));
        assertTrue(diff.areItemsTheSame(0, 0));
        assertFalse(diff.areContentsTheSame(0, 0));
        assertTrue(diff.areItemsTheSame(1, 1));
        assertTrue(diff.areContentsTheSame(1, 1));
        assertFalse(diff.areItemsTheSame(0, 1));
    }

    @Test public void titleKindResolverHandlesAllSupportedProviders() {
        assertEquals("movie", TitleKindResolver.resolveKind("https://farsiplex.com/movie/demo/", ""));
        assertEquals("series", TitleKindResolver.resolveKind("https://farsiplex.com/tvshow/demo/", ""));
        assertEquals("episode", TitleKindResolver.resolveKind("https://farsiplex.com/episode/demo/", ""));
        assertEquals("movie", TitleKindResolver.resolveKind("https://namakadeh.com/iran-1-movies/drama/demo", ""));
        assertEquals("movie", TitleKindResolver.resolveKind("https://namakadeh.com/best-1-movies/drama/demo", ""));
        assertEquals("series", TitleKindResolver.resolveKind("https://namakadeh.com/serieses/demo", ""));
        assertEquals("episode", TitleKindResolver.resolveKind("https://namakadeh.com/series/demo/episodes/ep1", ""));
        assertEquals("movie", TitleKindResolver.resolveKind("https://archive.org/details/sample_1925", ""));
        assertEquals("series", TitleKindResolver.resolveKind("https://www.movieland.af/series/example", ""));
        assertEquals("movie", TitleKindResolver.resolveKind("https://addon.example.org/meta/movie/tt1234567.json", "movie"));
        assertEquals("", TitleKindResolver.resolveKind("https://evil.example/movie/a", ""));
    }

    @Test public void sourceRulesTargetsPermanentMainBranchWithPinnedFallback() {
        String[] endpoints = SourceRules.endpoints();
        assertEquals(2, endpoints.length);
        assertTrue(endpoints[0].contains("/refs/heads/main/config/source-rules-v2.json"));
        assertTrue(endpoints[1].contains("/config/source-rules-v2.json"));
        for (String endpoint : endpoints) {
            assertTrue(endpoint.startsWith("https://raw.githubusercontent.com/PooyanGhorbani/Pooyan-TV/"));
        }
    }

    @Test public void favoritesAndSearchHistoryStoresPersistDeduplicateAndRespectCaps() {
        SharedPreferences prefs = LibraryStoreTest.memory();
        FarsiPlexTitle movie = new FarsiPlexTitle("https://farsiplex.com/movie/sample/", "movie", "Sample");
        movie.year = "2025";
        assertFalse(FavoritesStore.contains(prefs, movie));
        assertNull(FavoritesStore.toggle(prefs, movie));
        assertTrue(FavoritesStore.contains(prefs, movie));
        List<FarsiPlexTitle> loaded = FavoritesStore.loadWithManifest(prefs, "", false);
        assertEquals(1, loaded.size());
        assertEquals(movie.url, loaded.get(0).url);
        assertNull(FavoritesStore.toggle(prefs, movie));
        assertFalse(FavoritesStore.contains(prefs, movie));

        for (int i = 0; i < 15; i++) SearchHistoryStore.remember(prefs, "query-" + i);
        SearchHistoryStore.remember(prefs, "query-14");
        List<String> queries = SearchHistoryStore.list(prefs);
        assertEquals(SearchHistoryStore.MAX_QUERIES, queries.size());
        assertEquals("query-14", queries.get(0));
        SearchHistoryStore.clear(prefs);
        assertTrue(SearchHistoryStore.list(prefs).isEmpty());
    }
}
