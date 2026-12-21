package com.pooyan.namakadetv;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

/**
 * Connection-time SSRF guard for endpoints that come from user settings or from third-party
 * add-on data. Host names are resolved and EVERY returned address must be public; a name that
 * resolves to a private, loopback, link-local or otherwise reserved address is refused.
 *
 * Limitation (documented): HttpURLConnection resolves again when it connects, so a hostile DNS
 * server could still answer differently in that instant. The window is kept minimal by calling
 * {@link #requirePublicUrl(String)} directly before opening the connection and by never
 * following redirects.
 */
public final class NetworkGuard {
    private NetworkGuard() {}

    public interface Resolver { InetAddress[] resolve(String host) throws UnknownHostException; }
    private static volatile Resolver resolver = InetAddress::getAllByName;

    /** Test hook. */
    static void setResolver(Resolver value) { resolver = value == null ? InetAddress::getAllByName : value; }

    /** Diagnostic only. Neither synthetic nor private IPs pass requirePublicUrl. */
    static boolean providerUsesSyntheticDns() {
        try {
            for (String host : new String[]{"pl.farsiplex.buzz", "farsiplex.com"}) {
                InetAddress[] answers = resolver.resolve(host);
                if (answers == null || answers.length == 0) return false;
                for (InetAddress answer : answers) {
                    if (answer == null) return false;
                    byte[] ip = answer.getAddress();
                    if (ip.length != 4 || (ip[0] & 255) != 198 || (ip[1] & 254) != 18) return false;
                }
            }
            return true;
        } catch (UnknownHostException | SecurityException unavailable) { return false; }
    }

    public static void requirePublicUrl(String url) throws IOException {
        String host;
        try { host = new URI(url.trim()).getHost(); } catch (Exception e) { throw new IOException("Invalid URL"); }
        requirePublicHost(host);
    }

    public static void requirePublicHost(String host) throws IOException {
        if (!NetworkAddressPolicy.isPublicHost(host)) throw new SecurityException("Blocked non-public host");
        String bare = host.trim().toLowerCase(java.util.Locale.ROOT);
        if (bare.endsWith(".")) bare = bare.substring(0, bare.length() - 1);
        if (bare.startsWith("[") && bare.endsWith("]")) bare = bare.substring(1, bare.length() - 1);
        if (bare.indexOf(':') >= 0) return;                           // literal already validated
        boolean numeric = true;
        for (int i = 0; i < bare.length(); i++) {
            char c = bare.charAt(i);
            if (!(c == '.' || (c >= '0' && c <= '9') || c == 'x' || (c >= 'a' && c <= 'f'))) { numeric = false; break; }
        }
        if (numeric && NetworkAddressPolicy.parseIpv4Loose(bare) != null) return;
        InetAddress[] addresses = resolver.resolve(bare);
        if (addresses == null || addresses.length == 0) throw new UnknownHostException(bare);
        for (InetAddress address : addresses)
            if (!NetworkAddressPolicy.isPublic(address)) throw new SecurityException("Host resolves to a non-public address");
    }
}
