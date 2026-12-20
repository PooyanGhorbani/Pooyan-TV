package com.pooyan.namakadetv;

import static org.junit.Assert.*;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import androidx.test.core.app.ApplicationProvider;
import java.security.SecureRandom;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SecurityStoresTest {
    private Context context;
    @Before public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        context.getSharedPreferences("pooyan_parental_pin", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test public void correctPinWorksAndWrongPinsEventuallyLockEvenTheRightOne() {
        assertTrue(ParentalPin.set(context, "4821"));
        assertTrue(ParentalPin.verify(context, "4821"));
        for (int i = 0; i < PinThrottle.FREE_ATTEMPTS; i++) assertFalse(ParentalPin.verify(context, "0000"));
        assertEquals("still no lock after the free attempts", 0L, ParentalPin.lockRemainingMs(context));
        assertFalse(ParentalPin.verify(context, "1111"));              // the fifth wrong attempt starts the lock
        assertTrue(ParentalPin.lockRemainingMs(context) > 0);
        assertFalse("the correct PIN is refused while locked", ParentalPin.verify(context, "4821"));
        assertFalse(ParentalPin.clear(context, "4821"));
        assertTrue("the PIN itself is untouched", ParentalPin.active(context));
    }

    @Test public void lockExpiresAndSuccessResetsTheCounter() {
        assertTrue(ParentalPin.set(context, "4821"));
        SharedPreferences p = context.getSharedPreferences("pooyan_parental_pin", Context.MODE_PRIVATE);
        for (int i = 0; i < 6; i++) ParentalPin.verify(context, "0000");
        assertTrue(ParentalPin.lockRemainingMs(context) > 0);
        p.edit().putLong("locked_until", System.currentTimeMillis() - 1).commit();   // time passes
        assertTrue(ParentalPin.verify(context, "4821"));
        assertEquals(0, p.getInt("fails", -1));
    }

    @Test public void existingLegacyPinKeepsWorkingAndIsUpgraded() throws Exception {
        byte[] salt = new byte[16]; new SecureRandom().nextBytes(salt);
        PBEKeySpec spec = new PBEKeySpec("123456".toCharArray(), salt, 120000, 256);
        byte[] legacy = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).getEncoded();
        SharedPreferences p = context.getSharedPreferences("pooyan_parental_pin", Context.MODE_PRIVATE);
        p.edit().putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP)).putString("hash", Base64.encodeToString(legacy, Base64.NO_WRAP)).commit();
        assertTrue(ParentalPin.active(context));
        assertFalse(ParentalPin.verify(context, "654321"));
        assertTrue("PIN set by an older version still opens settings", ParentalPin.verify(context, "123456"));
        assertEquals("PBKDF2WithHmacSHA256", p.getString("algo", ""));
        assertTrue("and keeps working after the upgrade", ParentalPin.verify(context, "123456"));
        assertFalse(ParentalPin.verify(context, "000000"));
    }

    @Test public void unusableStoredAccessCodeAsksForReentryWithoutTouchingOtherData() {
        SharedPreferences prefs = context.getSharedPreferences("pooyan_test_prefs", Context.MODE_PRIVATE);
        prefs.edit().putString("ai_access_encrypted", "garbage-without-separator").putString("ai_worker_origin", "https://w.example.org")
            .putString("keep_me", "history").commit();
        ResolverSecretStore store = new ResolverSecretStore(prefs);
        assertFalse(store.needsReentry());
        assertEquals("", store.get());
        assertTrue(store.needsReentry());
        assertEquals("history", prefs.getString("keep_me", ""));
        assertEquals("https://w.example.org", prefs.getString("ai_worker_origin", ""));
        assertFalse("the broken blob was discarded", prefs.contains("ai_access_encrypted"));
        assertEquals("", store.get());       // second call is stable and does not crash
    }
}
