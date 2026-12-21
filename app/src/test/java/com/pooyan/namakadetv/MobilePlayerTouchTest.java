package com.pooyan.namakadetv;

import static org.junit.Assert.*;

import android.app.AlertDialog;
import android.content.Intent;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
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
import org.robolectric.shadows.ShadowLooper;

/**
 * Regression suite for Pooyan TV v0.9.11 — Mobile Player Fix.
 * Verifies touchscreen show/hide cycles, timeline seeking, auto-hide timer resets,
 * dialog/scrubbing guards, and unchanged Android TV remote navigation.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w800dp-h360dp-land-xhdpi")
public final class MobilePlayerTouchTest {
    @Test public void fourSecondsAfterTouchEnds() {
        assertEquals(4000L, PlayerOverlayTouchPolicy.AUTO_HIDE_DELAY_MS);
        PlayerOverlayTouchPolicy policy = new PlayerOverlayTouchPolicy();
        policy.onDown(0,100,100,0,true,false);
        assertTrue(policy.isTouchActive());
        policy.onUp(0,100,100,5000,8,true,true);
        assertFalse(policy.isTouchActive());
    }

    private static Object field(Object target, String name) throws Exception {
        Field f = PlayerActivity.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field f = PlayerActivity.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    private static Object call(Object target, String name, Class<?>[] types, Object... args) throws Exception {
        Method m = PlayerActivity.class.getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m.invoke(target, args);
    }

    private static void layout(PlayerActivity activity) {
        View decor = activity.getWindow().getDecorView();
        int w = 1600, h = 720;
        decor.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, w, h);
    }

    private static void tap(PlayerActivity activity, float x, float y, long timeMs) {
        MotionEvent down = MotionEvent.obtain(timeMs, timeMs, MotionEvent.ACTION_DOWN, x, y, 0);
        MotionEvent up = MotionEvent.obtain(timeMs, timeMs + 60L, MotionEvent.ACTION_UP, x, y, 0);
        try {
            activity.dispatchTouchEvent(down);
            activity.dispatchTouchEvent(up);
        } finally {
            down.recycle();
            up.recycle();
        }
        ShadowLooper.idleMainLooper(30, TimeUnit.MILLISECONDS);
    }

    @Test public void touchPolicySingleTapRestoresAndTogglesAcrossRepeatedCycles() {
        PlayerOverlayTouchPolicy policy = new PlayerOverlayTouchPolicy();
        long t = 1_000L;
        for (int cycle = 0; cycle < 25; cycle++) {
            // Controls hidden -> single tap on video reveals controls and schedules auto-hide.
            assertEquals(PlayerOverlayTouchPolicy.Action.NONE, policy.onDown(0, 400f, 200f, t, false, false));
            assertEquals(PlayerOverlayTouchPolicy.Action.REVEAL_AND_SCHEDULE,
                    policy.onUp(0, 402f, 201f, t + 70L, 24f, false, true));
            t += 300L;

            // Controls visible while playing -> single tap on empty video hides controls cleanly.
            assertEquals(PlayerOverlayTouchPolicy.Action.NONE, policy.onDown(0, 400f, 200f, t, true, false));
            assertEquals(PlayerOverlayTouchPolicy.Action.HIDE_NOW,
                    policy.onUp(0, 400f, 200f, t + 70L, 24f, true, true));
            t += 300L;
        }
    }

    @Test public void touchPolicyDistinguishesOverlayTouchDragLongPressAndMultitouch() {
        PlayerOverlayTouchPolicy policy = new PlayerOverlayTouchPolicy();

        // Touch inside visible overlay pauses auto-hide on DOWN and resets it on UP without hiding.
        assertEquals(PlayerOverlayTouchPolicy.Action.PAUSE_AUTO_HIDE, policy.onDown(0, 100f, 650f, 100L, true, true));
        assertTrue(policy.isTouchInOverlay());
        assertEquals(PlayerOverlayTouchPolicy.Action.RESET_AUTO_HIDE,
                policy.onUp(0, 300f, 650f, 2_500L, 24f, true, true));
        assertFalse(policy.isTouchInOverlay());

        // Drag on video beyond touch slop is not treated as a tap.
        assertEquals(PlayerOverlayTouchPolicy.Action.NONE, policy.onDown(0, 400f, 200f, 3_000L, false, false));
        policy.onMove(0, 460f, 200f, 24f);
        assertEquals(PlayerOverlayTouchPolicy.Action.NONE,
                policy.onUp(0, 460f, 200f, 3_120L, 24f, false, true));

        // Long press (> 500ms) on video does not toggle.
        assertEquals(PlayerOverlayTouchPolicy.Action.NONE, policy.onDown(0, 400f, 200f, 4_000L, false, false));
        assertEquals(PlayerOverlayTouchPolicy.Action.NONE,
                policy.onUp(0, 400f, 200f, 4_700L, 24f, false, true));

        // Multi-touch gesture on video does not toggle.
        assertEquals(PlayerOverlayTouchPolicy.Action.NONE, policy.onDown(0, 400f, 200f, 5_000L, false, false));
        policy.onPointerDown();
        assertEquals(PlayerOverlayTouchPolicy.Action.NONE,
                policy.onUp(0, 400f, 200f, 5_080L, 24f, false, true));

        // When paused (canAutoHide == false), tapping empty video while visible keeps controls shown.
        assertEquals(PlayerOverlayTouchPolicy.Action.NONE, policy.onDown(0, 400f, 200f, 6_000L, true, false));
        assertEquals(PlayerOverlayTouchPolicy.Action.REVEAL_AND_SCHEDULE,
                policy.onUp(0, 400f, 200f, 6_060L, 24f, true, false));
    }

    @Test public void autoHideGuardBlocksDuringScrubbingDialogPauseOrOverlayTouch() {
        assertTrue(PlayerOverlayTouchPolicy.canAutoHide(true, true, false, false, false, false, false, false, false));
        assertFalse(PlayerOverlayTouchPolicy.canAutoHide(false, true, false, false, false, false, false, false, false));
        assertFalse(PlayerOverlayTouchPolicy.canAutoHide(true, false, false, false, false, false, false, false, false));
        assertFalse(PlayerOverlayTouchPolicy.canAutoHide(true, true, true, false, false, false, false, false, false));
        assertFalse(PlayerOverlayTouchPolicy.canAutoHide(true, true, false, true, false, false, false, false, false));
        assertFalse(PlayerOverlayTouchPolicy.canAutoHide(true, true, false, false, true, false, false, false, false));
        assertFalse(PlayerOverlayTouchPolicy.canAutoHide(true, true, false, false, false, true, false, false, false));
        assertFalse(PlayerOverlayTouchPolicy.canAutoHide(true, true, false, false, false, false, true, false, false));
        assertFalse(PlayerOverlayTouchPolicy.canAutoHide(true, true, false, false, false, false, false, true, false));
        assertFalse(PlayerOverlayTouchPolicy.canAutoHide(true, true, false, false, false, false, false, false, true));
    }

    @Test public void mobileSingleTapRestoresHiddenControlsAndOverlayTouchNeverHidesThem() throws Exception {
        Intent preview = new Intent(ApplicationProvider.getApplicationContext(), PlayerActivity.class)
                .putExtra(PlayerActivity.EXTRA_UI_PREVIEW, true);
        ActivityController<PlayerActivity> controller = Robolectric.buildActivity(PlayerActivity.class, preview).setup();
        PlayerActivity activity = controller.get();
        layout(activity);

        LinearLayout topPanel = (LinearLayout) field(activity, "topPanel");
        LinearLayout timelinePanel = (LinearLayout) field(activity, "timelinePanel");
        assertEquals(View.VISIBLE, topPanel.getVisibility());
        assertEquals(View.VISIBLE, timelinePanel.getVisibility());

        // Simulate auto-hide having hidden both movie info and playback controls.
        call(activity, "hideControlsNow", new Class[0]);
        assertEquals(View.GONE, topPanel.getVisibility());
        assertEquals(View.GONE, timelinePanel.getVisibility());

        // Single tap on the center of the video restores both movie info and timeline controls.
        tap(activity, 800f, 360f, 10_000L);
        assertEquals("Top movie info panel must reappear on single tap", View.VISIBLE, topPanel.getVisibility());
        assertEquals("Bottom timeline and buttons must reappear on single tap", View.VISIBLE, timelinePanel.getVisibility());

        // Repeated hide -> tap -> restore cycles work reliably.
        for (int i = 0; i < 5; i++) {
            call(activity, "hideControlsNow", new Class[0]);
            assertEquals(View.GONE, topPanel.getVisibility());
            assertEquals(View.GONE, timelinePanel.getVisibility());
            tap(activity, 800f, 360f, 12_000L + i * 500L);
            assertEquals(View.VISIBLE, topPanel.getVisibility());
            assertEquals(View.VISIBLE, timelinePanel.getVisibility());
        }

        // Touching inside timelinePanel must never hide controls.
        int[] tlLoc = new int[2];
        timelinePanel.getLocationInWindow(tlLoc);
        tap(activity, tlLoc[0] + 40f, tlLoc[1] + 20f, 20_000L);
        assertEquals(View.VISIBLE, topPanel.getVisibility());
        assertEquals(View.VISIBLE, timelinePanel.getVisibility());

        controller.stop().destroy();
    }

    @Test public void scrubbingAndDialogsPreventAutoHideAndTvRemoteStillRevealsControls() throws Exception {
        Intent preview = new Intent(ApplicationProvider.getApplicationContext(), PlayerActivity.class)
                .putExtra(PlayerActivity.EXTRA_UI_PREVIEW, true);
        ActivityController<PlayerActivity> controller = Robolectric.buildActivity(PlayerActivity.class, preview).setup();
        PlayerActivity activity = controller.get();
        layout(activity);

        LinearLayout topPanel = (LinearLayout) field(activity, "topPanel");
        LinearLayout timelinePanel = (LinearLayout) field(activity, "timelinePanel");
        LinearLayout controls = (LinearLayout) field(activity, "controls");
        SeekBar seekBar = (SeekBar) field(activity, "seekBar");

        // While scrubbing timeline, hideControls must NOT hide the overlay.
        setField(activity, "scrubbing", true);
        ((Runnable) field(activity, "hideControls")).run();
        assertEquals(View.VISIBLE, topPanel.getVisibility());
        assertEquals(View.VISIBLE, timelinePanel.getVisibility());
        setField(activity, "scrubbing", false);

        // Opening the More Controls dialog prevents auto-hide while the dialog is open.
        assertTrue(controls.getChildAt(4).performClick());
        ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS);
        AlertDialog more = (AlertDialog) field(activity, "advancedDialog");
        assertNotNull(more);
        assertTrue(more.isShowing());
        assertTrue((Boolean) call(activity, "isAnyDialogShowing", new Class[0]));
        ((Runnable) field(activity, "hideControls")).run();
        assertEquals(View.VISIBLE, topPanel.getVisibility());
        assertEquals(View.VISIBLE, timelinePanel.getVisibility());
        more.dismiss();
        ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS);
        assertFalse((Boolean) call(activity, "isAnyDialogShowing", new Class[0]));

        // Verify Android TV remote D-pad keys still reveal hidden controls identically.
        call(activity, "hideControlsNow", new Class[0]);
        assertEquals(View.GONE, timelinePanel.getVisibility());
        long t = 30_000L;
        assertTrue(activity.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0)));
        assertTrue(activity.dispatchKeyEvent(new KeyEvent(t, t + 40L, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0)));
        assertEquals("TV DPAD_CENTER must still reveal controls", View.VISIBLE, timelinePanel.getVisibility());
        assertEquals("TV DPAD_CENTER must still reveal movie info", View.VISIBLE, topPanel.getVisibility());
        assertNotNull(seekBar);

        controller.stop().destroy();
    }
}
