package com.pooyan.namakadetv;

import java.net.URI;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A resolution explicitly offered by a title's public watch page. */
final class FarsiPlexQuality {
    private static final Pattern RES = Pattern.compile("(?<=[._-])(2160|1440|1080|720|576|480|360|240)(?=[._-])");
    final String frame;
    final String mediaPath;
    final int height;
    private final String group;

    private FarsiPlexQuality(String frame, String path, int height, String group) {
        this.frame = frame;
        this.mediaPath = path;
        this.height = height;
        this.group = group;
    }

    /** The source parameter is an identifier only. Never fetch it or use it as the playback URL. */
    private static FarsiPlexQuality read(String frame, String watchId) {
        try {
            URI u = URI.create(frame);
            if (!"https".equals(u.getScheme()) || !"farsiplex.com".equals(u.getRawAuthority())
                    || u.getRawPath() == null || !u.getRawPath().matches("/jwplayer/?") || u.getRawFragment() != null
                    || u.getRawQuery() == null) return null;
            // Do not change any signed, opaque, or unfamiliar player request.
            String[] fields = u.getRawQuery().split("&", -1);
            if (fields.length != 3) return null;
            Map<String, String> params = new HashMap<>();
            for (String field : fields) {
                int eq = field.indexOf('=');
                if (eq <= 0) return null;
                String key = field.substring(0, eq);
                if (params.put(key, URLDecoder.decode(field.substring(eq + 1), "UTF-8")) != null) return null;
            }
            if (!watchId.equals(params.get("id")) || !"mp4".equals(params.get("type"))
                    || !params.containsKey("source")) return null;
            URI source = URI.create(params.get("source"));
            if (!"https".equals(source.getScheme()) || !"cdn2.farsiland.com".equals(source.getRawAuthority())
                    || source.getRawQuery() != null || source.getRawFragment() != null) return null;
            String path = source.getRawPath();
            if (path == null || !path.matches("/(?:movies|series)/[a-zA-Z0-9._/-]+\\.mp4")
                    || !path.equals(source.normalize().getRawPath())) return null;
            Matcher marker = RES.matcher(path);
            if (!marker.find(path.lastIndexOf('/') + 1)) return null;
            int height = Integer.parseInt(marker.group());
            String group = path.substring(0, marker.start()) + "#" + path.substring(marker.end());
            if (marker.find()) return null;
            return new FarsiPlexQuality(frame, path, height, group);
        } catch (IllegalArgumentException | java.io.UnsupportedEncodingException e) {
            return null;
        }
    }

    /** Keep one family of renditions. Unrelated films and other episodes cannot enter the menu. */
    static List<FarsiPlexQuality> offered(Set<String> frames, String watchId) {
        List<FarsiPlexQuality> options = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        for (String frame : frames) {
            FarsiPlexQuality option = read(frame, watchId);
            if (option == null || (!options.isEmpty() && !options.get(0).group.equals(option.group))) continue;
            if (seen.add(option.height)) options.add(option);
            if (options.size() == FarsiPlexSources.LIMIT) break;
        }
        // Keep the older single-player path for embeds which do not advertise qualities.
        if (options.isEmpty()) for (String frame : frames) {
            options.add(new FarsiPlexQuality(frame, "", 0, ""));
            if (options.size() == 2) break;
        }
        return options;
    }

    static List<PlaybackCandidate> menu(List<PlaybackCandidate> available, String page) {
        List<PlaybackCandidate> choices = new ArrayList<>();
        Set<Integer> heights = new HashSet<>();
        for (PlaybackCandidate c : available) {
            // Preserve the existing source picker for mixed providers and unknown formats.
            if (c.height <= 0 || !page.equals(c.page) || !MediaProbe.providerMp4(c.url)
                    || !heights.add(c.height)) return java.util.Collections.emptyList();
            choices.add(c);
        }
        choices.sort((a, b) -> Integer.compare(b.height, a.height));
        return choices.size() > 1 ? choices : java.util.Collections.emptyList();
    }

    String request(long now) {
        // The site's cached wrapper sometimes returns the first resolution for all three frames.
        // Refresh only the declared, unsigned HTML document. Leave every CDN signature intact.
        return height == 0 ? frame : frame + "&_=" + now;
    }

    void collect(FarsiPlexSources all, FarsiPlexPlayback.Reply reply, String page) {
        FarsiPlexSources parsed = new FarsiPlexSources();
        parsed.collect(org.jsoup.Jsoup.parse(reply.html, reply.url), reply.html, page);
        all.configSeen |= parsed.configSeen;
        all.invalidConfig |= parsed.invalidConfig;
        all.rejected |= parsed.rejected;
        for (PlaybackCandidate c : parsed.entries) {
            if (all.entries.size() >= FarsiPlexSources.LIMIT) break;
            if (height != 0 && !mediaPath.equals(URI.create(c.url).getRawPath())) {
                all.wrongQuality = true;
                continue;
            }
            if (all.entries.stream().noneMatch(entry -> entry.url.equals(c.url)))
                all.entries.add(height == 0 ? c : new PlaybackCandidate(c.url, c.page, height, false));
        }
    }
}
