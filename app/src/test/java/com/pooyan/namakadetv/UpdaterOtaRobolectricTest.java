package com.pooyan.namakadetv;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import androidx.test.core.app.ApplicationProvider;
import java.io.File;
import java.lang.reflect.Field;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

/** Robolectric lifecycle tests for UpdaterActivity OTA caching and pendingInstall state restoration. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public final class UpdaterOtaRobolectricTest {

    @Test public void cachedNotifiedReleaseIsPackageScopedAndConsumedOnce() {
        UpdaterActivity.Release r = new UpdaterActivity.Release();
        r.tag = "v0.10.0";
        r.name = "Pooyan-TV-v0.10.0-preview.apk";
        r.url = "https://github.com/PooyanGhorbani/Pooyan-TV/releases/download/v0.10.0/" + r.name;
        r.sha = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

        UpdaterActivity.cacheNotifiedRelease("com.pooyan.namakadetv.dev083catalog", r);
        assertNull(UpdaterActivity.consumeNotifiedRelease("com.pooyan.namakadetv.other"));
        UpdaterActivity.Release consumed = UpdaterActivity.consumeNotifiedRelease("com.pooyan.namakadetv.dev083catalog");
        assertSame(r, consumed);
        assertNull(UpdaterActivity.consumeNotifiedRelease("com.pooyan.namakadetv.dev083catalog"));
    }

    @Test public void pendingInstallStateSurvivesActivityRecreation() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        File updatesDir = new File(context.getCacheDir(), "updates");
        assertTrue(updatesDir.exists() || updatesDir.mkdirs());
        File apk = new File(updatesDir, "pooyan-verified.apk");
        assertTrue(apk.exists() || apk.createNewFile());

        try {
            ActivityController<UpdaterActivity> first = Robolectric.buildActivity(UpdaterActivity.class).create();
            UpdaterActivity a = first.get();
            Field pendingField = UpdaterActivity.class.getDeclaredField("pendingInstall");
            pendingField.setAccessible(true);
            pendingField.set(a, apk);

            Bundle saved = new Bundle();
            first.saveInstanceState(saved);
            first.destroy();

            ActivityController<UpdaterActivity> recreated = Robolectric.buildActivity(UpdaterActivity.class, new Intent(context, UpdaterActivity.class))
                    .create(saved);
            File restored = (File) pendingField.get(recreated.get());
            assertNotNull("pendingInstall must be restored across recreation", restored);
            assertEquals(apk.getAbsolutePath(), restored.getAbsolutePath());
            recreated.destroy();
        } finally {
            apk.delete();
        }
    }
}
