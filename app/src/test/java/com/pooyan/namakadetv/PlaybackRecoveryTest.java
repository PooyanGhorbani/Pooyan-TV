package com.pooyan.namakadetv;

import static org.junit.Assert.*;
import static com.pooyan.namakadetv.PlaybackRecovery.Action.*;
import static com.pooyan.namakadetv.SourceHealth.Failure.*;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class PlaybackRecoveryTest {
    private static final String PAGE = "https://farsiplex.com/episode/fixture-01/";
    private static final String MP4 = "https://pl.farsiplex.buzz/series/fixture/01.720.mp4?md5=";
    private final PlaybackRecovery r = new PlaybackRecovery();
    private final PlaybackCandidate original = new PlaybackCandidate(MP4+"old",PAGE,720,true);

    @Test public void boundedRetriesPreservePositionAcrossFailedPrepares() {
        long[] delays={1500,4000,10000};
        for(int i=0;i<delays.length;i++){
            assertEquals(RETRY,r.failed(NETWORK,0,true,true,false,i==0?85000:0,i*5000));
            assertEquals(delays[i],r.delay());
            assertEquals(85000L,r.checkpoint(0));
        }
        assertEquals(FALLBACK,r.failed(TIMEOUT,0,true,true,false,0,20000));
        assertTrue(r.ready());
        assertFalse(r.pending());
        assertEquals(FALLBACK,r.failed(HTTP,503,true,true,false,87000,22000));
        r.reset();
        assertEquals(RETRY,r.failed(HTTP,503,true,true,false,90000,60000));
    }

    @Test public void offlineWaitHasDeadlineAndRespectsRestart() {
        assertEquals(RETRY,r.failed(TIMEOUT,0,false,true,false,31000,1000));
        assertTrue(r.waitingForNetwork(120999));
        assertFalse(r.waitingForNetwork(121000));
        r.seek(0);
        assertEquals(0L,r.checkpoint(31000));
        assertEquals(FALLBACK,r.failed(NETWORK,0,false,true,false,0,121000));
    }

    @Test public void expiredPublicLinkCanOnlyRefreshOnce() {
        assertEquals(REFRESH,r.failed(EXPIRED,410,true,true,false,79000,1));
        assertEquals(FALLBACK,r.failed(EXPIRED,410,true,true,false,0,2));
        r.reset();
        assertEquals(REFRESH,r.failed(ACCESS,403,true,true,false,79000,3));
        assertEquals(STOP,r.failed(ACCESS,403,true,true,false,0,4));
        r.reset();
        assertEquals(FALLBACK,r.failed(EXPIRED,410,false,true,false,79000,5));
    }

    @Test public void neverAutomaticallyRetryAccessOrCertificateErrors() {
        for(int status:new int[]{401,402,403,429})
            assertEquals(STOP,r.failed(HTTP,status,true,false,false,0,10));
        assertEquals(STOP,r.failed(NETWORK,0,true,true,true,10,20));
    }

    @Test public void replacementRequiresNewUrlForSameTitlePathAndHeight() {
        PlaybackCandidate fresh = new PlaybackCandidate(MP4+"new",PAGE,720,true);
        List<PlaybackCandidate> wrong = Arrays.asList(original,
            new PlaybackCandidate(fresh.url,PAGE+"other/",720,true),
            new PlaybackCandidate(fresh.url,PAGE.replace("01","02"),720,true),
            new PlaybackCandidate(fresh.url.replace("01.","02."),PAGE,720,true),
            new PlaybackCandidate(fresh.url,PAGE,480,true),
            new PlaybackCandidate(fresh.url.replace(".buzz/",".buzz.example/"),PAGE,720,true));
        assertNull(PlaybackRecovery.replacement(wrong,original));
        assertSame(fresh,PlaybackRecovery.replacement(Collections.singletonList(fresh),original));
    }

    @Test public void trialCannotSilentlyReplaceVerifiedSource() {
        PlaybackCandidate trial = new PlaybackCandidate(original.url,PAGE,720,false);
        PlaybackCandidate fresh = new PlaybackCandidate(MP4+"new",PAGE,720,false);
        FarsiPlexPlayback.Result result = new FarsiPlexPlayback.Result("","",Collections.emptyList(),Collections.singletonList(fresh));
        assertTrue(PlaybackRecovery.replace(Collections.singletonList(original),original,result,true).isEmpty());
        assertTrue(PlaybackRecovery.replace(Collections.singletonList(trial),trial,result,false).isEmpty());
        assertSame(fresh,PlaybackRecovery.replace(Collections.singletonList(trial),trial,result,true).get(0));
    }

    @Test public void onlySyntheticDnsIsSilentAndStillNeedsExplicitChoice() {
        List<PlaybackCandidate> list=Collections.singletonList(new PlaybackCandidate(original.url,PAGE,720,false));
        FarsiPlexPlayback.Result proxy=FarsiPlexVerifier.verify(list,
            (url,ms)->new MediaProbe.Result(false,NETWORK,0,"DNS",true,true), FarsiPlexPlayback.deadline());
        assertTrue(proxy.syntheticDns);
        assertEquals("",proxy.error);
        assertTrue(proxy.candidates.isEmpty());
        assertEquals(1,proxy.trials.size());
        FarsiPlexPlayback.Result timeout=FarsiPlexVerifier.verify(list,
            (url,ms)->new MediaProbe.Result(false,TIMEOUT,0,"",true), FarsiPlexPlayback.deadline());
        assertFalse(timeout.syntheticDns);
        assertFalse(timeout.error.isEmpty());
    }
}
