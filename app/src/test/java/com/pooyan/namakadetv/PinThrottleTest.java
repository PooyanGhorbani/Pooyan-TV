package com.pooyan.namakadetv;

import static org.junit.Assert.*;
import org.junit.Test;

public class PinThrottleTest {
    @Test public void firstFewAttemptsAreFree() {
        for (int i = 0; i <= PinThrottle.FREE_ATTEMPTS; i++) assertEquals(0L, PinThrottle.lockAfterFailures(i));
    }
    @Test public void delaysGrowThenCap() {
        long previous = 0;
        for (int i = PinThrottle.FREE_ATTEMPTS + 1; i < PinThrottle.FREE_ATTEMPTS + 8; i++) {
            long lock = PinThrottle.lockAfterFailures(i);
            assertTrue(lock >= previous); assertTrue(lock <= PinThrottle.MAX_LOCK_MS); previous = lock;
        }
        assertEquals(PinThrottle.MAX_LOCK_MS, PinThrottle.lockAfterFailures(500));
    }
    @Test public void remainingTimeToleratesClockMovedBackwards() {
        assertEquals(0L, PinThrottle.remaining(1000, 2000));
        assertEquals(500L, PinThrottle.remaining(2500, 2000));
        assertEquals(PinThrottle.MAX_LOCK_MS, PinThrottle.remaining(Long.MAX_VALUE / 2, 2000));
    }
    @Test public void describeUsesSecondsThenMinutes() {
        assertEquals("30 ثانیه", PinThrottle.describe(30_000));
        assertEquals("5 دقیقه", PinThrottle.describe(5 * 60_000));
    }
}
