package com.pooyan.namakadetv;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.media.tv.TvContract;
import android.media.tv.TvContract.WatchNextPrograms;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Publishes unfinished titles to the Android TV Home "Watch Next" / "Play Next" row.
 * Stores ONLY validated public page URIs and metadata; never stores playable stream URLs or tokens.
 */
final class WatchNextPublisher {
    static final String SCHEME = "pooyantv";
    static final String HOST = "open";
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "pooyan-watch-next");
        t.setDaemon(true);
        return t;
    });

    private WatchNextPublisher() {}

    static Uri buildDeepLink(String pageUrl, String kind, String title) {
        if (pageUrl == null || !DataTransfer.page(pageUrl)) return null;
        String safeKind = kind == null ? "" : kind.trim();
        if (!("movie".equals(safeKind) || "series".equals(safeKind) || "episode".equals(safeKind))) {
            safeKind = TitleKindResolver.resolveKind(pageUrl, "");
        }
        if (safeKind.isEmpty()) return null;
        String safeTitle = title == null ? "" : title.trim();
        if (safeTitle.length() > 140) safeTitle = safeTitle.substring(0, 140);
        String canonicalPage = PlaybackResumePolicy.identity("", pageUrl);
        return new Uri.Builder()
                .scheme(SCHEME)
                .authority(HOST)
                .appendQueryParameter("page", canonicalPage)
                .appendQueryParameter("kind", safeKind)
                .appendQueryParameter("title", safeTitle)
                .build();
    }

    static FarsiPlexTitle parseDeepLink(Context context, Uri uri) {
        if (uri == null || !SCHEME.equalsIgnoreCase(uri.getScheme()) || !HOST.equalsIgnoreCase(uri.getHost())) {
            return null;
        }
        String page = uri.getQueryParameter("page");
        if (page == null || !DataTransfer.page(page)) return null;
        String resolvedKind = TitleKindResolver.resolveKind(context, page);
        if (resolvedKind.isEmpty()) return null;
        String title = uri.getQueryParameter("title");
        if (title == null || title.trim().isEmpty()) title = "عنوان ذخیره‌شده";
        if (title.length() > 140) title = title.substring(0, 140);
        return new FarsiPlexTitle(page, resolvedKind, title.trim());
    }

    static String providerId(String pageUrl) {
        return "pooyan:" + UltimateIdentity.sha256(PlaybackResumePolicy.identity("", pageUrl)).substring(0, 24);
    }

    static void publishAsync(Context context, String title, String pageUrl, String kind,
                             String posterUrl, long positionMs, long durationMs) {
        if (context == null || Build.VERSION.SDK_INT < 26) return;
        if (positionMs <= 0 || !DataTransfer.page(pageUrl)) return;
        final Context app = context.getApplicationContext();
        if (new UltimateKidMode(app).enabled()) return;
        final Uri deepLink = buildDeepLink(pageUrl, kind, title);
        if (deepLink == null) return;
        final String id = providerId(pageUrl);
        final String safePoster = DataTransfer.safePoster(posterUrl);
        final String safeTitle = title == null || title.trim().isEmpty() ? "Pooyan TV" : title.trim();
        final boolean episode = "episode".equals(kind);
        EXEC.execute(() -> {
            if (Build.VERSION.SDK_INT < 26) return;
            try {
                ContentResolver resolver = app.getContentResolver();
                ContentValues values = new ContentValues();
                values.put(WatchNextPrograms.COLUMN_TYPE, episode ? WatchNextPrograms.TYPE_TV_EPISODE : WatchNextPrograms.TYPE_MOVIE);
                values.put(WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE, WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE);
                values.put(WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS, System.currentTimeMillis());
                values.put(WatchNextPrograms.COLUMN_TITLE, safeTitle);
                values.put(WatchNextPrograms.COLUMN_INTENT_URI, deepLink.toString());
                values.put(WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID, id);
                values.put(WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS, (int) Math.min(Integer.MAX_VALUE, positionMs));
                if (durationMs > 0) values.put(WatchNextPrograms.COLUMN_DURATION_MILLIS, (int) Math.min(Integer.MAX_VALUE, durationMs));
                if (!safePoster.isEmpty()) values.put(WatchNextPrograms.COLUMN_POSTER_ART_URI, safePoster);
                long existingId = findExistingId(resolver, id);
                if (existingId > 0) {
                    resolver.update(TvContract.buildWatchNextProgramUri(existingId), values, null, null);
                } else {
                    resolver.insert(WatchNextPrograms.CONTENT_URI, values);
                }
            } catch (Throwable ignored) {
                // Non-TV devices or launchers without TvProvider support simply ignore Watch Next.
            }
        });
    }

    static void removeAsync(Context context, String pageUrl) {
        if (context == null || Build.VERSION.SDK_INT < 26 || pageUrl == null || pageUrl.isEmpty()) return;
        final Context app = context.getApplicationContext();
        final String id = providerId(pageUrl);
        EXEC.execute(() -> {
            if (Build.VERSION.SDK_INT < 26) return;
            try {
                ContentResolver resolver = app.getContentResolver();
                long existingId = findExistingId(resolver, id);
                if (existingId > 0) {
                    resolver.delete(TvContract.buildWatchNextProgramUri(existingId), null, null);
                }
            } catch (Throwable ignored) { }
        });
    }

    static void clearAllAsync(Context context) {
        if (context == null || Build.VERSION.SDK_INT < 26) return;
        final Context app = context.getApplicationContext();
        EXEC.execute(() -> {
            if (Build.VERSION.SDK_INT < 26) return;
            try {
                app.getContentResolver().delete(WatchNextPrograms.CONTENT_URI, null, null);
            } catch (Throwable ignored) { }
        });
    }

    @androidx.annotation.RequiresApi(26)
    private static long findExistingId(ContentResolver resolver, String providerId) {
        String[] projection = {
                WatchNextPrograms._ID,
                WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID
        };
        try (Cursor cursor = resolver.query(WatchNextPrograms.CONTENT_URI,
                projection, null, null, null)) {
            if (cursor == null) return -1L;
            while (cursor.moveToNext()) {
                String existing = cursor.getString(1);
                if (providerId.equals(existing)) return cursor.getLong(0);
            }
        } catch (Throwable ignored) { }
        return -1L;
    }
}
