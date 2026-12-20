package com.pooyan.namakadetv;

import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.Assume;
import org.junit.Test;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Opt-in public player integration diagnostic. Report shape and status only, never URLs or cookies. */
public class LivePlayerShapeTest {
    @Test public void samplePublicPlayer() {
        Assume.assumeTrue("1".equals(System.getenv("POOYAN_PLAYER_CHECK")));
        sample("episode","https://farsiplex.com/episode/meymoone-mast-ep01/");
        try {
            String url=FarsiPlexUrlPolicy.publicList("movie",1);
            Document list=Jsoup.connect(url).followRedirects(false).maxBodySize(1800000).timeout(10000).get();
            List<FarsiPlexTitle> movies=FarsiPlexParser.listing(list.outerHtml(),url,"movie");
            if(!movies.isEmpty())sample("movie",movies.get(0).url);
        } catch(Exception e){System.out.println("catalog "+e.getClass().getSimpleName());}
    }
    private void sample(String kind,String page){
        try {
            Connection.Response catalog=Jsoup.connect(page).userAgent("PooyanTV/0.4 (Android TV; public catalog client)")
                    .maxBodySize(1800000).timeout(11000).followRedirects(false).ignoreHttpErrors(true).execute();
            System.out.println(kind+" catalog="+catalog.statusCode()+" cookies="+catalog.cookies().size());
            if(catalog.statusCode()!=200)return;
            Document doc=catalog.parse();
            FarsiPlexPlayback.Result result=FarsiPlexPlayback.resolveDetailed(doc,(url,post,id,cookies)->{
                Connection c=Jsoup.connect(url).cookies(cookies).followRedirects(false)
                        .ignoreHttpErrors(true).timeout(9000).maxBodySize(1000000);
                if(post)c.data("id",id).method(Connection.Method.POST);
                Connection.Response r=c.execute();
                String html=r.body();
                Document d=Jsoup.parse(html,url);
                String s=html.toLowerCase(Locale.ROOT);
                System.out.println("player http="+r.statusCode()+" len="+html.length()+" cookies="+r.cookies().size()
                    +" frames="+d.select("iframe[src]").size()+" lazy="+d.select("iframe[data-src]").size()
                    +" video="+d.select("video").size()+" jw="+Pattern.compile("var\\s+jw\\s*=\\s*\\{").matcher(html).find()
                    +" setup="+s.contains(".setup(")+" sources="+s.contains("sources")+" cdn="+s.contains("pl.farsiplex.buzz")
                    +" mp4="+s.contains(".mp4")+" noId="+s.contains("no_post_id"));
                return new FarsiPlexPlayback.Reply(r.statusCode(),url,r.header("Location"),html,r.cookies());
            },media->{
                MediaProbe.Result probe=MediaProbe.inspect(media);
                System.out.println("range valid="+probe.valid+" failure="+probe.failure);
                return probe.valid;
            });
            System.out.println(kind+" candidates="+result.candidates.size()+" "+result.error);
        } catch(Exception e){System.out.println(kind+" "+e.getClass().getSimpleName());}
    }
}
