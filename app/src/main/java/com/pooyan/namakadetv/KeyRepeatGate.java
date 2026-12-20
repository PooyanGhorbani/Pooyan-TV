package com.pooyan.namakadetv;

/**
 * Decides whether one D-pad KEY_DOWN event may move focus.
 *
 * <p>A fresh press (repeatCount 0) always moves exactly one step. Auto-repeat events produced by
 * a held key are rate-limited so that a long press travels at a steady, controllable pace
 * instead of flooding the UI thread. The same physical event delivered twice is ignored.
 * Pure Java: no Android dependencies, so it is covered by plain JUnit tests.
 */
public final class KeyRepeatGate {
    /** Minimum time between two focus moves caused by a held key. */
    public static final long REPEAT_INTERVAL_MS = 140L;

    private int lastKey = -1;
    private long lastEventTime = Long.MIN_VALUE;
    private long lastMoveTime = Long.MIN_VALUE;

    public synchronized void reset() {
        lastKey = -1;
        lastEventTime = Long.MIN_VALUE;
        lastMoveTime = Long.MIN_VALUE;
    }

    /**
     * @param keyCode     Android key code
     * @param repeatCount KeyEvent.getRepeatCount()
     * @param eventTime   KeyEvent.getEventTime() (uptime milliseconds)
     * @return true if this KEY_DOWN should move focus
     */
    public synchronized boolean accept(int keyCode, int repeatCount, long eventTime) {
        if (keyCode == lastKey && eventTime == lastEventTime) return false; // duplicate delivery
        lastKey = keyCode;
        lastEventTime = eventTime;
        if (repeatCount <= 0) {
            lastMoveTime = eventTime;
            return true;
        }
        if (lastMoveTime != Long.MIN_VALUE && eventTime - lastMoveTime < REPEAT_INTERVAL_MS) return false;
        lastMoveTime = eventTime;
        return true;
    }
}
