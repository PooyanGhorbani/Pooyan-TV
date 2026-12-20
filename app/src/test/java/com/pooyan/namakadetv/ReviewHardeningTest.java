package com.pooyan.namakadetv;

import static org.junit.Assert.*;
import org.junit.Test;

/** Regression tests added with the v0.9.1 code review (pure JVM). */
public class ReviewHardeningTest {
    @Test public void cueQueueReportsWhenItHasNothingToWaitFor() {
        CueDelayQueue<String> q = new CueDelayQueue<>();
        assertTrue(q.isEmpty());
        q.add(1000, 500, "a");
        assertFalse(q.isEmpty());
        assertNull(q.poll(1200));
        assertFalse("not yet due, ticker must keep running", q.isEmpty());
        assertEquals("a", q.poll(1500));
        assertTrue("after the last cue the ticker may stop", q.isEmpty());
        q.add(0, 100, "b");
        q.clear();
        assertTrue(q.isEmpty());
    }

    @Test public void privateAndReservedAddressesStayBlockedInEveryNotation() {
        String[] blocked = {"127.0.0.1", "2130706433", "0x7f.1", "0177.0.0.1", "10.1.2.3", "172.16.0.1", "172.31.255.255",
            "192.168.1.1", "169.254.169.254", "100.64.0.1", "[::1]", "[::ffff:127.0.0.1]", "[fe80::1]", "[fd00::1]",
            "localhost", "printer", "nas.local", "router.home.arpa", "metadata.internal", "224.0.0.1", "255.255.255.255"};
        for (String h : blocked) assertFalse(h, NetworkAddressPolicy.isPublicHost(h));
        String[] allowed = {"example.com", "8.8.8.8", "172.200.1.1", "172.32.0.1", "[2606:4700:4700::1111]", "cdn.example.org."};
        for (String h : allowed) assertTrue(h, NetworkAddressPolicy.isPublicHost(h));
    }

    @Test public void pinLockScheduleEscalatesAndNeverExceedsOneHour() {
        assertEquals(0L, PinThrottle.lockAfterFailures(PinThrottle.FREE_ATTEMPTS));
        assertEquals(30_000L, PinThrottle.lockAfterFailures(PinThrottle.FREE_ATTEMPTS + 1));
        long previous = 0;
        for (int i = 1; i < 40; i++) {
            long lock = PinThrottle.lockAfterFailures(i);
            assertTrue(lock >= previous);
            assertTrue(lock <= PinThrottle.MAX_LOCK_MS);
            previous = lock;
        }
        assertEquals(0L, PinThrottle.remaining(1000, 2000));
        assertEquals(PinThrottle.MAX_LOCK_MS, PinThrottle.remaining(Long.MAX_VALUE, 0));
    }

    @Test public void updatesAcceptOnlyTheOfficialReleaseAssetPath() {
        String tag = "v0.9.2", name = "Pooyan-TV-v0.9.2-preview.apk";
        String ok = "https://github.com/PooyanGhorbani/Pooyan-TV/releases/download/" + tag + "/" + name;
        assertTrue(UpdatePolicy.validAsset(ok, tag, name));
        assertFalse(UpdatePolicy.validAsset(ok.replace("PooyanGhorbani", "Evil"), tag, name));
        assertFalse(UpdatePolicy.validAsset(ok + "?x=1", tag, name));
        assertFalse(UpdatePolicy.validAsset(ok.replace("https", "http"), tag, name));
        assertFalse(UpdatePolicy.validAsset(ok, "v0.9.2-beta", name));
        assertTrue(UpdatePolicy.newer("v0.9.2", "0.9.1"));
        assertFalse(UpdatePolicy.newer("v0.9.1", "0.9.1"));
        assertFalse(UpdatePolicy.newer("v0.10", "0.9.1"));          // malformed tags never count as newer
        assertTrue(UpdatePolicy.newer("v0.10.0", "0.9.9"));          // numeric, not lexicographic
    }

    @Test public void resolverOriginMustBeAPublicRootHttpsHost() {
        assertEquals("https://my-worker.example.workers.dev", AiResolverUrlPolicy.normalize("https://My-Worker.example.workers.dev/"));
        assertEquals(AiResolverUrlPolicy.DEFAULT_ORIGIN, AiResolverUrlPolicy.normalize(AiResolverUrlPolicy.DEFAULT_ORIGIN));
        String[] bad = {"http://worker.example.com", "https://worker.example.com/path", "https://worker.example.com/?q=1",
            "https://worker.example.com:8443", "https://user@worker.example.com", "https://127.0.0.1", "https://2130706433",
            "https://0x7f.1", "https://localhost", "https://nas.lan", "https://router.home.arpa", "https://intranet", "", null};
        for (String value : bad) assertEquals(String.valueOf(value), "", AiResolverUrlPolicy.normalize(value));
    }
}
