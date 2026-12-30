package com.pooyan.namakadetv;
import org.jsoup.Jsoup;
import org.junit.Test;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class FarsiLandCatalogTest {
    @Test public void actualCategoryPathsAndPagination(){
        assertEquals("https://farsiland.com/iran-movie-2025/",FarsiLandCatalog.lists("movie",1).get(0));
        assertEquals("https://farsiland.com/old-iranian-movies/page/2/",FarsiLandCatalog.lists("movie",2).get(1));
        assertEquals("https://farsiland.com/series-26/",FarsiLandCatalog.lists("series",1).get(0));
        assertEquals("series",FarsiLandCatalog.kind("https://farsiland.com/tvshows/dorehami-yt/"));
        assertTrue(FarsiLandCatalog.lists("movie",11).isEmpty());
    }
    @Test public void rejectsOpaqueRedirectsAndUntrustedHosts(){
        assertFalse(FarsiLandCatalog.catalogRequest("https://farsiland.buzz/redirect.php?id=opaque"));
        assertFalse(FarsiLandCatalog.catalogRequest("https://farsiplex.com/episode/?id=opaque"));
        assertFalse(FarsiLandCatalog.catalogRequest("https://farsiland.com/wp-login.php"));
        assertEquals("",FarsiLandCatalog.kind("https://farsiland.com.evil.example/movies/demo/"));
        assertEquals("",FarsiLandCatalog.kind("https://farsiland.com/movies/demo/?token=private"));
        assertEquals("",FarsiLandCatalog.kind("http://farsiland.com/movies/demo/"));
    }
    @Test public void parsesPublicCardsAndDeduplicatesSamePage(){
        String base="https://farsiland.com/old-iranian-movies/";
        String html="<article id='post-1' data-year='2019'><a href='/movies/6-5-per-meter/'><img alt='Metri Shesh O Nim' src='/wp-content/uploads/poster.jpg'></a>"+
            "<h3><a href='/movies/6-5-per-meter/'>Metri Shesh O Nim</a></h3></article>"+
            "<a href='https://evil.example/movies/test/'>Bad</a><a href='/tvshows/demo/'>Series</a>";
        List<FarsiPlexTitle> rows=FarsiLandCatalog.listing(Jsoup.parse(html,base),"movie");
        assertEquals(1,rows.size());assertEquals("Metri Shesh O Nim",rows.get(0).name);
        assertEquals("2019",rows.get(0).year);assertEquals("https://farsiland.com/wp-content/uploads/poster.jpg",rows.get(0).poster);
        assertTrue(rows.get(0).publicStream.isEmpty());
    }
    @Test public void matchesOnlyUniqueVerifiedIdentity(){
        FarsiPlexTitle fl=new FarsiPlexTitle("https://farsiland.com/movies/demo/","movie","Demo");fl.year="2019";
        FarsiPlexTitle fp=new FarsiPlexTitle("https://farsiplex.com/movie/demo/","movie","Demo");fp.year="2019";
        FarsiPlexTitle wrong=new FarsiPlexTitle("https://farsiplex.com/movie/demo-remake/","movie","Demo");wrong.year="2024";
        assertSame(fp,FarsiLandCatalog.uniqueMatch(fl,Arrays.asList(wrong,fp)));
        assertNull(FarsiLandCatalog.uniqueMatch(fl,Arrays.asList(wrong)));
        FarsiPlexTitle other=new FarsiPlexTitle("https://farsiplex.com/movie/other/","movie","Demo");other.year="2019";
        assertNull(FarsiLandCatalog.uniqueMatch(fl,Arrays.asList(fp,other)));
        fl.year="";assertNull(FarsiLandCatalog.uniqueMatch(fl,Arrays.asList(fp)));
    }
}
