package com.pooyan.namakadetv;

import java.net.InetAddress;
import java.util.Locale;

/**
 * Decides whether a host name or IP address is a public Internet destination.
 * Pure Java, no DNS lookups: literals are parsed here (IPv4 in every legacy notation, IPv6 incl.
 * IPv4-mapped / NAT64 / 6to4 forms, bracketed and zone-id variants), names are screened by rule.
 * {@link NetworkGuard} adds the DNS step for names.
 */
public final class NetworkAddressPolicy {
    private NetworkAddressPolicy() {}

    // Malformed numeric literals must not fall through to DNS as ordinary names.
    private static final java.util.regex.Pattern NUMERIC_HOST = java.util.regex.Pattern.compile(
            "(?:[+-]?(?:0x[+-]?[0-9a-f]+|[0-9]+)\\\\.)*[+-]?(?:0x[+-]?[0-9a-f]+|[0-9]+)");

    private static final String[] BLOCKED_SUFFIXES = {
        ".localhost", ".local", ".internal", ".lan", ".home", ".corp", ".intranet", ".private",
        ".localdomain", ".home.arpa", ".in-addr.arpa", ".ip6.arpa"
    };

    /** True when {@code host} (name or literal, optional brackets) may be contacted as a public host. */
    public static boolean isPublicHost(String host) {
        if (host == null) return false;
        String h = host.trim().toLowerCase(Locale.ROOT);
        if (h.endsWith(".")) h = h.substring(0, h.length() - 1);
        if (h.isEmpty() || h.length() > 253) return false;
        if (h.startsWith("[") && h.endsWith("]")) h = h.substring(1, h.length() - 1);
        if (h.indexOf(':') >= 0) {                       // IPv6 literal
            byte[] v6 = parseIpv6(h);
            return v6 != null && isPublic(v6);
        }
        byte[] v4 = parseIpv4Loose(h);
        if (v4 != null) return isPublic(v4);
        if (NUMERIC_HOST.matcher(h).matches()) return false;
        if (h.indexOf('.') < 0) return false;            // single-label names resolve inside private networks
        if (h.equals("localhost")) return false;
        for (String suffix : BLOCKED_SUFFIXES) if (h.endsWith(suffix)) return false;
        if (h.contains("..") || h.startsWith(".") || h.contains(" ") || h.contains("%") || h.contains("@")) return false;
        return true;
    }

    /** Public-address test for resolved addresses (4 or 16 raw bytes). */
    public static boolean isPublic(InetAddress address) {
        return address != null && isPublic(address.getAddress());
    }

    public static boolean isPublic(byte[] a) {
        if (a == null) return false;
        if (a.length == 4) return publicV4(a[0] & 255, a[1] & 255, a[2] & 255, a[3] & 255);
        if (a.length != 16) return false;
        int[] b = new int[16];
        for (int i = 0; i < 16; i++) b[i] = a[i] & 255;
        boolean first80Zero = true;
        for (int i = 0; i < 10; i++) if (b[i] != 0) { first80Zero = false; break; }
        if (first80Zero) {
            if (b[10] == 0xff && b[11] == 0xff) return publicV4(b[12], b[13], b[14], b[15]);     // ::ffff:a.b.c.d
            if (b[10] == 0 && b[11] == 0) return false;     // ::, ::1 and deprecated IPv4-compatible addresses
        }
        if (b[0] == 0x00 && b[1] == 0x64 && b[2] == 0xff && b[3] == 0x9b) {                        // 64:ff9b::/96 NAT64
            boolean zeros = true;
            for (int i = 4; i < 12; i++) if (b[i] != 0) { zeros = false; break; }
            return zeros && publicV4(b[12], b[13], b[14], b[15]);
        }
        if (b[0] == 0x20 && b[1] == 0x02) return publicV4(b[2], b[3], b[4], b[5]);                  // 2002::/16 6to4
        if (b[0] == 0x20 && b[1] == 0x01 && b[2] == 0x0d && b[3] == 0xb8) return false;            // documentation
        if (b[0] == 0x20 && b[1] == 0x01 && b[2] == 0 && b[3] == 0) return false;                  // Teredo
        if ((b[0] & 0xE0) != 0x20) return false;          // only global unicast 2000::/3; rejects ULA, link-local, multicast...
        return true;
    }

    private static boolean publicV4(int a, int b, int c, int d) {
        if (a == 0 || a == 10 || a == 127 || a >= 224) return false;
        if (a == 100 && (b & 0xC0) == 64) return false;                 // 100.64.0.0/10 carrier-grade NAT
        if (a == 169 && b == 254) return false;                          // link-local, cloud metadata
        if (a == 172 && (b & 0xF0) == 16) return false;                 // 172.16.0.0/12
        if (a == 192 && b == 168) return false;
        if (a == 192 && b == 0 && (c == 0 || c == 2)) return false;     // 192.0.0.0/24, TEST-NET-1
        if (a == 192 && b == 88 && c == 99) return false;                // 6to4 relay
        if (a == 198 && (b & 0xFE) == 18) return false;                  // benchmarking
        if (a == 198 && b == 51 && c == 100) return false;               // TEST-NET-2
        if (a == 203 && b == 0 && c == 113) return false;                // TEST-NET-3
        return true;
    }

    /** Parses 1-4 part IPv4 notations (dotted, decimal, hex 0x.., octal 0..); null when not a numeric address. */
    static byte[] parseIpv4Loose(String host) {
        String[] parts = host.split("\\.", -1);
        if (parts.length < 1 || parts.length > 4) return null;
        long[] values = new long[parts.length];
        for (int i = 0; i < parts.length; i++) {
            Long v = number(parts[i]);
            if (v == null) return null;
            values[i] = v;
        }
        long result = 0;
        for (int i = 0; i < parts.length - 1; i++) {
            if (values[i] < 0 || values[i] > 255) return null;
            result |= values[i] << (8 * (3 - i));
        }
        long last = values[parts.length - 1];
        long max = (1L << (8 * (4 - (parts.length - 1)))) - 1;
        if (last < 0 || last > max) return null;
        result |= last;
        return new byte[]{(byte) (result >> 24), (byte) (result >> 16), (byte) (result >> 8), (byte) result};
    }

    private static Long number(String s) {
        if (s.isEmpty()) return null;
        try {
            if (s.startsWith("0x")) {
                if (s.length() == 2) return Long.valueOf(0);
                for (int i = 2; i < s.length(); i++) {
                    char c = s.charAt(i);
                    if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) return null;
                }
                return Long.parseLong(s.substring(2), 16);
            }
            for (int i = 0; i < s.length(); i++) if (s.charAt(i) < '0' || s.charAt(i) > '9') return null;
            if (s.length() > 1 && s.startsWith("0")) {
                for (int i = 0; i < s.length(); i++) if (s.charAt(i) > '7') return null;
                return Long.parseLong(s, 8);
            }
            return Long.parseLong(s);
        } catch (NumberFormatException e) { return null; }
    }

    /** Parses an IPv6 literal (zone ids ignored, trailing dotted IPv4 supported); null when malformed. */
    static byte[] parseIpv6(String text) {
        String s = text;
        int zone = s.indexOf('%');
        if (zone >= 0) s = s.substring(0, zone);
        if (s.isEmpty() || s.indexOf(':') < 0) return null;
        int dbl = s.indexOf("::");
        if (dbl >= 0 && s.indexOf("::", dbl + 1) >= 0) return null;
        String head = dbl >= 0 ? s.substring(0, dbl) : s, tail = dbl >= 0 ? s.substring(dbl + 2) : "";
        java.util.List<Integer> left = groups(head), right = groups(tail);
        if (left == null || right == null) return null;
        int total = left.size() + right.size();
        if (dbl < 0 ? total != 8 : total > 7) return null;
        int[] g = new int[8];
        for (int i = 0; i < left.size(); i++) g[i] = left.get(i);
        for (int i = 0; i < right.size(); i++) g[8 - right.size() + i] = right.get(i);
        byte[] out = new byte[16];
        for (int i = 0; i < 8; i++) { out[2 * i] = (byte) (g[i] >> 8); out[2 * i + 1] = (byte) g[i]; }
        return out;
    }

    private static java.util.List<Integer> groups(String part) {
        java.util.List<Integer> list = new java.util.ArrayList<>();
        if (part.isEmpty()) return list;
        String[] items = part.split(":", -1);
        for (int i = 0; i < items.length; i++) {
            String item = items[i];
            if (item.isEmpty()) return null;
            if (item.indexOf('.') >= 0) {
                if (i != items.length - 1) return null;
                String[] q = item.split("\\.", -1);
                if (q.length != 4) return null;
                int[] n = new int[4];
                for (int k = 0; k < 4; k++) {
                    if (q[k].isEmpty() || q[k].length() > 3) return null;
                    for (int c = 0; c < q[k].length(); c++) if (q[k].charAt(c) < '0' || q[k].charAt(c) > '9') return null;
                    n[k] = Integer.parseInt(q[k]);
                    if (n[k] > 255) return null;
                }
                list.add((n[0] << 8) | n[1]);
                list.add((n[2] << 8) | n[3]);
            } else {
                if (item.length() > 4) return null;
                for (int k = 0; k < item.length(); k++) {
                    char c = item.charAt(k);
                    if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F'))) return null;
                }
                try { list.add(Integer.parseInt(item, 16)); } catch (NumberFormatException e) { return null; }
            }
        }
        return list;
    }
}
