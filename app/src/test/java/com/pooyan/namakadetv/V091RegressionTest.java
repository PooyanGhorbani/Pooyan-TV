package com.pooyan.namakadetv;
import android.content.Context;
import androidx.test.core.app.ApplicationProvider;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.json.JSONObject;
import org.json.JSONArray;
import java.util.ArrayList;
import java.util.Arrays;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class V091RegressionTest {
    private Context context(){return ApplicationProvider.getApplicationContext();}
    @Test public void metadataUsesPublishedYearAndKeepsUnknownYearDistinct(){
        String page="https://namakadeh.com/movies";
        FarsiPlexTitle parsed=NamakadeCatalog.listing("<article class='item' data-year='2020' data-imdb-id='tt1234567'><a href='/movies/example'><h3>Example</h3></a><span class='genre'>Comedy</span></article>",page,"movie").get(0);
        assertEquals("2020",parsed.year);assertEquals("tt1234567",parsed.stableId);assertEquals("Comedy",parsed.genre);
        FarsiPlexTitle other=new FarsiPlexTitle("https://farsiplex.com/movie/example/","movie","Example");
        assertFalse(UltimateIdentity.sameTitle(parsed,other));other.year="2020";assertTrue(UltimateIdentity.sameTitle(parsed,other));
    }
    @Test public void seasonNumberComesFromEpisodeContainer(){
        String html="<div class='displayseason' seasonno='1' style='display:block'><ul><li><a href='/series/show/episodes/one'>One</a><div id='divEpiNo1'>1</div></li></ul></div>"
            +"<div class='displayseason' seasonno='2' style='display:block'><ul><li><a href='/series/show/episodes/two'>Two</a><div id='divEpiNo2'>1</div></li></ul></div>";
        FarsiPlexTitle series=NamakadeCatalog.details(html,"https://namakadeh.com/serieses/show","series");
        assertEquals(2,series.episodes.size());assertEquals(1,series.episodes.get(0).season);assertEquals(2,series.episodes.get(1).season);
    }
    @Test public void progressAndForgettingRespectSelectedThreshold(){
        Context c=context();LibraryStore lib=new LibraryStore(c);UltimateProgressStore progress=new UltimateProgressStore(c);
        String page="https://farsiplex.com/movie/example/",media="https://cdn.example.org/example.mp4";
        FarsiPlexTitle title=new FarsiPlexTitle(page,"movie","Example");String key=UltimateIdentity.contentKey(title);
        lib.completion(90);long position=920000,duration=1000000;lib.savePlayback(title.name,media,page,position,duration);progress.saveForPage(key,page,position,duration,lib.isComplete(position,duration));
        assertTrue(lib.resumeList().isEmpty());assertTrue(progress.get(key).complete);
        lib.forget(page,media);progress.forgetPage(page);
        assertTrue(lib.forgotten(page,media));assertNull(progress.get(key));assertTrue(lib.completed().isEmpty());
        lib.completion(99);lib.savePlayback(title.name,media,page,980000,duration);assertFalse(lib.isComplete(980000,duration));assertFalse(lib.forgotten(page,media));
    }
    @Test public void savedTitleAndPersonalLinkBelongToTheirProfile()throws Exception{
        Context c=context();ProfileStore registry=new ProfileStore(c);
        FarsiPlexTitle title=new FarsiPlexTitle("https://farsiplex.com/movie/example/","movie","Example");
        new SavedTitleStore(c).remember(title);new UltimateWatchlist(c).mark("later",title,true);
        assertTrue(new UltimateWatchlist(c).marked("later",title));assertEquals(title.url,new SavedTitleStore(c).all().get(0).url);
        assertTrue(new LocalStreams(c).put("test","Example","https://cdn.example.org/test.mp4"));
        String first=registry.active();assertTrue(registry.edit(null,"Guest",1));JSONArray a=registry.list();
        registry.select(a.getJSONObject(a.length()-1).getString("id"));
        assertTrue(new SavedTitleStore(c).all().isEmpty());assertNull(new LocalStreams(c).get("test"));
        registry.select(first);assertNotNull(new LocalStreams(c).get("test"));
    }
    @Test public void allSixteenSourcesAndEpisodeAlternatesSurviveSerialization(){
        ArrayList<PlaybackCandidate> items=new ArrayList<>();
        for(int i=0;i<16;i++)items.add(new PlaybackCandidate("https://cdn.example.org/"+i+".mp4","https://farsiplex.com/movie/one/",720,false));
        assertEquals(16,CandidateCodec.decode(CandidateCodec.encode(items)).size());
        FarsiPlexTitle ep=new FarsiPlexTitle("https://farsiplex.com/episode/one/","episode","One");ep.season=1;ep.episode=1;
        FarsiPlexTitle alt=new FarsiPlexTitle("https://namakadeh.com/series/one/episodes/one","episode","One");alt.season=1;alt.episode=1;ep.alternatePages.add(alt);
        assertEquals(alt.url,EpisodeOrder.decode(EpisodeOrder.encode(Arrays.asList(ep))).get(0).alternatePages.get(0).url);
        String manifest="https://addon.example.org/manifest.json";FarsiPlexTitle addon=new FarsiPlexTitle(AddonEndpointPolicy.episodeUrl(manifest,"tt1234567:1:1"),"episode","One");addon.season=1;addon.episode=1;
        assertEquals(1,EpisodeOrder.decode(EpisodeOrder.encode(Arrays.asList(addon)),manifest).size());
    }
    @Test public void malformedFamilyBackupDoesNotCreateProfiles()throws Exception{
        Context c=context();JSONObject good=new JSONObject(FamilyBackup.exportAll(c));JSONArray profiles=good.getJSONArray("profiles");
        JSONObject broken=new JSONObject(profiles.getJSONObject(0).toString());broken.remove("settings");profiles.put(broken);
        try{FamilyBackup.importAll(c,good.toString());fail("missing settings");}catch(Exception expected){}
        assertEquals(1,new ProfileStore(c).list().length());
    }
}
