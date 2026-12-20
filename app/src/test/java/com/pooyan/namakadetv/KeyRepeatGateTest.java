package com.pooyan.namakadetv;

import static org.junit.Assert.*;
import org.junit.Test;

public class KeyRepeatGateTest {
    private static final int DOWN = 20; // KEYCODE_DPAD_DOWN

    @Test public void freshPressAlwaysMoves() {
        KeyRepeatGate gate = new KeyRepeatGate();
        assertTrue(gate.accept(DOWN, 0, 1000));
        assertTrue("a quick second tap is a second press", gate.accept(DOWN, 0, 1020));
        assertTrue(gate.accept(DOWN, 0, 1030));
    }

    @Test public void duplicateDeliveryOfTheSameEventIsIgnored() {
        KeyRepeatGate gate = new KeyRepeatGate();
        assertTrue(gate.accept(DOWN, 0, 5000));
        assertFalse(gate.accept(DOWN, 0, 5000));
    }

    @Test public void heldKeyIsRateLimited() {
        KeyRepeatGate gate = new KeyRepeatGate();
        assertTrue(gate.accept(DOWN, 0, 0));
        int moves = 0;
        // repeats every 30 ms for 1 second
        for (int i = 1; i <= 33; i++) if (gate.accept(DOWN, i, i * 30L)) moves++;
        assertTrue("held key must advance steadily, got " + moves, moves >= 5 && moves <= 8);
    }

    @Test public void repeatRightAfterPressDoesNotDoubleMove() {
        KeyRepeatGate gate = new KeyRepeatGate();
        assertTrue(gate.accept(DOWN, 0, 100));
        assertFalse(gate.accept(DOWN, 1, 130));
        assertTrue(gate.accept(DOWN, 2, 100 + KeyRepeatGate.REPEAT_INTERVAL_MS));
    }

    @Test public void resetForgetsHistory() {
        KeyRepeatGate gate = new KeyRepeatGate();
        assertTrue(gate.accept(DOWN, 0, 10));
        gate.reset();
        assertTrue(gate.accept(DOWN, 0, 10));
    }
}
