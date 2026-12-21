package com.pooyan.namakadetv;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Tracks first discovery on this device with an in-memory cache. NOT the source website's upload date. */
final class CatalogFirstSeen {
    private static final String PREF = "pooyan_catalog_first_seen";
    private static final int LIMIT = 2500;
    private static final WeakHashMap<SharedPreferences, Map<String, Long>> CACHE = new WeakHashMap<>();

    private CatalogFirstSeen() {}

    private static Map<String, Long> loadLocked(SharedPreferences p) {
        Map<String, Long> map = CACHE.get(p);
        if (map != null) return map;
        map = new HashMap<>();
        for (Map.Entry<String, ?> entry : p.getAll().entrySet()) {
            if (entry.getValue() instanceof Long) map.put(entry.getKey(), (Long) entry.getValue());
        }
        CACHE.put(p, map);
        return map;
    }

    static void record(Context context, List<FarsiPlexTitle> titles) {
        if (context == null || titles == null || titles.isEmpty()) return;
        SharedPreferences p = context.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
        synchronized (CACHE) {
            Map<String, Long> all = loadLocked(p);
            SharedPreferences.Editor editor = p.edit();
            long now = System.currentTimeMillis();
            boolean changed = false;
            for (FarsiPlexTitle title : titles) {
                if (title == null || title.url == null || title.url.isEmpty()) continue;
                if (!all.containsKey(title.url)) {
                    all.put(title.url, now);
                    editor.putLong(title.url, now);
                    changed = true;
                }
            }
            if (!changed) return;
            if (all.size() > LIMIT) {
                List<Map.Entry<String, Long>> ordered = new ArrayList<>(all.entrySet());
                ordered.sort(Comparator.comparingLong(Map.Entry::getValue));
                for (int i = 0; i < ordered.size() - LIMIT; i++) {
                    String victim = ordered.get(i).getKey();
                    all.remove(victim);
                    editor.remove(victim);
                }
            }
            editor.apply();
        }
    }

    static Map<String, Long> snapshot(Context context) {
        if (context == null) return new HashMap<>();
        SharedPreferences p = context.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
        synchronized (CACHE) {
            return new HashMap<>(loadLocked(p));
        }
    }
}
