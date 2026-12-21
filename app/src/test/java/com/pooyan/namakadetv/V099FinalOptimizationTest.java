package com.pooyan.namakadetv;

import static org.junit.Assert.*;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.After;
import org.junit.Test;

/** Regression suite for Pooyan TV 0.9.9 Final Optimization (pure JVM). */
public final class V099FinalOptimizationTest {
    @After public void restoreDns() { NetworkGuard.setResolver(null); }

    @Test public void negativeHexIpv4AndSignedIpv6LiteralsAreRejected() {
        for (String bad : new String[]{"0x-1", "0x-7f.0.0.1", "0x+1.0.0.1", "[-1::1]", "[+1::1]", "[1:-2::1]"}) {
            assertFalse(bad, NetworkAddressPolicy.isPublicHost(bad));
        }
        assertTrue(NetworkAddressPolicy.isPublicHost("0x08080808"));
        assertTrue(NetworkAddressPolicy.isPublicHost("[2606:4700:4700::1111]"));
    }

    @Test public void networkGuardNormalizesTrailingDotsAndWhitespaceLiterals() throws Exception {
        NetworkGuard.setResolver(h -> { throw new AssertionError("DNS must not be queried for literal: " + h); });
        NetworkGuard.requirePublicHost(" 8.8.8.8. ");
        NetworkGuard.requirePublicHost(" [2606:4700:4700::1111] ");
        try {
            NetworkGuard.requirePublicHost(" 127.0.0.1. ");
            fail("private literal with trailing dot must be blocked");
        } catch (SecurityException expected) { /* ok */ }
    }

    @Test public void movielandPosterAcceptsUppercaseHostAndExtensionAndPreservesNonNullMetadata() {
        assertTrue(ImageUrlPolicy.allowed("https://IMAGE.MOVIELAND.AF/images/2026/Cover_01.JPG"));
        assertTrue(ImageUrlPolicy.allowed("https://cdn1.movieland.af/images/2025/poster.WEBP"));
        String data = "6:[{\"item\":{\"__typename\":\"MoviesEntity\",\"description\":null,\"release_year\":null}}]";
        FarsiPlexTitle seed = new FarsiPlexTitle(MovielandCatalog.BASE + "/movies/example", "movie", "Example");
        seed.year = "2024";
        FarsiPlexTitle parsed = MovielandCatalog.details(Jsoup.parse(
                "<meta property='og:image' content='https://IMAGE.MOVIELAND.AF/images/2024/Poster.JPG'>"
                + "<div itemprop='description'>Original summary</div>"
                + "<script>self.__next_f.push([1," + JSONObject.quote(data) + "])</script>"), seed);
        assertEquals("Original summary", parsed.description);
        assertEquals("2024", parsed.year);
        assertEquals("https://image.movieland.af/images/2024/Poster.JPG", parsed.poster);
    }

    @Test public void mediaProbeAcceptsUtf8BomHlsManifest() throws Exception {
        NetworkGuard.setResolver(h -> new InetAddress[]{InetAddress.getByAddress(new byte[]{93, 1, 0, 24})});
        String m3u8Url = "https://cdn.example.org/stream/index.m3u8";
        byte[] bomPlaylist = "\uFEFF#EXTM3U\n#EXT-X-VERSION:3\n".getBytes(StandardCharsets.UTF_8);
        HttpURLConnection fake = new HttpURLConnection(new URL(m3u8Url)) {
            public void disconnect() {}
            public boolean usingProxy() { return false; }
            public void connect() {}
            public int getResponseCode() { return 200; }
            public InputStream getInputStream() { return new ByteArrayInputStream(bomPlaylist); }
        };
        assertTrue(MediaProbe.inspect(m3u8Url, false, 2000, u -> fake).valid);
        assertFalse(MediaProbe.providerMp4("https://pl.farsiplex.buzz"));
    }

    @Test public void jwConfigParserSkipsJsCommentsContainingBracesAndQuotes() {
        Document page = Jsoup.parse(
                "<form id='watch-19' action='/play/' method='post'><input name='id' value='19'></form>",
                "https://farsiplex.com/movie/comment-test/");
        String media = "https://pl.farsiplex.buzz/movies/1405/sample.720.mp4?md5=fixture";
        String html = "<script>var jw={\"file\":\"" + media + "\"}; /* } 'unterminated comment */ // } \"comment\n</script>";
        FarsiPlexPlayback.Result r = FarsiPlexPlayback.resolveDetailed(page,
                (u, p, id, cookies) -> new FarsiPlexPlayback.Reply(200, u, null, html, Collections.emptyMap()),
                url -> url.equals(media));
        assertEquals(media, r.media);
        assertEquals(1, r.candidates.size());
    }

    @Test public void opaqueFrameUrlsWithoutPathDoNotThrow() {
        List<FarsiPlexQuality> offered = FarsiPlexQuality.offered(Collections.singleton("mailto:test@example.com"), "17");
        assertEquals(1, offered.size());
        assertEquals(0, offered.get(0).height);
    }

    @Test public void catalogMetadataDoesNotOverwriteExistingValuesWithEmptyOrZero() {
        FarsiPlexTitle title = new FarsiPlexTitle("https://farsiplex.com/episode/ep-02/", "episode", "Ep 2");
        title.rating = "8.1";
        title.stableId = "tt1234567";
        title.ageRating = "PG";
        title.season = 2;
        title.episode = 5;
        CatalogMetadata.details(title, new PublicTitleMetadata.Details());
        assertEquals("8.1", title.rating);
        assertEquals("tt1234567", title.stableId);
        assertEquals("PG", title.ageRating);

        FarsiPlexTitle seedWithoutNumbers = new FarsiPlexTitle(title.url, "episode", "Ep 2");
        CatalogMetadata.inherit(title, seedWithoutNumbers);
        assertEquals(2, title.season);
        assertEquals(5, title.episode);
    }

    @Test public void stremioEmptyDirectorArrayProducesEmptyString() throws Exception {
        String manifest = "https://test.example.org/manifest.json";
        JSONObject payload = new JSONObject("{\"metas\":[{\"id\":\"tt1234567\",\"type\":\"movie\",\"name\":\"Demo\",\"director\":[]}]}");
        List<FarsiPlexTitle> items = StremioAddonRepository.metas(manifest, payload, "movie", 10);
        assertEquals(1, items.size());
        assertEquals("", items.get(0).director);
    }

    @Test public void libraryStoreCompleteFallsBackToPageAndIgnoresInvalidUrls() {
        LibraryStore store = new LibraryStore(LibraryStoreTest.memory());
        String page = "https://farsiplex.com/movie/done/";
        store.complete("Done Movie", "", page, 600000);
        assertEquals(1, store.completed().size());
        assertEquals(page, store.completed().get(0).url);

        store.complete("Bad", "", "javascript:alert(1)", 1000);
        assertEquals(1, store.completed().size());
    }

    @Test public void sourceHealthLabelsRecognizeActualCatalogAndMediaHosts() {
        assertEquals("FarsiPlex", SourceHealth.label("https://www.farsiplex.com/movie/a/"));
        assertEquals("FarsiPlex", SourceHealth.label("https://pl.farsiplex.buzz/movies/a.mp4"));
        assertEquals("Namakade", SourceHealth.label("https://namakadeh.com/movies/a"));
        assertEquals("Namakade", SourceHealth.label("https://namakade.com/series/a"));
        assertEquals("Namakade", SourceHealth.label("https://media.negahestan.com/video.mp4"));
    }

    @Test public void discoverySurpriseToleratesNullCatalogEntries() {
        FarsiPlexTitle item = new FarsiPlexTitle("https://example.org/a", "movie", "A");
        FarsiPlexTitle picked = DiscoveryPolicy.surprise(Arrays.asList(null, item, null), null, null, 7);
        assertSame(item, picked);
        assertNull(DiscoveryPolicy.surprise(Arrays.asList(null, null), null, null, 3));
    }

    @Test public void updaterSelectHandlesNullBodyAndSeparatesChannels() throws Exception {
        String sha = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        String base = "https://github.com/PooyanGhorbani/Pooyan-TV/releases/download/";
        org.json.JSONArray releases = new org.json.JSONArray("["
                + "{\"tag_name\":\"v0.10.0\",\"draft\":false,\"prerelease\":true,\"body\":null,\"assets\":["
                + "{\"name\":\"Pooyan-TV-v0.10.0-preview.apk\",\"browser_download_url\":\"" + base + "v0.10.0/Pooyan-TV-v0.10.0-preview.apk\",\"digest\":\"sha256:" + sha + "\"},"
                + "{\"name\":\"Pooyan-TV-v0.10.0-cinema.apk\",\"browser_download_url\":\"" + base + "v0.10.0/Pooyan-TV-v0.10.0-cinema.apk\",\"digest\":\"sha256:" + sha + "\"}"
                + "]},"
                + "{\"tag_name\":\"v0.10.1\",\"draft\":false,\"prerelease\":true,\"body\":\"Missing digest\",\"assets\":["
                + "{\"name\":\"Pooyan-TV-v0.10.1-preview.apk\",\"browser_download_url\":\"" + base + "v0.10.1/Pooyan-TV-v0.10.1-preview.apk\",\"digest\":null}"
                + "]}"
                + "]");
        UpdaterActivity.Release preview = UpdaterActivity.select(releases, "0.9.9", true, false);
        assertNotNull(preview);
        assertEquals("v0.10.0", preview.tag);
        assertEquals("", preview.notes);
        assertTrue(preview.name.endsWith("-preview.apk"));

        UpdaterActivity.Release cinema = UpdaterActivity.select(releases, "0.9.9", true, true);
        assertNotNull(cinema);
        assertEquals("v0.10.0", cinema.tag);
        assertTrue(cinema.name.endsWith("-cinema.apk"));

        assertNull(UpdaterActivity.select(releases, "0.9.9", false, false));
        assertNull(UpdaterActivity.select(null, "0.9.9", true, false));
    }

    @Test public void jsonNullMetadataFieldsNeverBecomeLiteralNull() throws Exception {
        String manifest = "https://test.example.org/manifest.json";
        JSONObject stremio = new JSONObject("{\"metas\":[{\"id\":\"tt1234567\",\"type\":\"movie\",\"name\":\"Demo\",\"description\":null,\"imdbRating\":null,\"rating\":\"7.5\",\"runtime\":null,\"country\":null,\"certification\":null}]}");
        List<FarsiPlexTitle> items = StremioAddonRepository.metas(manifest, stremio, "movie", 10);
        assertEquals(1, items.size());
        assertEquals("", items.get(0).description);
        assertEquals("7.5", items.get(0).rating);
        assertEquals("", items.get(0).runtime);
        assertEquals("", items.get(0).country);
        assertEquals("", items.get(0).ageRating);

        JSONObject archive = new JSONObject("{\"response\":{\"docs\":[{\"identifier\":\"film-1925\",\"title\":\"Open Film\",\"year\":\"1925\",\"description\":null,\"licenseurl\":\"https://creativecommons.org/publicdomain/mark/1.0/\"}]}}");
        List<FarsiPlexTitle> open = ArchiveMoviesRepository.catalog(archive, 10);
        assertEquals(1, open.size());
        assertEquals("", open.get(0).description);

        PublicTitleMetadata.Details ld = PublicTitleMetadata.from(Jsoup.parse(
                "<html><script type='application/ld+json'>{\"@type\":\"Movie\",\"contentRating\":null}</script></html>"));
        assertEquals("", ld.ageRating);
    }
}
