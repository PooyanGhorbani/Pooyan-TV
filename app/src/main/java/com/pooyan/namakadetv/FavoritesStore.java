package com.pooyan.namakadetv;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Profile-local favorites persistence; preserves exact v0.9.x JSON format in SharedPreferences. */
final class FavoritesStore {
    static final int MAX_ITEMS = 150;
    private static final String KEY = "favorites";

    private FavoritesStore() {}

    static boolean sameSavedPage(String a, String b) {
        if (a == null || b == null) return false;
        return a.equals(b)
                || (!FarsiPlexUrlPolicy.mediaType(a).isEmpty()
                && !FarsiPlexUrlPolicy.mediaType(b).isEmpty()
                && PlaybackResumePolicy.identity("", a).equals(PlaybackResumePolicy.identity("", b)));
    }

    static List<FarsiPlexTitle> load(SharedPreferences prefs, Context context, boolean experimentalEnabled) {
        String manifest = context == null ? "" : StremioAddonRepository.configuredManifest(context);
        return loadWithManifest(prefs, manifest, experimentalEnabled);
    }

    static List<FarsiPlexTitle> loadWithManifest(SharedPreferences prefs, String manifest, boolean experimentalEnabled) {
        List<FarsiPlexTitle> result = new ArrayList<>();
        if (prefs == null) return result;
        try {
            JSONArray json = new JSONArray(prefs.getString(KEY, "[]"));
            for (int i = 0; i < Math.min(json.length(), MAX_ITEMS); i++) {
                JSONObject j = json.optJSONObject(i);
                if (j == null) continue;
                String raw = j.optString("url", "");
                String addonKind = manifest == null || manifest.isEmpty() ? "" : AddonEndpointPolicy.typeFor(manifest, raw);
                TitleKindResolver.Resolved resolved = TitleKindResolver.resolveFavorite(
                        raw, j.optString("kind", ""), addonKind, experimentalEnabled);
                if (!resolved.valid()) continue;
                FarsiPlexTitle item = new FarsiPlexTitle(resolved.url, resolved.kind, j.optString("title"));
                String poster = j.optString("poster", "");
                if (ImageUrlPolicy.allowed(poster)) item.poster = poster;
                item.genre = j.optString("genre", "");
                item.year = j.optString("year", "");
                item.stableId = j.optString("stableId", "");
                item.ageRating = j.optString("ageRating", "");
                result.add(item);
            }
        } catch (Exception e) {
            android.util.Log.w("FavoritesStore", "operation failed (ignored)", e);
        }
        return result;
    }

    static boolean contains(SharedPreferences prefs, FarsiPlexTitle item) {
        if (prefs == null || item == null || item.url == null || item.url.isEmpty()) return false;
        try {
            JSONArray json = new JSONArray(prefs.getString(KEY, "[]"));
            for (int i = 0; i < Math.min(json.length(), MAX_ITEMS); i++) {
                JSONObject j = json.optJSONObject(i);
                if (j != null && sameSavedPage(j.optString("url", ""), item.url)) return true;
            }
        } catch (Exception ignored) { }
        return false;
    }

    /** Returns null on success, or a user-facing Persian message on capacity/error. */
    static String toggle(SharedPreferences prefs, FarsiPlexTitle item) {
        if (prefs == null || item == null || item.url == null || item.url.isEmpty()) return "ذخیرهٔ علاقه‌مندی انجام نشد.";
        try {
            JSONArray original = new JSONArray(prefs.getString(KEY, "[]"));
            JSONArray next = new JSONArray();
            boolean exists = false;
            for (int i = 0; i < original.length(); i++) {
                JSONObject o = original.optJSONObject(i);
                if (o != null && sameSavedPage(o.optString("url"), item.url)) { exists = true; break; }
            }
            if (!exists && original.length() >= MAX_ITEMS) return "ظرفیت علاقه‌مندی‌ها تکمیل شده است.";
            if (!exists) {
                next.put(new JSONObject()
                        .put("url", item.url)
                        .put("title", item.name)
                        .put("poster", item.poster)
                        .put("kind", item.kind)
                        .put("genre", item.genre)
                        .put("year", item.year)
                        .put("stableId", item.stableId)
                        .put("ageRating", item.ageRating));
            }
            for (int i = 0; i < original.length(); i++) {
                JSONObject o = original.optJSONObject(i);
                if (o != null && !sameSavedPage(o.optString("url"), item.url)) next.put(o);
            }
            prefs.edit().putString(KEY, next.toString()).apply();
            return null;
        } catch (Exception e) {
            return "ذخیرهٔ علاقه‌مندی انجام نشد.";
        }
    }
}
