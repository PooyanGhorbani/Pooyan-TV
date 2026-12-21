package com.pooyan.namakadetv;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import androidx.test.core.app.ApplicationProvider;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Map;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/** Tests for Watch Next deep links, CrashRecorder sanitization, NextEpisodePrefetchPolicy, and CatalogFirstSeen cache. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w960dp-h540dp-land-xhdpi")
public final class TvNativeExperienceTest {

    @Test public void watchNextDeepLinkRoundTripRejectsUntrustedOrStreamUrls() {
        Context context = ApplicationProvider.getApplicationContext();
        String page = "https://farsiplex.com/movie/sample-film/?ref=home";
        Uri link = WatchNextPublisher.buildDeepLink(page, "movie", "Sample Film");
        assertNotNull(link);
        assertEquals(WatchNextPublisher.SCHEME, link.getScheme());
        assertEquals(WatchNextPublisher.HOST, link.getHost());
        assertFalse("query params must be stripped from canonical page", link.getQueryParameter("page").contains("ref="));

        FarsiPlexTitle parsed = WatchNextPublisher.parseDeepLink(context, link);
        assertNotNull(parsed);
        assertEquals("movie", parsed.kind);
        assertEquals("Sample Film", parsed.name);
        assertEquals("https://farsiplex.com/movie/sample-film", parsed.url);

        // Must reject arbitrary external URLs or direct CDN stream URLs.
        assertNull(WatchNextPublisher.buildDeepLink("https://pl.farsiplex.buzz/movies/secret.mp4?md5=abc", "movie", "Secret"));
        assertNull(WatchNextPublisher.buildDeepLink("https://evil.example/movie/a/", "movie", "Evil"));
        assertNull(WatchNextPublisher.parseDeepLink(context, Uri.parse("pooyantv://open?page=https://evil.example/a&kind=movie")));
        assertNull(WatchNextPublisher.parseDeepLink(context, Uri.parse("https://farsiplex.com/movie/sample-film/")));
    }

    @Test public void mainActivityOpensValidatedWatchNextDeepLinkViaOnNewIntent() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        Intent offline = new Intent(context, MainActivity.class)
                .putExtra(MainActivity.EXTRA_OFFLINE_UI_TEST, true);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, offline).setup();
        MainActivity activity = controller.get();
        ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS);

        Uri deepLink = WatchNextPublisher.buildDeepLink("https://farsiplex.com/movie/watch-next-test/", "movie", "Watch Next Test");
        Intent viewIntent = new Intent(Intent.ACTION_VIEW, deepLink);
        activity.onNewIntent(viewIntent);
        ShadowLooper.idleMainLooper(50, java.util.concurrent.TimeUnit.MILLISECONDS);

        Field screenField = MainActivity.class.getDeclaredField("screen");
        screenField.setAccessible(true);
        Field selectedField = MainActivity.class.getDeclaredField("selected");
        selectedField.setAccessible(true);
        assertEquals("detail", screenField.get(activity));
        FarsiPlexTitle selected = (FarsiPlexTitle) selectedField.get(activity);
        assertNotNull(selected);
        assertEquals("https://farsiplex.com/movie/watch-next-test", selected.url);

        controller.stop().destroy();
    }

    @Test public void crashRecorderSanitizesExceptionMessageAndPersistsOnlySafeMetadata() {
        Context context = ApplicationProvider.getApplicationContext();
        CrashRecorder.clear(context);
        assertEquals("", CrashRecorder.read(context));

        IllegalStateException boom = new IllegalStateException("SECRET_TOKEN=abc123 https://private.host/secret.mp4");
        String report = CrashRecorder.formatSanitized(boom, "0.9.9", "main", 1_700_000_000_000L);
        assertTrue(report.contains("0.9.9"));
        assertTrue(report.contains("java.lang.IllegalStateException"));
        assertFalse("exception message/token must never appear", report.contains("SECRET_TOKEN"));
        assertFalse("private URLs must never appear", report.contains("private.host"));
    }

    @Test public void nextEpisodePrefetchPolicyTriggersOnlyInFinalTwoMinutes() {
        long dur = 2_700_000L; // 45 min episode
        assertFalse(NextEpisodePrefetchPolicy.shouldPrefetch(1_000_000L, dur, false, true, true, false));
        assertFalse(NextEpisodePrefetchPolicy.shouldPrefetch(dur - 120_001L, dur, false, true, true, false));
        assertTrue(NextEpisodePrefetchPolicy.shouldPrefetch(dur - 120_000L, dur, false, true, true, false));
        assertTrue(NextEpisodePrefetchPolicy.shouldPrefetch(dur - 30_000L, dur, false, true, true, false));
        assertFalse(NextEpisodePrefetchPolicy.shouldPrefetch(dur - 30_000L, dur, false, true, true, true));
        assertFalse(NextEpisodePrefetchPolicy.shouldPrefetch(dur - 30_000L, dur, true, true, true, false));
        assertFalse(NextEpisodePrefetchPolicy.shouldPrefetch(dur - 30_000L, dur, false, false, true, false));
        assertFalse(NextEpisodePrefetchPolicy.shouldPrefetch(dur - 30_000L, dur, false, true, false, false));
        // Short clips under 3 minutes do not trigger background prefetch.
        assertFalse(NextEpisodePrefetchPolicy.shouldPrefetch(90_000L, 120_000L, false, true, true, false));
    }

    @Test public void catalogFirstSeenCachesAndReturnsDefensiveSnapshots() {
        Context context = ApplicationProvider.getApplicationContext();
        FarsiPlexTitle item = new FarsiPlexTitle("https://farsiplex.com/movie/first-seen-cache/", "movie", "First Seen");
        CatalogFirstSeen.record(context, Collections.singletonList(item));

        Map<String, Long> snap1 = CatalogFirstSeen.snapshot(context);
        assertTrue(snap1.containsKey(item.url));
        long recordedAt = snap1.get(item.url);
        snap1.clear();

        Map<String, Long> snap2 = CatalogFirstSeen.snapshot(context);
        assertEquals(Long.valueOf(recordedAt), snap2.get(item.url));
    }
}
