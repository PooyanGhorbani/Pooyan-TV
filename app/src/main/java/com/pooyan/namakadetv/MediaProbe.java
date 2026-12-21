package com.pooyan.namakadetv;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.SSLException;

/** Bounded media check. Never transfer catalog cookies or a page query to a CDN. */
public final class MediaProbe {
    private MediaProbe() {}
    public static final class Result {
        public final boolean valid;
        public final SourceHealth.Failure failure;
        final int status;
        final boolean canTry, syntheticDns;
        final String detail;

        Result(boolean valid, SourceHealth.Failure failure) {
            this(valid, failure, 0, "");
        }
        Result(boolean valid, SourceHealth.Failure failure, int status, String detail) {
            this(valid, failure, status, detail, false);
        }
        Result(boolean valid, SourceHealth.Failure failure, int status, String detail, boolean canTry) {
            this(valid, failure, status, detail, canTry, false);
        }
        Result(boolean valid, SourceHealth.Failure failure, int status, String detail, boolean canTry, boolean syntheticDns) {
            this.syntheticDns = syntheticDns;
            this.canTry = canTry;
            this.valid = valid;
            this.failure = failure;
            this.status = status;
            this.detail = detail;
        }
        String message() {
            if (valid) return "";
            String reason = detail.isEmpty() ? SourceHealth.message(failure) : detail;
            return status > 0 ? reason + " (HTTP " + status + ")" : reason;
        }
    }

    interface Opener { HttpURLConnection open(String url) throws IOException; }

    public static boolean valid(String url) { return inspect(url).valid; }

    static boolean providerMedia(String url) {
        if (!StreamDetector.isDirectMedia(url)) return false;
        URI uri = URI.create(url.trim());
        return "pl.farsiplex.buzz".equalsIgnoreCase(uri.getRawAuthority()) && uri.getRawFragment() == null;
    }

    static boolean providerMp4(String url) {
        if (!providerMedia(url)) return false;
        URI uri = URI.create(url.trim());
        String rawPath = uri.getRawPath();
        return rawPath != null && rawPath.matches("/(?:movies|series)/[a-zA-Z0-9._/-]+\\.mp4")
                && rawPath.equals(uri.normalize().getRawPath());
    }

    public static Result inspect(String url) {
        return inspect(url, false, 10000);
    }

    static Result inspect(String url, boolean fromPlayer, int timeoutMs) {
        return inspect(url, fromPlayer, timeoutMs, u -> (HttpURLConnection) new URL(u).openConnection());
    }

    static Result inspect(String url, boolean fromPlayer, int timeoutMs, Opener opener) {
        if (!StreamDetector.isDirectMedia(url) || (fromPlayer && !providerMedia(url)))
            return new Result(false, SourceHealth.Failure.UNSUPPORTED);
        long deadline = System.nanoTime() + timeoutMs * 1_000_000L;
        boolean range = true;
        String current = url;
        boolean approved = false;
        try {
            for (int attempt = 0; attempt < 3; attempt++) {
                remaining(deadline);
                NetworkGuard.requirePublicUrl(current);
                approved = true;
                HttpURLConnection c = opener.open(current);
                try {
                    c.setConnectTimeout(remaining(deadline));
                    c.setReadTimeout(remaining(deadline));
                    c.setInstanceFollowRedirects(false);
                    c.setUseCaches(false);
                    if (range) c.setRequestProperty("Range", "bytes=0-4095");
                    if (fromPlayer) {
                        c.setRequestProperty("Referer", FarsiPlexUrlPolicy.SITE + "/");
                        c.setRequestProperty("Accept-Encoding", "identity");
                    }
                    int status = c.getResponseCode();
                    if (fromPlayer && attempt < 2) {
                        if (range && status == 416) {
                            // Some servers reject a bounded range. Limit the normal GET locally.
                            range = false;
                            continue;
                        }
                        if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                            String location = c.getHeaderField("Location");
                            if (location != null && !location.trim().isEmpty()) {
                                String next = new URI(current).resolve(location).toString();
                                if (providerMedia(next) && !current.equals(next)) {
                                    current = next;
                                    continue;
                                }
                            }
                            return new Result(false, SourceHealth.Failure.HTTP, status, "مسیر جدید ویدئو مجاز نیست.");
                        }
                    }
                    if (status != 200 && status != 206) {
                        SourceHealth.Failure failure = status == 410 ? SourceHealth.Failure.EXPIRED
                                : status == 401 || status == 402 || status == 403
                                ? SourceHealth.Failure.ACCESS : SourceHealth.Failure.HTTP;
                        return new Result(false, failure, status, "");
                    }
                    try (InputStream in = c.getInputStream()) {
                        return sniff(in, deadline);
                    }
                } finally {
                    c.disconnect();
                }
            }
        } catch (SocketTimeoutException e) {
            return new Result(false, SourceHealth.Failure.TIMEOUT, 0, "", approved && fromPlayer);
        } catch (UnknownHostException e) {
            return new Result(false, SourceHealth.Failure.NETWORK, 0, "نشانی سرور ویدئو پیدا نشد (DNS).");
        } catch (SecurityException e) {
            // Do not open a probe socket to reserved addresses. Only offer a user-initiated
            // player test for the fixed provider when BOTH names use a synthetic proxy range.
            boolean proxy = fromPlayer && providerMp4(url) && NetworkGuard.providerUsesSyntheticDns();
            return new Result(false, SourceHealth.Failure.NETWORK, 0,
                    proxy ? "بررسی اولیه با DNS مجازی انجام نشد." : "شبکه برای سرور ویدئو نشانی غیرعمومی برگرداند (DNS).", proxy, proxy);
        } catch (SSLException e) {
            return new Result(false, SourceHealth.Failure.NETWORK, 0, "ارتباط امن با سرور ویدئو برقرار نشد (TLS).");
        } catch (IOException e) {
            return new Result(false, SourceHealth.Failure.NETWORK, 0, "", approved && fromPlayer);
        } catch (Exception e) {
            return new Result(false, SourceHealth.Failure.NETWORK);
        }
        return new Result(false, SourceHealth.Failure.HTTP);
    }

    private static int remaining(long deadline) throws SocketTimeoutException {
        long left = (deadline - System.nanoTime()) / 1_000_000L;
        if (left <= 0 || Thread.currentThread().isInterrupted()) throw new SocketTimeoutException();
        return (int) Math.min(5000, left);
    }

    private static Result sniff(InputStream in, long deadline) throws IOException {
        byte[] bytes = new byte[4096];
        int n = 0;
        while (n < bytes.length) {
            remaining(deadline);
            int read = in.read(bytes, n, bytes.length - n);
            if (read <= 0) break;
            n += read;
            // Do not wait for the full range once the file signature has arrived.
            if (n >= 8 && bytes[4] == 'f' && bytes[5] == 't' && bytes[6] == 'y' && bytes[7] == 'p')
                return new Result(true, null);
            if (n >= 4 && (bytes[0] & 255) == 0x1a && (bytes[1] & 255) == 0x45
                    && (bytes[2] & 255) == 0xdf && (bytes[3] & 255) == 0xa3)
                return new Result(true, null);
        }
        String text = new String(bytes, 0, n, StandardCharsets.UTF_8);
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        text = text.trim();
        boolean ok = text.startsWith("#EXTM3U") || text.contains("<MPD");
        return new Result(ok, ok ? null : SourceHealth.Failure.UNSUPPORTED);
    }
}
