package com.pooyan.namakadetv;

import static org.junit.Assert.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.Test;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

public class PlayerDiscoveryTest {
    private static final String PAGE = "https://farsiplex.com/episode/test-01/";
    private static final String A = "https://pl.farsiplex.buzz/series/example/01.480.mp4?md5=fixture%2B1&part=1";
    private static final String B = "https://pl.farsiplex.buzz/movies/1405/sample.720.new.mp4?md5=fixture2";
    private Document title() {
        return Jsoup.parse("<form id=watch-7 action='/play/' method=post><input name=id value=7></form>", PAGE);
    }
    private FarsiPlexPlayback.Reply ok(String url, String html) {
        return new FarsiPlexPlayback.Reply(200, url, null, html, Collections.emptyMap());
    }
    private FarsiPlexPlayback.Result read(String html) {
        return FarsiPlexPlayback.resolveDetailed(title(), (u,p,i,c) -> ok(u, html), url -> true);
    }
    @Test public void setupReadsOnlySelectedItemAndDoesNotInspectTrackingFields() {
        String html = "<script>jwplayer('v').setup({\"playlist\":[{\"sources\":[{\"file\":\""
                + A.replace("/", "\\/") + "\"},{\"file\":\"" + A + "\"}]},{\"file\":\"" + B + "\"}]});</script>";
        FarsiPlexPlayback.Result r = read(html);
        assertEquals(A, r.media);
        assertEquals(1, r.candidates.size());
        assertEquals(480, r.candidates.get(0).height);
        assertEquals(PAGE, r.candidates.get(0).page);
        assertTrue(r.candidates.get(0).verified);
    }
    @Test public void lazyFrameAndMalformedUnrelatedFrameDontHideQualityOptions() {
        AtomicInteger calls = new AtomicInteger();
        FarsiPlexPlayback.Result r = FarsiPlexPlayback.resolveDetailed(title(), (u,p,i,c)->{
            calls.incrementAndGet();
            if (p) return ok(u,"<iframe src='%'></iframe><iframe src='about:blank' data-src='/jwplayer/?v=7&amp;a=1'></iframe>");
            assertEquals("https://farsiplex.com/jwplayer/?v=7&a=1", u);
            return ok(u, "<script>const jw={\"sources\":[{\"file\":\""+A+"\"},{\"file\":\""+B+"\"}],\"file\":\""+B+"\"};</script>");
        }, url -> true);
        assertEquals(2,calls.get());
        assertEquals(2,r.candidates.size());
        assertEquals(480,r.candidates.get(0).height);
        assertEquals(720,r.candidates.get(1).height);
    }
    @Test public void html5EscapingPreservesUrlAndLabel() {
        FarsiPlexPlayback.Result r = read("<video><source label='720p' src='"+B.replace("720.", "")
                +"&amp;q=test+one'></video>");
        assertEquals(B.replace("720.","")+"&q=test+one", r.media);
        assertEquals(720, r.candidates.get(0).height);
    }
    @Test public void invalidPlayerObjectDoesNotDiscardLaterConfig() {
        assertEquals(B, read("<script>var jw={bad};let jw={\"file\":\""+B+"\"};</script>").media);
    }
    @Test public void untrustedAndMismatchedLinksAreNotProbed() {
        for (String url:new String[]{A.replace("buzz","buzz.example.org"),A.replace("https:","http:"),
                A.replace("buzz","buzz:444"),A.replace("pl.","user@pl."),A.replace(".mp4",".html")}) {
            FarsiPlexPlayback.Result r=FarsiPlexPlayback.resolveDetailed(title(),
                (u,p,i,c)->ok(u,"<script>var jw={\"file\":\""+url+"\"};</script>"),
                candidate->{throw new AssertionError("unexpected probe");});
            assertTrue(r.media.isEmpty());assertTrue(r.trials.isEmpty());
            assertFalse(r.error.contains("fixture"));
        }
    }
    @Test public void wrongFrameRedirectIsRejected() {
        AtomicInteger calls=new AtomicInteger();
        FarsiPlexPlayback.Result r=FarsiPlexPlayback.resolveDetailed(title(),(u,p,i,c)->{
            calls.incrementAndGet();
            if(p)return ok(u,"<iframe src='/jwplayer/'></iframe>");
            return new FarsiPlexPlayback.Reply(302,u,"https://outside.test/jwplayer/","",Collections.emptyMap());
        },url->true);
        assertEquals(2,calls.get());assertTrue(r.media.isEmpty());assertTrue(r.trials.isEmpty());
    }
    @Test public void onceVerifiedSlowSecondaryCannotEraseSuccess() {
        String config = "<script>let jw={\"sources\":[{\"file\":\""+A+"\"},{\"file\":\""+B+"\"}]}</script>";
        FarsiPlexPlayback.Result r = FarsiPlexPlayback.resolve(title(),(u,p,i,c)->ok(u,config),
            (url,ms)->{
                if(A.equals(url))try {Thread.sleep(15000);}catch(InterruptedException stopped){Thread.currentThread().interrupt();}
                return new MediaProbe.Result(true,null);
            },System.nanoTime()+1_500_000_000L);
        assertEquals(B,r.media);
        assertEquals(1,r.candidates.size());
    }
    @Test public void accessErrorContainsCodeOnlyAndIsNeverAUserTrial() {
        for(int code:new int[]{401,402,403,404,410}) {
            FarsiPlexPlayback.Result r = FarsiPlexPlayback.resolve(title(),
                    (u,p,i,c)->ok(u,"<video src='"+B+"'></video>"),
                    (url,ms)->new MediaProbe.Result(false,SourceHealth.Failure.HTTP,code,""),FarsiPlexPlayback.deadline());
            assertTrue(r.error.contains(String.valueOf(code)));
            assertFalse(r.error.contains("fixture"));
            assertTrue(r.media.isEmpty());assertTrue(r.trials.isEmpty());
        }
    }
    @Test public void transientMediaFailureIsOnlyAnExplicitTrial() {
        FarsiPlexPlayback.Result r = FarsiPlexPlayback.resolve(title(),
                (u,p,i,c)->ok(u,"<video src='"+B+"'></video>"),
                (url,ms)->new MediaProbe.Result(false,SourceHealth.Failure.TIMEOUT,0,"",true),FarsiPlexPlayback.deadline());
        assertTrue(r.media.isEmpty());assertTrue(r.candidates.isEmpty());
        assertEquals(B,r.trials.get(0).url);assertFalse(r.trials.get(0).verified);
    }
}
