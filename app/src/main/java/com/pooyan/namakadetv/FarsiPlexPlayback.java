package com.pooyan.namakadetv;

import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.net.URI;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import javax.net.ssl.SSLException;

/** Resolve only the page's public watch form and its own player. No guessed ids or URLs. */
public final class FarsiPlexPlayback {
    private static final String SITE = FarsiPlexUrlPolicy.SITE;
    private static final String WATCH = SITE + "/play/";
    static final String CLIENT = "PooyanTV/0.9.10 (Android TV; public catalog client)";

    private FarsiPlexPlayback() {}

    public static final class Result {
        public final String media, error;
        final boolean syntheticDns;
        public final List<PlaybackCandidate> candidates, trials;
        Result(String media, String error, List<PlaybackCandidate> candidates) {
            this(media, error, candidates, Collections.emptyList());
        }
        Result(String media, String error, List<PlaybackCandidate> candidates, List<PlaybackCandidate> trials) {
            this(media,error,candidates,trials,false);
        }
        Result(String media, String error, List<PlaybackCandidate> candidates, List<PlaybackCandidate> trials, boolean syntheticDns) {
            this.syntheticDns = syntheticDns;
            this.trials = trials;
            this.media = media;
            this.error = error;
            this.candidates = candidates;
        }
    }

    interface Fetcher {
        Reply fetch(String url, boolean post, String id, Map<String, String> cookies) throws Exception;
    }
    static final class Reply {
        final int status;
        final String url, location, html;
        final Map<String, String> cookies;
        Reply(int status, String url, String location, String html, Map<String, String> cookies) {
            this.status = status;
            this.url = url;
            this.location = location;
            this.html = html;
            this.cookies = cookies;
        }
    }

    static Result unavailable(String error) { return new Result("", error, Collections.emptyList()); }

    public static String resolve(Document episode) { return resolveDetailed(episode).media; }

    public static Result resolveDetailed(Document episode) {
        return resolveDetailed(episode, Jsoup.newSession(), deadline());
    }

    // Leave time for the UI callback before UnifiedRepository's 35 second timeout.
    static long deadline() { return System.nanoTime() + 30_000_000_000L; }

    static int timeout(long deadline, int capMs) throws SocketTimeoutException {
        long left = (deadline - System.nanoTime()) / 1_000_000L;
        if (left <= 0 || Thread.currentThread().isInterrupted()) throw new SocketTimeoutException();
        return (int) Math.min(capMs, left);
    }

    static Result resolveDetailed(Document episode, Connection session, long deadline) {
        String page = FarsiPlexUrlPolicy.normalize(SITE, episode.location());
        final String[] referrer = {SITE + "/"};
        // The fresh session owns its cookie jar. Never reuse it for another title or for media.
        return resolve(episode, (url, post, id, ignored) -> {
            String reqPath = URI.create(url).getPath();
            boolean frame = reqPath != null && reqPath.matches("/jwplayer/?");
            Connection c = session.newRequest().url(url).userAgent(CLIENT).followRedirects(false)
                    .ignoreHttpErrors(true).timeout(timeout(deadline, frame ? 5500 : 9000)).maxBodySize(1_000_000)
                    .referrer(post && !page.isEmpty() ? page : referrer[0]);
            if (frame) c.header("Cache-Control", "no-cache").header("Pragma", "no-cache");
            if (post) c.header("Origin", SITE).data("id", id).method(Connection.Method.POST);
            Connection.Response r = c.execute();
            if (!frame && r.statusCode() == 200) referrer[0] = FarsiPlexUrlPolicy.normalize(SITE, url);
            return new Reply(r.statusCode(), r.url().toString(), r.header("Location"), r.body(), Collections.emptyMap());
        }, (url, ms) -> MediaProbe.inspect(url, true, ms), deadline);
    }

    static Result resolveDetailed(Document episode, Fetcher fetcher, Predicate<String> probe) {
        return resolve(episode, fetcher, (url, ms) -> probe.test(url)
                ? new MediaProbe.Result(true, null)
                : new MediaProbe.Result(false, SourceHealth.Failure.UNSUPPORTED), deadline());
    }

    static Result resolve(Document episode, Fetcher fetcher, FarsiPlexVerifier.Check check, long deadline) {
        String stage = "صفحهٔ پخش";
        try {
            Element form = episode.selectFirst("form[id^=watch-][action][method=post]");
            if (form == null || !WATCH.equals(form.absUrl("action")))
                return unavailable("فرم پخش عمومی این عنوان پیدا نشد.");
            Element id = form.selectFirst("input[name=id]");
            if (id == null || !id.val().matches("[0-9]{1,9}"))
                return unavailable("شناسهٔ فرم پخش معتبر نیست.");

            Map<String, String> cookies = new HashMap<>();
            Reply play = fetcher.fetch(WATCH, true, id.val(), cookies);
            cookies.putAll(play.cookies);
            for (int i = 0; i < 3 && redirect(play.status); i++) {
                String next = allowedLink(play.url, play.location, false);
                if (next.isEmpty()) return unavailable("مسیر صفحهٔ پخش مجاز نیست.");
                play = fetcher.fetch(next, false, "", cookies);
                cookies.putAll(play.cookies);
            }
            if (play.status != 200) return unavailable(httpError(stage, play.status));
            Document player = Jsoup.parse(play.html, play.url);
            Set<String> frames = new LinkedHashSet<>();
            for (Element frame : player.select("iframe[src],iframe[data-src]")) {
                for (String attr : new String[]{"src", "data-src"}) {
                    String link = allowedLink(play.url, frame.attr(attr), true);
                    if (!link.isEmpty()) frames.add(link);
                }
                if (frames.size() >= 12) break;
            }
            FarsiPlexSources sources = new FarsiPlexSources();
            stage = "پلیر سایت";
            String problem = "";
            long fresh = System.currentTimeMillis();
            for (FarsiPlexQuality option : FarsiPlexQuality.offered(frames, id.val())) {
                if (Thread.currentThread().isInterrupted()) throw new SocketTimeoutException();
                if (!sources.entries.isEmpty() && deadline - System.nanoTime() < 5_000_000_000L) break;
                try {
                    Reply frame = fetcher.fetch(option.request(fresh++), false, "", cookies);
                    cookies.putAll(frame.cookies);
                    if (redirect(frame.status)) {
                        String next = allowedLink(frame.url, frame.location, true);
                        if (next.isEmpty()) {
                            problem = "مسیر پلیر سایت مجاز نیست.";
                            continue;
                        }
                        frame = fetcher.fetch(next, false, "", cookies);
                        cookies.putAll(frame.cookies);
                    }
                    if (frame.status != 200) {
                        problem = httpError(stage, frame.status);
                        if (frame.status == 401 || frame.status == 402 || frame.status == 403
                                || frame.status == 429) break;
                        continue;
                    }
                    option.collect(sources, frame, pageFor(episode));
                    if (option.height == 0 && !sources.entries.isEmpty()) break;
                } catch (SocketTimeoutException e) {
                    problem = "مهلت دریافت کیفیت‌های پخش تمام شد.";
                } catch (UnknownHostException | SSLException e) {
                    if (sources.entries.isEmpty()) throw e;
                    break;
                } catch (IOException e) {
                    problem = "ارتباط با پلیر سایت برقرار نشد.";
                }
            }
            if (frames.isEmpty()) sources.collect(player, play.html, pageFor(episode));
            if (sources.entries.isEmpty()) {
                if (!problem.isEmpty()) return unavailable(problem);
                if (sources.wrongQuality) return unavailable("فایل برگشتی با عنوان و کیفیت انتخابی مطابقت نداشت.");
                if (sources.rejected) return unavailable("پلیر سایت لینک ویدئو از میزبان یا قالب مجاز نداد.");
                if (sources.invalidConfig) return unavailable("اطلاعات ویدئو در پلیر سایت خوانده نشد.");
                if (frames.isEmpty() && !sources.configSeen) return unavailable("پلیر در صفحهٔ پخش پیدا نشد.");
                return unavailable("پلیر سایت لینک ویدئو برای این عنوان نداد.");
            }
            return FarsiPlexVerifier.verify(sources.entries, check, deadline);
        } catch (SocketTimeoutException e) {
            return unavailable("مهلت دریافت " + stage + " تمام شد.");
        } catch (UnknownHostException e) {
            return unavailable("نشانی " + stage + " پیدا نشد (DNS).");
        } catch (SSLException e) {
            return unavailable("اتصال امن به " + stage + " برقرار نشد (TLS).");
        } catch (IOException e) {
            return unavailable("ارتباط با " + stage + " برقرار نشد.");
        } catch (Exception e) {
            return unavailable("اطلاعات " + stage + " قابل خواندن نیست.");
        }
    }

    private static String pageFor(Document doc) {
        String page = FarsiPlexUrlPolicy.normalize(SITE, doc.location());
        return page.isEmpty() ? SITE + "/" : page;
    }

    private static boolean redirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    private static String allowedLink(String base, String value, boolean frame) {
        if (value == null || value.trim().isEmpty() || value.length() > 8192) return "";
        try {
            URI u = URI.create(base).resolve(value.trim());
            if (!"https".equalsIgnoreCase(u.getScheme()) || !"farsiplex.com".equalsIgnoreCase(u.getRawAuthority())
                    || u.getRawFragment() != null) return "";
            String rawPath = u.getRawPath();
            String pattern = frame ? "/jwplayer/?" : "/(play|player|play-[a-z-]+)/?";
            return rawPath != null && rawPath.matches(pattern) ? u.toString() : "";
        } catch (IllegalArgumentException e) { return ""; }
    }

    private static String httpError(String stage, int code) {
        if (code == 401 || code == 402 || code == 403)
            return "سایت دسترسی به " + stage + " را نپذیرفت (HTTP " + code + ").";
        return stage + " پاسخ معتبر نداد (HTTP " + code + ").";
    }
}
