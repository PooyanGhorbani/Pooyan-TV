package com.pooyan.namakadetv;

import static org.junit.Assert.*;

import android.app.AlertDialog;
import android.content.Intent;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ListView;
import androidx.test.core.app.ApplicationProvider;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;

/** Verification suite for Pooyan TV v0.9.10 Tazhib Gold theme and decluttered UI. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w960dp-h540dp-land-xhdpi")
public final class V0910TazhibGoldTest {

    private static Object field(Object target, String name) throws Exception {
        Field f = MainActivity.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }

    private static void call(Object target, String name, Class<?>[] types, Object... args) throws Exception {
        Method m = MainActivity.class.getDeclaredMethod(name, types);
        m.setAccessible(true);
        m.invoke(target, args);
        ShadowLooper.idleMainLooper(60, TimeUnit.MILLISECONDS);
    }

    @Test public void tazhibGoldPaletteAndVersionUpgradeAreConsistent() {
        assertEquals("0.9.11", BuildConfig.VERSION_NAME);
        assertEquals(66, BuildConfig.VERSION_CODE);
        assertTrue(UpdatePolicy.newer("v0.9.10", "0.9.9"));
        assertFalse(UpdatePolicy.newer("v0.9.9", "0.9.10"));
        assertEquals(0xFF0E0B09, TvUi.BG);
        assertEquals(0xFFE0B04F, TvUi.ACCENT);
        assertEquals(TvUi.FOCUS_RING, TvUi.ringColorFor(TvUi.SURFACE));
        assertEquals(android.graphics.Color.WHITE, TvUi.ringColorFor(TvUi.ACCENT));
    }

    @Test public void settingsAreConsolidatedIntoFourNonRedundantCategories() {
        String[] categories = SettingsDialogs.categoryLabels();
        assertEquals(4, categories.length);
        assertEquals("پروفایل و ظاهر", categories[0]);
        assertEquals("پخش و تاریخچه", categories[1]);
        assertEquals("آپدیت و پشتیبان", categories[2]);
        assertEquals("ابزارهای پیشرفته", categories[3]);
    }

    @Test public void homeIsDeclutteredAndSurpriseLivesInSearch() throws Exception {
        new ProfileStore(ApplicationProvider.getApplicationContext()).picker(false);
        Intent offline = new Intent(ApplicationProvider.getApplicationContext(), MainActivity.class)
                .putExtra(MainActivity.EXTRA_OFFLINE_UI_TEST, true);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, offline).setup();
        MainActivity activity = controller.get();
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);

        View decor = activity.getWindow().getDecorView();
        assertNull("Floating surprise button must not clutter Home", decor.findViewWithTag("امشب چی ببینم؟"));
        LinearLayout continueSlot = (LinearLayout) field(activity, "continueSlot");
        assertEquals(View.GONE, continueSlot.getVisibility());
        LinearLayout nav = (LinearLayout) field(activity, "navigationBar");
        assertEquals(7, nav.getChildCount() - 4);

        call(activity, "search", new Class[]{String.class}, "آزمون");
        View surpriseInSearch = activity.getWindow().getDecorView().findViewWithTag("search-surprise");
        assertNotNull("Surprise button must be available in Search", surpriseInSearch);
        assertTrue(surpriseInSearch.isFocusable());

        controller.stop().destroy();
    }

    @Test public void detailScreenUsesCleanThreeButtonRowWithUnifiedMoreMenuAndCleanBack() throws Exception {
        new ProfileStore(ApplicationProvider.getApplicationContext()).picker(false);
        Intent offline = new Intent(ApplicationProvider.getApplicationContext(), MainActivity.class)
                .putExtra(MainActivity.EXTRA_OFFLINE_UI_TEST, true);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, offline).setup();
        MainActivity activity = controller.get();
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);

        assertEquals("home", field(activity, "screen"));
        FarsiPlexTitle movie = new FarsiPlexTitle("https://farsiplex.com/movie/tazhib-demo/", "movie", "فیلم تذهیب");
        movie.trailerUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ";
        movie.trialStreams.add(new PlaybackCandidate("https://pl.farsiplex.buzz/movies/demo.720.mp4?md5=test", movie.url, 720, false));
        call(activity, "detail", new Class[]{FarsiPlexTitle.class}, movie);

        View decor = activity.getWindow().getDecorView();
        assertNotNull(decor.findViewWithTag("detail-primary"));
        assertNotNull(decor.findViewWithTag("detail-favorite"));
        View more = decor.findViewWithTag("detail-more");
        assertNotNull(more);
        assertNull(decor.findViewWithTag("detail-back"));
        assertNull(decor.findViewWithTag("detail-alternative"));
        assertNull(decor.findViewWithTag("detail-manual"));

        assertTrue(more.performClick());
        ShadowLooper.idleMainLooper(40, TimeUnit.MILLISECONDS);
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);
        ListView list = dialog.getListView();
        assertTrue("More menu should offer unified options", list.getCount() >= 6);
        boolean foundManual = false, foundAi = false, foundTrailer = false;
        for (int i = 0; i < list.getCount(); i++) {
            String item = String.valueOf(list.getItemAtPosition(i));
            if (item.contains("افزودن لینک مجاز")) foundManual = true;
            if (item.contains("منبع جایگزین")) foundAi = true;
            if (item.contains("تریلر")) foundTrailer = true;
        }
        assertTrue(foundManual);
        assertTrue(foundAi);
        assertTrue(foundTrailer);
        dialog.dismiss();

        assertTrue(more.requestFocus());
        long t = 20_000L;
        assertTrue(activity.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, 0)));
        ShadowLooper.idleMainLooper(40, TimeUnit.MILLISECONDS);
        LinearLayout nav = (LinearLayout) field(activity, "navigationBar");
        View focused = activity.getWindow().getDecorView().findFocus();
        assertNotNull(focused);
        assertSame(nav, focused.getParent());

        call(activity, "backToList", new Class[0]);
        assertEquals("home", field(activity, "screen"));
        assertNotNull(activity.getWindow().getDecorView().findViewWithTag("ultimate-shell"));

        controller.stop().destroy();
    }
}
