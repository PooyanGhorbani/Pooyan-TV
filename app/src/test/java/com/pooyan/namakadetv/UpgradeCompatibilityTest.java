package com.pooyan.namakadetv;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import androidx.test.core.app.ApplicationProvider;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The debug variant keeps the previous debug ID and data format. In-place upgrades require a matching key. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class UpgradeCompatibilityTest {
    @Test public void applicationIdAndVersionLineAreUnchangedAndIncreasing() {
        assertTrue("debug keeps the preview package id", BuildConfig.APPLICATION_ID.equals("com.pooyan.namakadetv.dev083catalog"));
        assertEquals("0.9.11", BuildConfig.VERSION_NAME);
        assertTrue("versionCode must exceed v0.9.10 (65)", BuildConfig.VERSION_CODE > 65);
        assertTrue(UpdatePolicy.newer("v0.9.0", "0.8.9"));
        assertFalse(UpdatePolicy.newer("v0.8.9", "0.9.0"));
        assertTrue(UpdatePolicy.validAsset(
            "https://github.com/PooyanGhorbani/Pooyan-TV/releases/download/v0.9.0/Pooyan-TV-v0.9.0-preview.apk", "v0.9.0", "Pooyan-TV-v0.9.0-preview.apk"));
    }

    @Test public void playbackHistoryRetainsTitleAndPositionWithoutTemporaryLink() {
        Context context = ApplicationProvider.getApplicationContext();
        LibraryStore lib = new LibraryStore(context);
        String page="https://farsiplex.com/movie/fixture/";
        String url="https://pl.farsiplex.buzz/movies/fixture.720.mp4?md5=fixture";
        lib.savePlayback("Fixture", url, page, 123000L, 900000L);
        assertEquals(page,lib.resumeList().get(0).url);
        assertEquals(page,lib.watched().get(0).url);
        assertEquals(123000L,lib.getResumePosition(url+"2",page));
    }

    @Test public void malformedProfileDoesNotHideTheRemainingUser() {
        Context c=ApplicationProvider.getApplicationContext();
        SharedPreferences prefs=c.getSharedPreferences("family_profiles",0);
        prefs.edit().putString("profiles","[null,1,{}, {'id':'guest','name':'Guest'}]")
             .putString("active","missing").commit();
        ProfileStore profiles=new ProfileStore(c);
        assertEquals("guest",profiles.active());
        assertEquals(1,profiles.list().length());
        assertFalse(profiles.delete("guest"));
        assertTrue(profiles.edit("guest","Guest",1));
    }

    @Test public void startupKeepsProfilesHistoryFavoritesPinAndSettings() throws Exception {
        Context c = ApplicationProvider.getApplicationContext();
        // State as written by an older version
        ProfileStore profiles = new ProfileStore(c);
        assertTrue(profiles.edit(null, "Guest", 2));
        String active = profiles.active();
        SharedPreferences prefs = ProfileStore.data(c, "pooyan_farsiplex_v04");
        prefs.edit().putString("ai_worker_origin", "https://worker.example.org").putString("custom_marker", "kept").commit();
        assertTrue(ParentalPin.set(c, "2468"));
        LibraryStore library = new LibraryStore(c);
        library.addBookmark("A", "https://farsiplex.com/movie/a/");
        int profileCount = profiles.list().length();

        Intent offline = new Intent(c, MainActivity.class).putExtra(MainActivity.EXTRA_OFFLINE_UI_TEST, true);
        MainActivity a = Robolectric.buildActivity(MainActivity.class, offline).setup().get();
        org.robolectric.shadows.ShadowLooper.idleMainLooper(300, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertFalse(a.isFinishing());

        assertEquals(profileCount, new ProfileStore(c).list().length());
        assertEquals(active, new ProfileStore(c).active());
        assertEquals("kept", ProfileStore.data(c, "pooyan_farsiplex_v04").getString("custom_marker", ""));
        assertEquals("https://worker.example.org", ProfileStore.data(c, "pooyan_farsiplex_v04").getString("ai_worker_origin", ""));
        assertTrue(ParentalPin.verify(c, "2468"));
        assertTrue(new LibraryStore(c).hasBookmark("https://farsiplex.com/movie/a/"));
    }
}
