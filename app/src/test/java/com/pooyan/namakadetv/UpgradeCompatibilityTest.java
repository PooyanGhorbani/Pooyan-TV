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

/** v0.9.3 keeps the 0.9.2 preview ID and data format. In-place upgrades require a matching key. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class UpgradeCompatibilityTest {
    @Test public void applicationIdAndVersionLineAreUnchangedAndIncreasing() {
        assertTrue("debug keeps the preview package id", BuildConfig.APPLICATION_ID.equals("com.pooyan.namakadetv.dev083catalog"));
        assertEquals("0.9.3", BuildConfig.VERSION_NAME);
        assertTrue("versionCode must exceed v0.9.2 (57)", BuildConfig.VERSION_CODE > 57);
        assertTrue(UpdatePolicy.newer("v0.9.0", "0.8.9"));
        assertFalse(UpdatePolicy.newer("v0.8.9", "0.9.0"));
        assertTrue(UpdatePolicy.validAsset(
            "https://github.com/PooyanGhorbani/Pooyan-TV/releases/download/v0.9.0/Pooyan-TV-v0.9.0-preview.apk", "v0.9.0", "Pooyan-TV-v0.9.0-preview.apk"));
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
