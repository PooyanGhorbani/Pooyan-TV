package com.pooyan.namakadetv;

import static org.junit.Assert.*;
import java.net.InetAddress;
import java.net.UnknownHostException;
import org.junit.After;
import org.junit.Test;

public class NetworkAddressPolicyTest {
    @After public void restore() { NetworkGuard.setResolver(null); }

    private static void blocked(String host) { assertFalse(host, NetworkAddressPolicy.isPublicHost(host)); }
    private static void allowed(String host) { assertTrue(host, NetworkAddressPolicy.isPublicHost(host)); }

    @Test public void ordinaryPublicHostsAreAllowed() {
        allowed("example.org"); allowed("cdn.example.co.uk"); allowed("8.8.8.8"); allowed("1.1.1.1");
        allowed("[2606:4700:4700::1111]"); allowed("2001:4860:4860::8888"); allowed("172.32.0.1"); allowed("172.15.255.255");
        allowed("100.63.255.255"); allowed("198.20.0.1");
    }

    @Test public void ipv4PrivateAndReservedRangesAreBlocked() {
        for (String h : new String[]{"0.0.0.0", "10.0.0.1", "10.255.255.255", "127.0.0.1", "127.255.255.254", "169.254.169.254",
                "172.16.0.1", "172.31.255.255", "172.20.5.5", "192.168.1.1", "100.64.0.1", "100.127.255.255", "192.0.0.5", "192.0.2.9",
                "198.18.0.1", "198.19.255.255", "198.51.100.7", "203.0.113.9", "224.0.0.1", "239.255.255.250", "240.0.0.1", "255.255.255.255"})
            blocked(h);
    }

    @Test public void legacyIpv4NotationsAreCaught() {
        blocked("2130706433");      // 127.0.0.1 as one decimal number
        blocked("0x7f000001");      // hex
        blocked("0x7f.0.0.1");
        blocked("017700000001");    // octal
        blocked("0177.0.0.1");
        blocked("127.1");           // short form
        blocked("10.1");
        blocked("3232235777");      // 192.168.1.1
        blocked("0xc0a80101");
        blocked("167772161");       // 10.0.0.1
        allowed("134744072");       // 8.8.8.8 in decimal
    }

    @Test public void ipv6LoopbackPrivateLinkLocalAndMulticastAreBlocked() {
        for (String h : new String[]{"[::1]", "::1", "[::]", "[fe80::1]", "fe80::1%eth0", "[fc00::1]", "[fd12:3456::1]", "[fec0::1]",
                "[ff02::1]", "[2001:db8::1]", "[2001:0:4136:e378:8000:63bf:3fff:fdd2]", "[100::1]"})
            blocked(h);
    }

    @Test public void embeddedIpv4InIpv6IsJudgedByItsIpv4Part() {
        blocked("[::ffff:127.0.0.1]"); blocked("[::ffff:10.0.0.1]"); blocked("::ffff:c0a8:0101");
        blocked("[::127.0.0.1]"); blocked("[64:ff9b::7f00:1]"); blocked("[64:ff9b::10.1.2.3]"); blocked("[2002:7f00:1::1]"); blocked("[2002:c0a8:101::1]");
        allowed("[::ffff:8.8.8.8]"); allowed("[64:ff9b::808:808]"); allowed("[2002:808:808::1]");
    }

    @Test public void malformedIpv6IsRefused() {
        blocked("[:::1]"); blocked("[1::2::3]"); blocked("[12345::1]"); blocked("[g::1]"); blocked("[1:2:3:4:5:6:7:8:9]"); blocked("[::1.2.3]");
    }

    @Test public void privateNamesAndSingleLabelHostsAreBlocked() {
        for (String h : new String[]{"localhost", "LOCALHOST", "localhost.", "app.localhost", "printer.local", "nas.lan", "router.home", "db.internal",
                "metadata.google.internal", "intranet", "server", "x.corp", "host.home.arpa", ".example.org", "a..b.org", "evil.org@10.0.0.1", "", " "})
            blocked(h);
        assertFalse(NetworkAddressPolicy.isPublicHost(null));
    }

    @Test public void mixedCaseTrailingDotAndBracketsAreNormalised() {
        allowed("Example.ORG"); allowed("example.org."); blocked("[::1]"); blocked("127.0.0.1.");
    }

    @Test public void resolvedAddressesAreChecked() throws Exception {
        assertTrue(NetworkAddressPolicy.isPublic(InetAddress.getByAddress(new byte[]{8, 8, 8, 8})));
        assertFalse(NetworkAddressPolicy.isPublic(InetAddress.getByAddress(new byte[]{10, 0, 0, 1})));
        assertFalse(NetworkAddressPolicy.isPublic(InetAddress.getByName("::1")));
        assertFalse(NetworkAddressPolicy.isPublic((InetAddress) null));
    }

    @Test public void dnsNameResolvingToPrivateAddressIsRefused() throws Exception {
        NetworkGuard.setResolver(h -> new InetAddress[]{InetAddress.getByAddress(new byte[]{(byte) 192, (byte) 168, 0, 10})});
        try { NetworkGuard.requirePublicUrl("https://sneaky.example.org/manifest.json"); fail("must be blocked"); }
        catch (SecurityException expected) { /* ok */ }
    }

    @Test public void oneBadAnswerAmongGoodOnesBlocksTheHost() throws Exception {
        NetworkGuard.setResolver(h -> new InetAddress[]{InetAddress.getByAddress(new byte[]{8, 8, 4, 4}), InetAddress.getByName("::1")});
        try { NetworkGuard.requirePublicHost("mixed.example.org"); fail(); } catch (SecurityException expected) { /* ok */ }
    }

    @Test public void publicDnsAnswerIsAccepted() throws Exception {
        NetworkGuard.setResolver(h -> new InetAddress[]{InetAddress.getByAddress(new byte[]{93, (byte) 184, (byte) 216, 34})});
        NetworkGuard.requirePublicUrl("https://example.org/a.json");
    }

    @Test public void unresolvableNameIsAnIoError() {
        NetworkGuard.setResolver(h -> { throw new UnknownHostException(h); });
        try { NetworkGuard.requirePublicHost("nope.example.org"); fail(); }
        catch (java.io.IOException expected) { /* ok */ }
    }

    @Test public void literalHostsNeverTriggerDns() throws Exception {
        NetworkGuard.setResolver(h -> { throw new AssertionError("DNS must not be used for literals: " + h); });
        NetworkGuard.requirePublicHost("8.8.8.8");
        NetworkGuard.requirePublicHost("[2606:4700:4700::1111]");
        try { NetworkGuard.requirePublicHost("2130706433"); fail(); } catch (SecurityException expected) { /* ok */ }
    }

    @Test public void addonManifestPolicyUsesTheSameRules() {
        for (String host : new String[]{"[::1]", "2130706433", "0x7f.1", "[::ffff:10.0.0.1]", "169.254.169.254", "172.20.1.1", "172.200.1.1x", "nas.local", "intranet"})
            assertFalse(host, AddonEndpointPolicy.validManifest("https://" + host + "/manifest.json"));
        assertTrue(AddonEndpointPolicy.validManifest("https://172.200.1.1/addon/manifest.json"));   // 172.200.x.x IS public
        assertTrue(AddonEndpointPolicy.validManifest("https://addon.example.org/manifest.json"));
        assertFalse(AddonEndpointPolicy.validManifest("https://addon.example.org:8443/manifest.json"));
    }
}
