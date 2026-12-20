package com.pooyan.namakadetv;

import static org.junit.Assert.*;

import android.content.Intent;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.lang.reflect.Field;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Real-device / emulator check of the v0.9.0 side-rail focus rules, driven by genuine key events. */
@RunWith(AndroidJUnit4.class)
public class RemoteNavigationInstrumentedTest {
    private static final String[] ORDER = {"پروفایل‌ها", "خانه", "فیلم‌ها", "سریال‌ها", "فهرست من", "جست‌وجو", "تنظیمات"};

    private ProfileStore profiles;
    private boolean previousPicker;

    @org.junit.Before public void startInHomeForRailTests() {
        android.app.Instrumentation in = InstrumentationRegistry.getInstrumentation();
        in.setInTouchMode(false);
        profiles = new ProfileStore(in.getTargetContext());
        previousPicker = profiles.picker();
        profiles.picker(false);
    }

    @org.junit.After public void restorePicker() {
        if (profiles != null) profiles.picker(previousPicker);
    }

    private static Object field(Object target, String name) throws Exception {
        Field f = MainActivity.class.getDeclaredField(name); f.setAccessible(true); return f.get(target);
    }
    private void key(int code) {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(code);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }
    private String focusTag(ActivityScenario<MainActivity> s) {
        final String[] out = {null};
        s.onActivity(a -> { View f = a.getCurrentFocus(); out[0] = f == null ? null : String.valueOf(f.getTag()); });
        return out[0];
    }
    private ActivityScenario<MainActivity> launch() {
        Intent offline = new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), MainActivity.class)
                .putExtra(MainActivity.EXTRA_OFFLINE_UI_TEST, true);
        return ActivityScenario.launch(offline);
    }

    @Test public void downAndUpMoveExactlyOneItemPerPress() throws Exception {
        try (ActivityScenario<MainActivity> s = launch()) {
            s.onActivity(a -> { try { ((LinearLayout) field(a, "navigationBar")).findViewWithTag("nav:" + ORDER[0]).requestFocus(); } catch (Exception e) { throw new AssertionError(e); } });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            for (int round = 0; round < 3; round++) {
                for (int i = 1; i < ORDER.length; i++) { key(KeyEvent.KEYCODE_DPAD_DOWN); assertEquals("nav:" + ORDER[i], focusTag(s)); }
                key(KeyEvent.KEYCODE_DPAD_DOWN); assertEquals("bottom edge holds", "nav:" + ORDER[ORDER.length - 1], focusTag(s));
                for (int i = ORDER.length - 2; i >= 0; i--) { key(KeyEvent.KEYCODE_DPAD_UP); assertEquals("nav:" + ORDER[i], focusTag(s)); }
                key(KeyEvent.KEYCODE_DPAD_UP); assertEquals("top edge holds", "nav:" + ORDER[0], focusTag(s));
            }
        }
    }

    @Test public void heldKeyTravelsSteadilyAndNeverEscapesTheRail() throws Exception {
        try (ActivityScenario<MainActivity> s = launch()) {
            s.onActivity(a -> { try { ((LinearLayout) field(a, "navigationBar")).findViewWithTag("nav:" + ORDER[0]).requestFocus(); } catch (Exception e) { throw new AssertionError(e); } });
            long down = SystemClock.uptimeMillis();
            android.app.Instrumentation in = InstrumentationRegistry.getInstrumentation();
            in.sendKeySync(new KeyEvent(down, down, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, 0));
            for (int r = 1; r <= 30; r++) {
                long t = down + r * 30L;
                in.sendKeySync(new KeyEvent(down, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, r));
                SystemClock.sleep(30);
                assertNotNull(focusTag(s));
                assertTrue("still in the rail", String.valueOf(focusTag(s)).startsWith("nav:"));
            }
            in.sendKeySync(new KeyEvent(down, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_DOWN, 0));
            in.waitForIdleSync();
        }
    }

    @Test public void leftLeavesRightStaysAndTheRailCollapsesAndExpands() throws Exception {
        try (ActivityScenario<MainActivity> s = launch()) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            key(KeyEvent.KEYCODE_DPAD_RIGHT);
            assertEquals("nav:خانه", focusTag(s));
            key(KeyEvent.KEYCODE_DPAD_LEFT);
            SystemClock.sleep(400);
            assertFalse(String.valueOf(focusTag(s)).startsWith("nav:"));
            s.onActivity(a -> { try { assertEquals(TvUi.dp(a, 68), ((LinearLayout) field(a, "navigationBar")).getLayoutParams().width); } catch (Exception e) { throw new AssertionError(e); } });
        }
    }
}
