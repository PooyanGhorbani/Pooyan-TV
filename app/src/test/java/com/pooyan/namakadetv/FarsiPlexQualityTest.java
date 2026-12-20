package com.pooyan.namakadetv;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.net.SocketTimeoutException;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.Test;

public class FarsiPlexQualityTest {
    private static final String PAGE = "https://farsiplex.com/movie/example/";
    private static final String FRAME = "https://farsiplex.com/jwplayer/?source=https://cdn2.farsiland.com";
    private static final String MEDIA = "https://pl.farsiplex.buzz";

    private String path(int h) { return "/movies/1405/example." + h + ".new.mp4"; }
    private String frame(int h) { return FRAME + path(h) + "&id=17&type=mp4"; }
    private String file(int h) { return MEDIA + path(h) + "?md5=dummy%2Btest&n=1"; }
    private String frames() {
        StringBuilder html = new StringBuilder();
        for (int h : new int[]{480,720,1080}) html.append("<iframe src='")
                .append(frame(h).replace("&","&amp;")).append("'></iframe>");
        return html.toString();
    }
    private Document title() {
        return Jsoup.parse("<form id=watch-17 method=post action='/play/'><input name=id value=17></form>",PAGE);
    }
    private FarsiPlexPlayback.Reply reply(String url,String html) {
        return new FarsiPlexPlayback.Reply(200,url,null,html,Collections.emptyMap());
    }
    private FarsiPlexPlayback.Reply config(String url,int h) {
        return reply(url,"<script>var jw={\"file\":\""+file(h)+"\"};</script>");
    }
    private int height(String url) {
        for(int h:new int[]{480,720,1080}) if(url.startsWith(frame(h)+"&_="))return h;
        return -1;
    }

    @Test public void freshWrappersRetainAllThreeExactSignedUrls() {
        AtomicInteger calls=new AtomicInteger();
        FarsiPlexPlayback.Result result=FarsiPlexPlayback.resolveDetailed(title(),(url,post,id,cookies)->{
            calls.incrementAndGet();
            if(post)return reply(url,frames());
            assertTrue(url.matches(".*&_=\\d+$"));
            int h=height(url);assertTrue(h>0);return config(url,h);
        },u->true);
        assertEquals(4,calls.get());
        assertEquals(3,result.candidates.size());
        for(PlaybackCandidate c:result.candidates)assertEquals(file(c.height),c.url);
        List<PlaybackCandidate> menu=FarsiPlexQuality.menu(result.candidates,PAGE);
        assertEquals(1080,menu.get(0).height);assertEquals(480,menu.get(2).height);
    }
    @Test public void repeatingOneFileDoesNotInventResolutions() {
        FarsiPlexPlayback.Result result=FarsiPlexPlayback.resolveDetailed(title(),
                (url,post,id,cookies)->post?reply(url,frames()):config(url,720),u->true);
        assertEquals(1,result.candidates.size());assertEquals(720,result.candidates.get(0).height);
        assertTrue(FarsiPlexQuality.menu(result.candidates,PAGE).isEmpty());
    }
    @Test public void missingVariantKeepsOtherResolutions() {
        FarsiPlexPlayback.Result r=FarsiPlexPlayback.resolveDetailed(title(),(url,post,id,cookies)->{
            if(post)return reply(url,frames());
            if(height(url)==720)throw new SocketTimeoutException();
            return config(url,height(url));
        },u->true);
        assertEquals(2,r.candidates.size());
        assertEquals(480,r.candidates.get(0).height);assertEquals(1080,r.candidates.get(1).height);
    }
    @Test public void inactiveTrialOptionsAreOnlyExposedToExplicitSelection() {
        FarsiPlexPlayback.Result r=FarsiPlexPlayback.resolve(title(),
            (u,p,i,c)->p?reply(u,frames()):config(u,height(u)),
            (u,ms)->new MediaProbe.Result(false,SourceHealth.Failure.NETWORK,0,"DNS",true),
            FarsiPlexPlayback.deadline());
        assertTrue(r.media.isEmpty());assertTrue(r.candidates.isEmpty());
        assertEquals(3,FarsiPlexQuality.menu(r.trials,PAGE).size());
        for(PlaybackCandidate c:r.trials)assertFalse(c.verified);
    }
    @Test public void keepOnlyOneTitleAndOneCopyOfEachResolution() {
        LinkedHashSet<String> frames=new LinkedHashSet<>(Arrays.asList(frame(480),
                frame(480).replace("https://cdn2.", "https%3A%2F%2Fcdn2."),
                frame(720).replace("id=17","id=18"),frame(1080).replace("example.","other."),
                frame(720).replace("cdn2.farsiland.com","outside.example.org"),frame(1080)));
        List<FarsiPlexQuality> options=FarsiPlexQuality.offered(frames,"17");
        assertEquals(2,options.size());
        assertEquals(frame(480),options.get(0).frame);assertEquals(frame(1080),options.get(1).frame);
    }
    @Test public void neverRewritesAnOpaqueOrSignedRequest() {
        for(String url:new String[]{frame(480)+"&sig=private",frame(480).replace(".mp4&",".mp4%3Ftoken%3Ddemo&"),
                frame(720).replace("source=","opaque="),frame(1080).replace("example.","../example."),
                frame(480).replace("type=mp4","id=17")}){
            FarsiPlexQuality f=FarsiPlexQuality.offered(Collections.singleton(url),"17").get(0);
            assertEquals(0,f.height);assertEquals(url,f.request(1234));
        }
    }
    @Test public void episodeNumbersAreNotOtherRenditions() {
        String first=FRAME+"/series/fixture/01.480.mp4&id=17&type=mp4";
        String second=FRAME+"/series/fixture/02.720.mp4&id=17&type=mp4";
        String high=FRAME+"/series/fixture/01.1080.mp4&id=17&type=mp4";
        List<FarsiPlexQuality> group=FarsiPlexQuality.offered(new LinkedHashSet<>(Arrays.asList(first,second,high)),"17");
        assertEquals(2,group.size());assertEquals(high,group.get(1).frame);
    }
}
