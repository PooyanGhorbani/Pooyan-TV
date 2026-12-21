package com.pooyan.namakadetv;

import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;

/** Bounded per-profile search query history. */
final class SearchHistoryStore {
    static final int MAX_QUERIES = 12;
    private static final String KEY = "recent_queries";

    private SearchHistoryStore() {}

    static void remember(SharedPreferences prefs, String query) {
        if (prefs == null || query == null) return;
        String q = query.trim();
        if (q.isEmpty()) return;
        JSONArray old;
        try { old = new JSONArray(prefs.getString(KEY, "[]")); }
        catch (Exception e) { old = new JSONArray(); }
        JSONArray fresh = new JSONArray();
        fresh.put(q);
        for (int i = 0; i < old.length() && fresh.length() < MAX_QUERIES; i++) {
            String s = old.optString(i, "");
            if (!s.isEmpty() && !s.equals(q)) fresh.put(s);
        }
        prefs.edit().putString(KEY, fresh.toString()).apply();
    }

    static List<String> list(SharedPreferences prefs) {
        List<String> entries = new ArrayList<>();
        if (prefs == null) return entries;
        try {
            JSONArray old = new JSONArray(prefs.getString(KEY, "[]"));
            for (int i = 0; i < Math.min(old.length(), MAX_QUERIES); i++) {
                String s = old.optString(i, "");
                if (!s.isEmpty()) entries.add(s);
            }
        } catch (Exception ignored) { }
        return entries;
    }

    static void clear(SharedPreferences prefs) {
        if (prefs != null) prefs.edit().remove(KEY).apply();
    }
}
