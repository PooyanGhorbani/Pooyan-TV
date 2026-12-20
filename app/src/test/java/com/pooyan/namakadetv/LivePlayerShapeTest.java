package com.pooyan.namakadetv;

import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.junit.Assume;
import org.junit.Test;

/** Optional network diagnostic. Do not print URLs, exception messages, HTML, or cookies. */
public class LivePlayerShapeTest {
    @Test public void samplePublicPlayer() {
        Assume.assumeTrue("1".equals(System.getenv("POOYAN_PLAYER_CHECK")));
        sample("episode","https://farsiplex.com/episode/meymoone-mast-ep01/");
        sample("movie","https://farsiplex.com/movie/khaneye-arousak/");
    }

    private void sample(String kind, String page) {
        try {
            long deadline=FarsiPlexPlayback.deadline();
            Connection session=Jsoup.newSession();
            Connection.Response catalog=session.newRequest().url(page).userAgent(FarsiPlexPlayback.CLIENT)
                    .maxBodySize(1800000).timeout(11000).followRedirects(false).ignoreHttpErrors(true).execute();
            System.out.println(kind+" catalog="+catalog.statusCode());
            if(catalog.statusCode()!=200)return;
            FarsiPlexPlayback.Result result=FarsiPlexPlayback.resolveDetailed(catalog.parse(),session,deadline);
            StringBuilder heights=new StringBuilder();
            for(PlaybackCandidate c:result.candidates)heights.append(c.height).append("p ");
            System.out.println(kind+" verified="+result.candidates.size()+" quality="+heights
                    +"trial="+result.trials.size()+" "+result.error);
        } catch(Exception e) { System.out.println(kind+" "+e.getClass().getSimpleName()); }
    }
}
