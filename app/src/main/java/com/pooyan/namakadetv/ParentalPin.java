package com.pooyan.namakadetv;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Optional local settings PIN. Does not claim content ratings are age-certified.
 *
 * v0.9.0: wrong attempts are throttled (see {@link PinThrottle}) and the hash is upgraded from
 * PBKDF2-SHA1/120k to PBKDF2-SHA256/150k the first time the existing PIN is entered correctly.
 * Existing PINs keep working; nothing is reset by the upgrade.
 */
public final class ParentalPin {
    private static final int LEGACY_ITERATIONS = 120000, ITERATIONS = 150000;
    private static final String LEGACY_ALGO = "PBKDF2WithHmacSHA1", ALGO = "PBKDF2WithHmacSHA256";
    private ParentalPin() {}
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("pooyan_parental_pin", Context.MODE_PRIVATE); }
    public static boolean active(Context c) { return !prefs(c).getString("hash", "").isEmpty(); }
    public static boolean valid(String pin) { return pin != null && pin.matches("[0-9]{4,8}"); }

    private static byte[] derive(String pin, byte[] salt, String algo, int iterations) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, iterations, 256);
        try { return SecretKeyFactory.getInstance(algo).generateSecret(spec).getEncoded(); }
        finally { spec.clearPassword(); }
    }

    public static synchronized boolean set(Context c, String pin) {
        if (!valid(pin) || active(c)) return false;
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        try {
            byte[] key = derive(pin, salt, ALGO, ITERATIONS);
            return prefs(c).edit().putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString("hash", Base64.encodeToString(key, Base64.NO_WRAP)).putString("algo", ALGO)
                .putInt("fails", 0).putLong("locked_until", 0L).commit();
        } catch (Exception e) { return false; }
    }

    /** Milliseconds the user must still wait before another attempt is accepted (0 = may try). */
    public static long lockRemainingMs(Context c) {
        return PinThrottle.remaining(prefs(c).getLong("locked_until", 0L), System.currentTimeMillis());
    }

    /**
     * Checks the PIN. Returns false without testing it while the lock-out is active.
     * Synchronized so that parallel attempts cannot read the same failure counter and
     * thereby get more guesses than {@link PinThrottle} allows.
     */
    public static synchronized boolean verify(Context c, String pin) {
        if (!active(c) || pin == null) return false;
        if (lockRemainingMs(c) > 0) return false;
        SharedPreferences p = prefs(c);
        try {
            byte[] salt = Base64.decode(p.getString("salt", ""), Base64.DEFAULT);
            byte[] expected = Base64.decode(p.getString("hash", ""), Base64.DEFAULT);
            boolean modern = ALGO.equals(p.getString("algo", LEGACY_ALGO));
            byte[] actual = derive(pin, salt, modern ? ALGO : LEGACY_ALGO, modern ? ITERATIONS : LEGACY_ITERATIONS);
            if (MessageDigest.isEqual(expected, actual)) {
                SharedPreferences.Editor e = p.edit().putInt("fails", 0).putLong("locked_until", 0L);
                if (!modern) {   // transparent upgrade of the stored hash
                    try {
                        e.putString("hash", Base64.encodeToString(derive(pin, salt, ALGO, ITERATIONS), Base64.NO_WRAP)).putString("algo", ALGO);
                    } catch (Exception ignored) { /* keep the legacy record */ }
                }
                e.commit();
                return true;
            }
        } catch (Exception e) {
            android.util.Log.w("ParentalPin", "PIN check failed", e);
        }
        int fails = p.getInt("fails", 0) + 1;
        long lock = PinThrottle.lockAfterFailures(fails);
        p.edit().putInt("fails", fails).putLong("locked_until", lock == 0 ? 0L : System.currentTimeMillis() + lock).commit();
        return false;
    }

    public static synchronized boolean clear(Context c, String pin) { return verify(c, pin) && prefs(c).edit().clear().commit(); }
}
