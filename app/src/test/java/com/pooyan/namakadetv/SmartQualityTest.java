package com.pooyan.namakadetv;
import static org.junit.Assert.*;
import org.junit.Test;
import java.util.Arrays;
import java.util.List;

public class SmartQualityTest {
    private static final String PAGE="https://farsiplex.com/episode/fixture-01/";
    private PlaybackCandidate source(int height, boolean verified) {
        return new PlaybackCandidate("https://pl.farsiplex.buzz/series/fixture/01."+height+".mp4?md5=fixture",PAGE,height,verified);
    }
    @Test public void restrictToSameAssetAndPage() {
        PlaybackCandidate lo=source(480,true), mid=source(720,true), hi=source(1080,true);
        PlaybackCandidate other=new PlaybackCandidate(hi.url.replace("01.","02."),PAGE,1080,true);
        PlaybackCandidate page=new PlaybackCandidate(hi.url,PAGE.replace("01","02"),1080,true);
        PlaybackCandidate wrong=new PlaybackCandidate(hi.url,PAGE,480,true);
        List<PlaybackCandidate> options=SmartQuality.variants(Arrays.asList(hi,other,mid,lo,page,wrong,null),mid,false);
        assertEquals(Arrays.asList(lo,mid,hi),options);
        assertSame(mid,SmartQuality.atMost(options,720));
        assertSame(lo,SmartQuality.lower(options,720));
        assertNull(SmartQuality.lower(options,480));
    }
    @Test public void trialRequiresConsentAndCannotReplaceVerified() {
        PlaybackCandidate lo=source(480,false), hi=source(720,true);
        assertEquals(Arrays.asList(hi),SmartQuality.variants(Arrays.asList(lo,hi),hi,true));
        assertEquals(Arrays.asList(hi),SmartQuality.variants(Arrays.asList(lo,hi),lo,false));
        assertEquals(Arrays.asList(lo,hi),SmartQuality.variants(Arrays.asList(lo,hi),lo,true));
    }
    @Test public void conservativeSpeedThresholds() {
        assertEquals(480,SmartQuality.ceiling(3999999));
        assertEquals(720,SmartQuality.ceiling(4000000));
        assertEquals(1080,SmartQuality.ceiling(9000000));
    }
    @Test public void recoveryOnlyOnceAndBoundedSwitches() {
        SmartQuality.Session s=new SmartQuality.Session();
        s.buffering(100);assertFalse(s.reduce(10099));assertTrue(s.reduce(10100));
        s.changed(true);s.buffering(11000);assertFalse(s.recover(45999));assertTrue(s.recover(46000));
        s.buffering(47000);assertFalse(s.recover(90000));
        s.changed(true);s.changed(true);s.buffering(91000);assertFalse(s.reduce(110000));
        s.ready(111000);assertFalse(s.upgrade(200000));
    }
    @Test public void stableUpgradeOnlyOnceAndResetClock() {
        SmartQuality.Session s=new SmartQuality.Session();
        s.ready(100);assertFalse(s.upgrade(45099));assertTrue(s.upgrade(45100));
        s.resetClock();assertFalse(s.upgrade(50000));
        s.ready(51000);assertTrue(s.upgrade(96000));s.changed(false);
        s.ready(97000);assertFalse(s.upgrade(150000));
    }
    @Test public void countsActualBytesAndIdleSpeed() {
        PlaybackTraffic traffic=new PlaybackTraffic();
        assertEquals(0,traffic.sample(100));
        traffic.add(2000);traffic.add(-10);
        assertEquals(2000,traffic.sample(1100));
        traffic.add(4000);assertEquals(2000,traffic.sample(3100));
        assertEquals(6000,traffic.total());assertEquals(0,traffic.sample(4100));
    }
}
