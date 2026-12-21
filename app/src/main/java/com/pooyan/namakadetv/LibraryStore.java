package com.pooyan.namakadetv;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Local-only watch history and bookmarks (no account or remote sync). */
public final class LibraryStore {
    public static final class Entry {
        public String title, url, pageUrl, posterUrl;
        public long positionMs, durationMs, updatedAt;
        Entry(String title, String url, String pageUrl, long positionMs, long durationMs, long updatedAt) {
            this(title, url, pageUrl, positionMs, durationMs, updatedAt, "");
        }
        Entry(String title, String url, String pageUrl, long positionMs, long durationMs, long updatedAt, String posterUrl) {
            this.title = title; this.url = url; this.pageUrl = pageUrl; this.posterUrl = posterUrl;
            this.positionMs = positionMs; this.durationMs = durationMs; this.updatedAt = updatedAt;
        }
    }

    private static final class CachedList {
        final String raw;
        final List<Entry> items;
        CachedList(String raw, List<Entry> items) { this.raw = raw; this.items = items; }
    }

    private static final java.util.WeakHashMap<SharedPreferences, Map<String, CachedList>> CACHE =
            new java.util.WeakHashMap<>();
    private final SharedPreferences preferences;
    public LibraryStore(Context c) {
        preferences = ProfileStore.data(c,"namakade_local_library");
    }

    LibraryStore(SharedPreferences preferences){this.preferences=preferences;}

    private static List<Entry> copyOf(List<Entry> source) {
        List<Entry> copy = new ArrayList<>(source.size());
        for (Entry e : source) {
            copy.add(new Entry(e.title, e.url, e.pageUrl, e.positionMs, e.durationMs, e.updatedAt, e.posterUrl));
        }
        return copy;
    }

    private Map<String, CachedList> bucket() {
        synchronized (CACHE) {
            Map<String, CachedList> map = CACHE.get(preferences);
            if (map == null) {
                map = new HashMap<>();
                CACHE.put(preferences, map);
            }
            return map;
        }
    }

    private List<Entry> read(String key) {
        synchronized (preferences) {
            String raw = preferences.getString(key, "[]");
            Map<String, CachedList> map = bucket();
            CachedList hit = map.get(key);
            if (hit != null && raw.equals(hit.raw)) return copyOf(hit.items);
            List<Entry> out = new ArrayList<>();
            try {
                JSONArray data = new JSONArray(raw);
                for (int i = 0; i < data.length(); i++) {
                    JSONObject j = data.optJSONObject(i);
                    if (j == null) continue;
                    String url = j.optString("url", "");
                    if (!StreamDetector.isHttpsUrl(url)) continue;
                    out.add(new Entry(j.optString("title", "بدون عنوان"), url,
                            j.optString("page", ""), Math.max(0, j.optLong("pos")),
                            Math.max(0, j.optLong("duration")), j.optLong("updated"), j.optString("poster", "")));
                }
            } catch(Exception e){android.util.Log.w("LibraryStore","operation failed (ignored)",e);}
            map.put(key, new CachedList(raw, out));
            return copyOf(out);
        }
    }

    private void write(String key, List<Entry> entries, int limit) {
        JSONArray data = new JSONArray();
        List<Entry> normalized = new ArrayList<>(Math.min(entries.size(), limit));
        for (int i = 0; i < Math.min(entries.size(), limit); i++) {
            Entry e = entries.get(i);
            JSONObject j = new JSONObject();
            try {
                String savedUrl = e.url;
                String savedPage = e.pageUrl;
                // Continue watching opens the title again. Do not retain short-lived provider URLs.
                if (MediaProbe.providerMedia(savedUrl) && StreamDetector.isHttpsUrl(savedPage)
                        && !FarsiPlexUrlPolicy.mediaType(savedPage).isEmpty()) {
                    savedPage = FarsiPlexUrlPolicy.normalize(FarsiPlexUrlPolicy.SITE, savedPage);
                    savedUrl = savedPage;
                }
                String savedPoster = e.posterUrl == null ? "" : e.posterUrl;
                j.put("title", e.title); j.put("url", savedUrl); j.put("page", savedPage);
                j.put("pos", e.positionMs); j.put("poster", savedPoster); j.put("duration", e.durationMs);
                j.put("updated", e.updatedAt);
                data.put(j);
                if (StreamDetector.isHttpsUrl(savedUrl)) {
                    normalized.add(new Entry(e.title == null ? "بدون عنوان" : e.title, savedUrl,
                            savedPage == null ? "" : savedPage, Math.max(0, e.positionMs),
                            Math.max(0, e.durationMs), e.updatedAt, savedPoster));
                }
            } catch(Exception failure){android.util.Log.w("LibraryStore","operation failed (ignored)",failure);}
        }
        String serialized = data.toString();
        preferences.edit().putString(key, serialized).apply();
        bucket().put(key, new CachedList(serialized, normalized));
    }

    private void upsert(String key, Entry e, int limit) {synchronized(preferences){
        List<Entry> list = read(key);
        list.removeIf(item -> ("resume".equals(key)||"watched".equals(key)||"completed".equals(key)) ? PlaybackResumePolicy.identity(item.url,item.pageUrl).equals(PlaybackResumePolicy.identity(e.url,e.pageUrl)) : item.url.equals(e.url));
        list.add(0, e);
        write(key, list, limit);
    }}

    public List<Entry> recentPages() { return read("pages"); }
    public List<Entry> bookmarks() { return read("favorites"); }
    public List<Entry> resumeList() { return read("resume"); }

    public void visit(String title, String url) { visit(title, url, ""); }
    public void visit(String title, String url, String posterUrl) {
        if (StreamDetector.isHttpsUrl(url)) {
            String existingPoster = "";
            for (Entry e : recentPages()) if (e.url.equals(url)) { existingPoster = e.posterUrl; break; }
            String poster = PosterPolicy.accept(url, posterUrl) ? posterUrl : existingPoster;
            upsert("pages", new Entry(title, url, url, 0, 0, System.currentTimeMillis(), poster), 60);
        }
    }
    public void addBookmark(String title, String url) {
        if (StreamDetector.isHttpsUrl(url)) {
            String poster = "";
            for (Entry e : recentPages()) if (e.url.equals(url)) { poster = e.posterUrl; break; }
            upsert("favorites", new Entry(title, url, url, 0, 0, System.currentTimeMillis(), poster), 50);
        }
    }
    public void removeBookmark(String url) {synchronized(preferences){
        List<Entry> list = read("favorites");
        list.removeIf(e -> e.url.equals(url));
        write("favorites", list, 50);
    }}
    public boolean hasBookmark(String url) {
        for (Entry e : bookmarks()) if (e.url.equals(url)) return true;
        return false;
    }
    public long getResumePosition(String videoUrl) {for(Entry e:resumeList())if(e.url.equals(videoUrl))return e.positionMs;return 0;}
    public long getResumePosition(String videoUrl,String pageUrl) {
        String id=PlaybackResumePolicy.identity(videoUrl,pageUrl);
        for(Entry e:resumeList())if(PlaybackResumePolicy.identity(e.url,e.pageUrl).equals(id))return e.positionMs;
        return 0;
    }
    public void removePlayback(String stream,String page){synchronized(preferences){
        String id=PlaybackResumePolicy.identity(stream,page);
        List<Entry> entries=read("resume");
        entries.removeIf(e->PlaybackResumePolicy.identity(e.url,e.pageUrl).equals(id));
        write("resume",entries,40);
    }}
    public void savePlayback(String title,String streamUrl,String pageUrl,long position,long duration){synchronized(preferences){
        if(!StreamDetector.isHttpsUrl(streamUrl))return;
        if(position<=0)return;
        clearForgotten(pageUrl,streamUrl);
        boolean complete=isComplete(position,duration);
        Entry history=new Entry(title,streamUrl,pageUrl,position,Math.max(0,duration),System.currentTimeMillis());
        upsert("watched",history,200);
        if(complete){upsert("completed",history,200);removePlayback(streamUrl,pageUrl);return;}
        String poster="";
        for(Entry e:recentPages())if(e.url.equals(pageUrl)){poster=e.posterUrl;break;}
        upsert("resume",new Entry(title,streamUrl,pageUrl,Math.max(0,position),Math.max(0,duration),System.currentTimeMillis(),poster),40);
    }}
    public List<Entry> watched(){return read("watched");}
    public List<Entry> completed(){return read("completed");}
    public void complete(String title,String stream,String page,long duration){synchronized(preferences){
        String target=StreamDetector.isHttpsUrl(stream)?stream:page;
        if(!StreamDetector.isHttpsUrl(target))return;
        clearForgotten(page,target);
        Entry entry=new Entry(title,target,page==null?"":page,Math.max(0,duration),Math.max(0,duration),System.currentTimeMillis());
        upsert("watched",entry,200);upsert("completed",entry,200);removePlayback(target,page);
    }}
    public void forget(String page,String stream){synchronized(preferences){
        String id=PlaybackResumePolicy.identity(stream,page);
        preferences.edit().putBoolean(forgottenKey(page,stream),true).apply();
        for(String key:new String[]{"watched","completed","resume"}){List<Entry> list=read(key);list.removeIf(e->PlaybackResumePolicy.identity(e.url,e.pageUrl).equals(id));write(key,list,200);}
    }}
    public void clearHistory(){synchronized(preferences){preferences.edit().remove("watched").remove("completed").remove("resume").apply();Map<String,CachedList> m=bucket();m.remove("watched");m.remove("completed");m.remove("resume");}}
    public boolean isComplete(long position,long duration){return PlaybackResumePolicy.completed(position,duration,preferences.getInt("completion",97));}
    private String forgottenKey(String page,String stream){return "forgotten_"+UltimateIdentity.sha256(PlaybackResumePolicy.identity(stream,page)).substring(0,24);}
    public boolean forgotten(String page,String stream){return preferences.getBoolean(forgottenKey(page,stream),false);}
    private void clearForgotten(String page,String stream){preferences.edit().remove(forgottenKey(page,stream)).apply();}
    public void completion(int percent){preferences.edit().putInt("completion",Math.max(90,Math.min(99,percent))).apply();}
    public void clear() {synchronized(preferences){
        preferences.edit().clear().apply();
        bucket().clear();
    }}
}
