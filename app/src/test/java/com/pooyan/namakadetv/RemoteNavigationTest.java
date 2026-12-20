package com.pooyan.namakadetv;

import static org.junit.Assert.*;

import android.content.Intent;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/**
 * Drives the real MainActivity (offline fixture mode) with D-pad events and checks the side rail:
 * one item per press, no escape to posters/hero, long-press pacing, focus restore, compact/expanded.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w960dp-h540dp-land-xhdpi")
public class RemoteNavigationTest {
    private static final String[] ORDER = {"پروفایل‌ها", "خانه", "فیلم‌ها", "سریال‌ها", "فهرست من", "جست‌وجو", "تنظیمات"};
    private MainActivity activity;
    private long clock = 10_000;

    @Before public void launch() {
        Intent intent = new Intent(androidx.test.core.app.ApplicationProvider.getApplicationContext(), MainActivity.class)
                .putExtra(MainActivity.EXTRA_OFFLINE_UI_TEST, true);
        activity = Robolectric.buildActivity(MainActivity.class, intent).setup().get();
        idle(50);
        leaveTouchMode();
        try { call("home", new Class[0]); } catch (Exception e) { throw new AssertionError(e); }
    }

    /** A TV is never in touch mode; Robolectric starts in it, which would refuse D-pad focus. */
    private void leaveTouchMode() {
        try {
            View decor = activity.getWindow().getDecorView();
            Object viewRoot = View.class.getDeclaredMethod("getViewRootImpl").invoke(decor);
            Method m = Class.forName("android.view.ViewRootImpl").getDeclaredMethod("ensureTouchMode", boolean.class);
            m.setAccessible(true);
            m.invoke(viewRoot, false);
        } catch (Exception e) { throw new AssertionError("cannot leave touch mode", e); }
        assertFalse(activity.getWindow().getDecorView().isInTouchMode());
    }

    // ------------------------------------------------------------------ helpers
    private Object field(String name) throws Exception {
        Field f = MainActivity.class.getDeclaredField(name); f.setAccessible(true); return f.get(activity);
    }
    private void call(String name, Class<?>[] types, Object... args) throws Exception {
        Method m = MainActivity.class.getDeclaredMethod(name, types); m.setAccessible(true); m.invoke(activity, args);
        idle(50);
    }
    private LinearLayout nav() throws Exception { return (LinearLayout) field("navigationBar"); }
    private void idle(long ms) {
        ShadowLooper.idleMainLooper(ms, java.util.concurrent.TimeUnit.MILLISECONDS);
        layout();
        ShadowLooper.idleMainLooper(ms, java.util.concurrent.TimeUnit.MILLISECONDS);
    }
    /** Robolectric does not run Choreographer frames on its own; lay the window out explicitly. */
    private void layout() {
        View decor = activity.getWindow().getDecorView();
        int w = 1920, h = 1080;
        decor.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, w, h);
    }
    private View focused() { return activity.getWindow().getDecorView().findFocus(); }
    private String focusTag() { View f = focused(); return f == null ? null : String.valueOf(f.getTag()); }
    private boolean inRail() throws Exception {
        View f = focused(); if (f == null) return false;
        for (android.view.ViewParent p = f.getParent(); p != null; p = p.getParent()) if (p == nav()) return true;
        return false;
    }
    private boolean send(int code, int action, int repeat, long time) {
        return activity.dispatchKeyEvent(new KeyEvent(time, time, action, code, repeat));
    }
    /** A complete tap: DOWN then UP, 60 ms apart; returns the consumed flag of DOWN. */
    private boolean press(int code) {
        clock += 300;
        boolean consumed = send(code, KeyEvent.ACTION_DOWN, 0, clock);
        send(code, KeyEvent.ACTION_UP, 0, clock + 60);
        idle(20);
        return consumed;
    }
    private void goTo(String label) throws Exception {
        View v = nav().findViewWithTag("nav:" + label); assertNotNull(label, v); assertTrue(v.requestFocus()); idle(20);
    }

    // ------------------------------------------------------------------ tests
    @Test public void startsWithActiveItemFocusedAndRailExpanded() throws Exception {
        assertEquals("nav:خانه", focusTag());
        assertEquals(TvUi.dp(activity, 176), nav().getLayoutParams().width);
    }

    @Test public void downWalksEveryItemExactlyOneStepAtATime() throws Exception {
        goTo(ORDER[0]);
        for (int i = 1; i < ORDER.length; i++) {
            assertTrue(press(KeyEvent.KEYCODE_DPAD_DOWN));
            assertEquals("step " + i, "nav:" + ORDER[i], focusTag());
        }
        for (int extra = 0; extra < 3; extra++) {
            assertTrue("edge press is consumed", press(KeyEvent.KEYCODE_DPAD_DOWN));
            assertEquals("never wraps or leaves the rail", "nav:" + ORDER[ORDER.length - 1], focusTag());
        }
    }

    @Test public void upWalksBackAndStopsAtTheTop() throws Exception {
        goTo(ORDER[ORDER.length - 1]);
        for (int i = ORDER.length - 2; i >= 0; i--) {
            assertTrue(press(KeyEvent.KEYCODE_DPAD_UP));
            assertEquals("nav:" + ORDER[i], focusTag());
        }
        assertTrue(press(KeyEvent.KEYCODE_DPAD_UP));
        assertEquals("nav:" + ORDER[0], focusTag());
    }

    @Test public void repeatedPressesNeverSkipOrStick() throws Exception {
        goTo(ORDER[0]);
        for (int round = 0; round < 20; round++) {           // 20 round trips
            for (int i = 1; i < ORDER.length; i++) { press(KeyEvent.KEYCODE_DPAD_DOWN); assertEquals("nav:" + ORDER[i], focusTag()); }
            for (int i = ORDER.length - 2; i >= 0; i--) { press(KeyEvent.KEYCODE_DPAD_UP); assertEquals("nav:" + ORDER[i], focusTag()); }
        }
    }

    @Test public void keyUpAndRightAreConsumedInsideTheRail() throws Exception {
        goTo("فیلم‌ها");
        assertTrue(send(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_UP, 0, clock += 300));
        assertTrue(press(KeyEvent.KEYCODE_DPAD_RIGHT));
        assertEquals("nav:فیلم‌ها", focusTag());
    }

    @Test public void longPressIsPacedAndStaysInsideTheRail() throws Exception {
        goTo(ORDER[0]);
        long t = clock += 500;
        send(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_DOWN, 0, t);
        int steps = 0;
        String previous = focusTag();
        for (int r = 1; r <= 40; r++) {                      // 40 repeats, 25 ms apart = 1 s
            send(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_DOWN, r, t + r * 25L);
            if (!String.valueOf(focusTag()).equals(previous)) { steps++; previous = focusTag(); }
            assertTrue("focus must stay in the rail", inRail());
        }
        send(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_UP, 0, t + 1100);
        assertTrue("1 s hold moves at a steady pace (1 + ~7), got " + steps, steps >= 4 && steps <= ORDER.length - 1);
        assertTrue(inRail());
    }

    @Test public void duplicateEventIsIgnored() throws Exception {
        goTo(ORDER[1]);
        long t = clock += 300;
        send(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_DOWN, 0, t);
        send(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_DOWN, 0, t);
        assertEquals("nav:" + ORDER[2], focusTag());
    }

    @Test public void keyArrivingWhileFocusIsMissingRestoresTheRailInsteadOfJumpingToPosters() throws Exception {
        goTo("سریال‌ها");
        java.lang.reflect.Field f = MainActivity.class.getDeclaredField("focus"); f.setAccessible(true);
        FocusController controller = (FocusController) f.get(activity);
        // Focus is momentarily null (re-layout): Android would now pick a poster or the hero banner.
        long t = clock += 300;
        boolean consumed = controller.dispatch(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, 0), null);
        idle(20);
        assertTrue("the key is swallowed", consumed);
        assertEquals("the tracked item has focus again and did not move", "nav:سریال‌ها", focusTag());
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals("nav:فهرست من", focusTag());
    }

    @Test public void leftLeavesToContentAndRailCollapsesToIcons() throws Exception {
        assertTrue(press(KeyEvent.KEYCODE_DPAD_LEFT));
        idle(400);
        assertFalse("focus left the rail", inRail());
        assertNotNull(focused());
        assertEquals(TvUi.dp(activity, 68), nav().getLayoutParams().width);
        android.widget.TextView home = (android.widget.TextView) nav().findViewWithTag("nav:خانه");
        assertEquals("", home.getText().toString());
        assertEquals("خانه", String.valueOf(home.getContentDescription()));
    }

    @Test public void reenteringTheRailRestoresTheLastItemAndExpands() throws Exception {
        goTo("جست‌وجو");
        press(KeyEvent.KEYCODE_DPAD_LEFT); idle(400);
        assertFalse(inRail());
        java.lang.reflect.Field f = MainActivity.class.getDeclaredField("focus"); f.setAccessible(true);
        FocusController controller = (FocusController) f.get(activity);
        assertTrue(controller.enterSidebar()); idle(50);
        assertEquals("nav:جست‌وجو", focusTag());
        assertEquals(TvUi.dp(activity, 176), nav().getLayoutParams().width);
    }

    @Test public void railItemsKeepExplicitNeighbours() throws Exception {
        View movies = nav().findViewWithTag("nav:فیلم‌ها");
        assertEquals(nav().findViewWithTag("nav:خانه").getId(), movies.getNextFocusUpId());
        assertEquals(nav().findViewWithTag("nav:سریال‌ها").getId(), movies.getNextFocusDownId());
    }

    @Test public void randomKeySequenceMatchesTheModelAndNeverEscapes() throws Exception {
        java.util.Random random = new java.util.Random(90);          // fixed seed: reproducible
        goTo(ORDER[1]);
        int model = 1;
        for (int step = 0; step < 600; step++) {
            int pick = random.nextInt(10);
            if (pick < 5) { press(KeyEvent.KEYCODE_DPAD_DOWN); model = Math.min(ORDER.length - 1, model + 1); }
            else if (pick < 9) { press(KeyEvent.KEYCODE_DPAD_UP); model = Math.max(0, model - 1); }
            else press(KeyEvent.KEYCODE_DPAD_RIGHT);
            assertTrue("step " + step + ": focus stays in the rail", inRail());
            assertEquals("step " + step, "nav:" + ORDER[model], focusTag());
        }
    }

    @Test public void navigationWorksOnEveryDestination() throws Exception {
        String[] screens = {"home", "movies", "series", "favorites", "search", "profiles", "settings"};
        for (String name : screens) {
            switch (name) {
                case "home": call("home", new Class[0]); break;
                case "movies": call("browse", new Class[]{String.class}, "movie"); break;
                case "series": call("browse", new Class[]{String.class}, "series"); break;
                case "favorites": call("favorites", new Class[0]); break;
                case "search": call("search", new Class[]{String.class}, "آزمون"); break;
                case "profiles": call("chooseProfile", new Class[]{boolean.class}, false); break;
                default: call("settings", new Class[0]);
            }
            LinearLayout rail = nav();
            if (rail == null || rail.findViewWithTag("nav:خانه") == null) continue; // full-screen pages without a rail
            View start = rail.findViewWithTag("nav:" + ORDER[0]);
            assertTrue(name, start.requestFocus()); idle(20);
            for (int i = 1; i < ORDER.length; i++) {
                press(KeyEvent.KEYCODE_DPAD_DOWN);
                assertEquals(name + " step " + i, "nav:" + ORDER[i], focusTag());
            }
            for (int i = ORDER.length - 2; i >= 0; i--) {
                press(KeyEvent.KEYCODE_DPAD_UP);
                assertEquals(name + " up " + i, "nav:" + ORDER[i], focusTag());
            }
        }
    }

    @Test public void inconclusiveProviderLinkOpensOnlyOnExplicitClick() throws Exception {
        FarsiPlexTitle item=new FarsiPlexTitle("https://farsiplex.com/movie/fixture/","movie","Fixture");
        String url="https://pl.farsiplex.buzz/movies/fixture.720.mp4?md5=test-only";
        item.trialStreams.add(new PlaybackCandidate(url,item.url,720,false));
        call("detail",new Class[]{FarsiPlexTitle.class},item);
        View decor=activity.getWindow().getDecorView();
        android.widget.TextView primary=decor.findViewWithTag("detail-primary");
        assertTrue(primary.getText().toString().contains("آزمایش پخش"));
        assertNull(decor.findViewWithTag("detail-playback-status"));
        assertNotNull(decor.findViewWithTag("detail-manual"));
        assertNull(org.robolectric.Shadows.shadowOf(activity).getNextStartedActivity());
        assertTrue(primary.performClick());
        Intent player=org.robolectric.Shadows.shadowOf(activity).getNextStartedActivity();
        assertNotNull(player);
        assertEquals(PlayerActivity.class.getName(),player.getComponent().getClassName());
        assertTrue(player.getBooleanExtra("explicit_provider_trial",false));
        assertEquals(url,player.getStringExtra(PlayerActivity.EXTRA_URL));
        assertNull(new LocalStreams(activity).get("farsiplex:"+item.url));
    }

    @Test public void qualityPickerSendsSelectedVariantAndKeepsAllTrialChoices() throws Exception {
        FarsiPlexTitle item=new FarsiPlexTitle("https://farsiplex.com/movie/fixture/","movie","Fixture");
        for (int height : new int[]{480,720,1080}) {
            String media="https://pl.farsiplex.buzz/movies/fixture."+height+".mp4?md5=test-only";
            item.trialStreams.add(new PlaybackCandidate(media,item.url,height,false));
        }
        call("detail",new Class[]{FarsiPlexTitle.class},item);
        android.widget.TextView button=activity.getWindow().getDecorView().findViewWithTag("detail-primary");
        assertTrue(button.getText().toString().contains("انتخاب کیفیت"));
        assertTrue(button.performClick());
        idle(30);
        android.app.AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);
        android.widget.ListView menu=dialog.getListView();
        assertEquals(3,menu.getCount());
        assertEquals("1080p",menu.getItemAtPosition(0));
        assertEquals("720p",menu.getItemAtPosition(1));
        assertEquals("480p",menu.getItemAtPosition(2));
        menu.performItemClick(null,2,2);
        idle(30);
        Intent player=org.robolectric.Shadows.shadowOf(activity).getNextStartedActivity();
        assertNotNull(player);
        assertEquals(item.trialStreams.get(0).url,player.getStringExtra(PlayerActivity.EXTRA_URL));
        assertEquals(item.trialStreams.get(0).url,player.getStringExtra("ultimate_manual"));
        assertEquals(3,CandidateCodec.decode(player.getStringExtra("candidates")).size());
        assertNull(new LocalStreams(activity).get("farsiplex:"+item.url));
    }
}
