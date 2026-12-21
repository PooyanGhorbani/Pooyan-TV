package com.pooyan.namakadetv;

import org.json.JSONArray;
import org.json.JSONObject;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only media explicitly published by the current player. Never evaluate script or synthesize a URL. */
final class FarsiPlexSources {
    static final int LIMIT = 6;
    private static final Pattern CONFIG = Pattern.compile(
            "(?:\\b(?:var|const|let)\\s+jw\\s*=|\\bwindow\\.jw\\s*=|"
            + "\\bjwplayer\\s*\\([^()\\r\\n]{0,160}\\)\\s*\\.\\s*setup\\s*\\()\\s*\\{");
    private static final Pattern HEIGHT = Pattern.compile("(?<![0-9])(2160|1440|1080|720|576|480|360|240)(?![0-9])");
    final List<PlaybackCandidate> entries = new ArrayList<>();
    boolean configSeen, invalidConfig, rejected, wrongQuality;

    void collect(Document player, String html, String page) {
        boolean jwFirst=SourceRules.jwFirst();
        if(!jwFirst)collectHtml(player,page);
        // Old embeds also return just the configuration, with no script element.
        if (player.select("script").isEmpty()) parseScript(html, page);
        else for (Element script : player.select("script:not([src])")) {
            parseScript(script.data(), page);
            if (entries.size() >= LIMIT) break;
        }
        if(jwFirst)collectHtml(player,page);
    }

    private void collectHtml(Document player,String page){
        for(Element el:player.select("video[src], video source[src]"))
            add(el.absUrl("src"),el.attr("label")+" "+el.attr("res"),page);
    }

    private void parseScript(String text, String page) {
        Matcher marker = CONFIG.matcher(text);
        int start = 0;
        for (int n = 0; n < 8 && entries.size() < LIMIT && marker.find(start); n++) {
            configSeen = true;
            int begin = marker.end() - 1;
            int end = objectEnd(text, begin);
            start = end < 0 ? begin + 1 : end;
            if (end < 0) { invalidConfig = true; continue; }
            try {
                JSONObject config = new JSONObject(text.substring(begin, end));
                JSONArray playlist = config.optJSONArray("playlist");
                // Never treat later playlist entries as different resolutions of this episode.
                JSONObject current = playlist == null ? config : playlist.optJSONObject(0);
                if (current != null) collectItem(current, page);
            } catch (org.json.JSONException invalid) {
                invalidConfig = true;
            }
        }
    }

    private void collectItem(JSONObject item, String page) {
        JSONArray sources = item.optJSONArray("sources");
        if (sources != null) for (int i = 0; i < Math.min(32, sources.length()); i++) {
            JSONObject source = sources.optJSONObject(i);
            if (source != null) add(source.optString("file", ""),
                    source.optString("label", "") + " " + source.optString("height", ""), page);
        }
        add(item.optString("file", ""), item.optString("label", ""), page);
    }

    private void add(String value, String label, String page) {
        if (entries.size() >= LIMIT || value == null || value.trim().isEmpty()) return;
        String url = value.trim();
        if (url.startsWith("//")) url = "https:" + url;
        if (!MediaProbe.providerMedia(url)) { rejected = true; return; }
        for (PlaybackCandidate c : entries) if (c.url.equals(url)) return;
        String path = URI.create(url).getPath();
        if (path == null) path = "";
        Matcher height = HEIGHT.matcher(label + " " + path.substring(path.lastIndexOf('/') + 1));
        entries.add(new PlaybackCandidate(url, page, height.find() ? Integer.parseInt(height.group(1)) : 0, false));
    }

    private static int objectEnd(String text, int begin) {
        int depth = 0;
        char quote = 0;
        boolean escape = false;
        int limit = Math.min(text.length(), begin + 128 * 1024);
        for (int i = begin; i < limit; i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (escape) escape = false;
                else if (c == '\\') escape = true;
                else if (c == quote) quote = 0;
            } else if (c == '/' && i + 1 < limit && text.charAt(i + 1) == '/') {
                i += 2;
                while (i < limit && text.charAt(i) != '\n' && text.charAt(i) != '\r') i++;
            } else if (c == '/' && i + 1 < limit && text.charAt(i + 1) == '*') {
                int endComment = text.indexOf("*/", i + 2);
                if (endComment < 0 || endComment >= limit) return -1;
                i = endComment + 1;
            } else if (c == '"' || c == '\'') quote = c;
            else if (c == '{' || c == '[') {
                if (++depth > 32) return -1;
            } else if ((c == '}' || c == ']') && --depth == 0) return i + 1;
        }
        return -1;
    }
}
