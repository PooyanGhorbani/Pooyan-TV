package com.pooyan.namakadetv;

/**
 * Pure Java state machine for touchscreen player overlay show/hide and auto-hide guards.
 * Completely independent of D-pad/KeyEvent handling so Android TV navigation is untouched.
 */
final class PlayerOverlayTouchPolicy {
    static final long AUTO_HIDE_DELAY_MS = 4000L;
    static final long MAX_TAP_DURATION_MS = 500L;

    enum Action {
        NONE,
        REVEAL_AND_SCHEDULE,
        HIDE_NOW,
        PAUSE_AUTO_HIDE,
        RESET_AUTO_HIDE
    }

    private int activePointerId = -1;
    private float downX;
    private float downY;
    private long downTimeMs;
    private boolean pointerActive;
    private boolean startedInOverlay;
    private boolean movedBeyondSlop;

    int activePointerId() {
        return activePointerId;
    }

    boolean isTouchActive() { return pointerActive; }

    boolean isTouchInOverlay() {
        return pointerActive && startedInOverlay;
    }

    void reset() {
        activePointerId = -1;
        downX = 0f;
        downY = 0f;
        downTimeMs = 0L;
        pointerActive = false;
        startedInOverlay = false;
        movedBeyondSlop = false;
    }

    Action onDown(int pointerId, float x, float y, long eventTimeMs,
                  boolean controlsVisible, boolean insideOverlay) {
        activePointerId = pointerId;
        downX = x;
        downY = y;
        downTimeMs = eventTimeMs;
        pointerActive = true;
        movedBeyondSlop = false;
        startedInOverlay = controlsVisible && insideOverlay;
        return startedInOverlay ? Action.PAUSE_AUTO_HIDE : Action.NONE;
    }

    Action onPointerDown() {
        if (pointerActive) movedBeyondSlop = true;
        return Action.NONE;
    }

    Action onMove(int pointerId, float x, float y, float touchSlopPx) {
        if (!pointerActive || pointerId != activePointerId || startedInOverlay || movedBeyondSlop) {
            return Action.NONE;
        }
        float dx = x - downX;
        float dy = y - downY;
        if (dx * dx + dy * dy > touchSlopPx * touchSlopPx) {
            movedBeyondSlop = true;
        }
        return Action.NONE;
    }

    Action onUp(int pointerId, float x, float y, long eventTimeMs, float touchSlopPx,
                boolean controlsVisible, boolean canAutoHide) {
        if (!pointerActive) return Action.NONE;
        float dx = x - downX;
        float dy = y - downY;
        boolean exceededSlop = movedBeyondSlop || (dx * dx + dy * dy > touchSlopPx * touchSlopPx);
        boolean wasInOverlay = startedInOverlay;
        long elapsed = eventTimeMs - downTimeMs;
        boolean validTap = !wasInOverlay && !exceededSlop && pointerId == activePointerId
                && elapsed >= 0L && elapsed <= MAX_TAP_DURATION_MS;
        reset();

        if (wasInOverlay) {
            return Action.RESET_AUTO_HIDE;
        }
        if (!validTap) {
            return Action.NONE;
        }
        if (!controlsVisible) {
            return Action.REVEAL_AND_SCHEDULE;
        }
        return canAutoHide ? Action.HIDE_NOW : Action.REVEAL_AND_SCHEDULE;
    }

    Action onCancel() {
        boolean wasInOverlay = pointerActive && startedInOverlay;
        reset();
        return wasInOverlay ? Action.RESET_AUTO_HIDE : Action.NONE;
    }

    static boolean canAutoHide(boolean hasPlayer, boolean playing, boolean scrubbing,
                               boolean seekPending, boolean dialogShowing, boolean resumePrompt,
                               boolean errorShown, boolean switching, boolean touchInOverlay) {
        return hasPlayer && playing && !scrubbing && !seekPending && !dialogShowing
                && !resumePrompt && !errorShown && !switching && !touchInOverlay;
    }

    static boolean pointInRect(float x, float y, int left, int top, int right, int bottom) {
        return x >= left && x <= right && y >= top && y <= bottom;
    }
}
