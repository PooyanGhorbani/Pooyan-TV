package com.pooyan.namakadetv;

import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * Single owner of the side-navigation focus behaviour (v0.9.0).
 *
 * <p>Why it exists: Android's geometry-based focus search misbehaves on TV remotes when the rail
 * re-lays itself out (compact &lt;-&gt; expanded) or when a key is auto-repeated. Everything that
 * concerns the rail now lives here:
 * <ul>
 *   <li>UP/DOWN move exactly one item per press, never wrap, never leave the rail;</li>
 *   <li>held keys are rate limited ({@link KeyRepeatGate}); duplicate events are ignored;</li>
 *   <li>if focus is lost while the user is in the rail, the next key restores it instead of
 *       letting Android pick a poster or the hero banner;</li>
 *   <li>LEFT returns to the remembered content view, RIGHT stays in the rail, OK is left to the
 *       item's own listener;</li>
 *   <li>the rail is compact (icons) by default and expands only while it holds focus.</li>
 * </ul>
 * MainActivity only forwards key events and focus changes.
 */
final class FocusController {
    /** What the controller needs from the screen that owns it. */
    interface Host {
        LinearLayout navigationBar();
        ViewGroup content();
        /** Label (without the "nav:" prefix) of the item for the screen being shown. */
        String activeNavigationLabel();
        /** Moves focus into the page content (scrolls it into view). */
        boolean focusContentView(View view);
        View firstContentFocus();
    }

    static final String NAV_PREFIX = "nav:";
    private static final int COMPACT_DP = 68, EXPANDED_DP = 176;
    private static final long COLLAPSE_DELAY_MS = 120L;

    private final Host host;
    private final KeyRepeatGate gate = new KeyRepeatGate();
    private boolean expanded;
    private boolean inSidebar;
    private int trackedIndex = -1;
    private String lastNavTag;
    private View returnView;
    private String returnTag;
    private Runnable pendingCollapse;

    FocusController(Host host) { this.host = host; }

    // ---------------------------------------------------------------- lifecycle

    /** Forget all per-screen memory; called whenever a new screen is built. */
    void reset() {
        cancelCollapse();
        gate.reset();
        inSidebar = false;
        trackedIndex = -1;
        lastNavTag = null;
        returnView = null;
        returnTag = null;
        pendingCollapse = null;
    }

    /** Called once the rail has been populated: wires explicit focus links and starts compact. */
    void wire() {
        List<View> items = items();
        for (int i = 0; i < items.size(); i++) {
            View item = items.get(i);
            if (item.getId() == View.NO_ID) item.setId(View.generateViewId());
        }
        for (int i = 0; i < items.size(); i++) {
            View item = items.get(i);
            // Explicit neighbours are a second line of defence should a key bypass dispatch.
            item.setNextFocusUpId(items.get(Math.max(0, i - 1)).getId());
            item.setNextFocusDownId(items.get(Math.min(items.size() - 1, i + 1)).getId());
            item.setNextFocusRightId(item.getId());
        }
        setExpanded(false);
    }

    boolean isExpanded() { return expanded; }

    // ---------------------------------------------------------------- rail items

    private List<View> items() {
        List<View> result = new ArrayList<>();
        LinearLayout nav = host.navigationBar();
        if (nav == null) return result;
        for (int i = 0; i < nav.getChildCount(); i++) {
            View child = nav.getChildAt(i);
            Object tag = child.getTag();
            if (tag instanceof String && ((String) tag).startsWith(NAV_PREFIX)
                    && child.isShown() && child.isFocusable() && child.isEnabled()) result.add(child);
        }
        return result;
    }

    private int indexOfLabel(List<View> items, String label) {
        if (label == null) return -1;
        for (int i = 0; i < items.size(); i++) if ((NAV_PREFIX + label).equals(items.get(i).getTag())) return i;
        return -1;
    }

    private boolean isInside(View view, ViewGroup parent) {
        if (view == null || parent == null) return false;
        if (view == parent) return true;
        android.view.ViewParent current = view.getParent();
        while (current != null) { if (current == parent) return true; current = current.getParent(); }
        return false;
    }

    /** Focuses the rail item with this label. */
    boolean focusItem(String label) {
        List<View> items = items();
        int index = indexOfLabel(items, label);
        if (index < 0) return false;
        boolean ok = items.get(index).requestFocus();
        if (ok) trackedIndex = index;
        return ok;
    }

    /** Enters the rail from the content: the last used item of this screen, else the active one. */
    boolean enterSidebar() {
        List<View> items = items();
        int index = indexOfLabel(items, lastNavTag == null ? null : lastNavTag.substring(NAV_PREFIX.length()));
        if (index < 0) index = indexOfLabel(items, host.activeNavigationLabel());
        if (index < 0 && !items.isEmpty()) index = 0;
        if (index < 0) return false;
        boolean ok = items.get(index).requestFocus();
        if (ok) trackedIndex = index;
        return ok;
    }

    /** Remembers where to come back to when the user presses LEFT in the rail. */
    void rememberContentFocus(View view) {
        returnView = view;
        returnTag = view != null && view.getTag() instanceof String ? (String) view.getTag() : null;
    }

    // ---------------------------------------------------------------- focus / expansion

    /** Wire this to every rail item's focus listener. */
    void onNavFocusChanged(View item, boolean focused) {
        LinearLayout nav = host.navigationBar();
        if (nav == null) return;
        if (focused) {
            cancelCollapse();
            inSidebar = true;
            List<View> items = items();
            int index = items.indexOf(item);
            if (index >= 0) { trackedIndex = index; lastNavTag = String.valueOf(item.getTag()); }
            setExpanded(true);
            return;
        }
        cancelCollapse();
        final LinearLayout rail = nav;
        pendingCollapse = () -> {
            pendingCollapse = null;
            if (host.navigationBar() != rail) return;
            View current = rail.findFocus();
            if (current == null || !isInside(current, rail)) {
                // Focus really left the rail (moving between rail items cancels this callback).
                if (rail.getRootView() != null && rail.getRootView().findFocus() != null) inSidebar = false;
                setExpanded(false);
            }
        };
        rail.postDelayed(pendingCollapse, COLLAPSE_DELAY_MS);
    }

    private void cancelCollapse() {
        LinearLayout nav = host.navigationBar();
        if (nav != null && pendingCollapse != null) nav.removeCallbacks(pendingCollapse);
        pendingCollapse = null;
    }

    void setExpanded(boolean value) {
        LinearLayout nav = host.navigationBar();
        if (nav == null) return;
        if (!value) cancelCollapse();
        expanded = value;
        for (int i = 0; i < nav.getChildCount(); i++) {
            View child = nav.getChildAt(i);
            Object tag = child.getTag();
            if ("navigation-brand".equals(tag) || "navigation-subtitle".equals(tag) || "navigation-divider".equals(tag)) {
                child.setVisibility(value ? View.VISIBLE : View.GONE);
                continue;
            }
            if (!(child instanceof TextView) || !(tag instanceof String) || !((String) tag).startsWith(NAV_PREFIX)) continue;
            TextView item = (TextView) child;
            String label = String.valueOf(item.getContentDescription());
            CharSequence wanted = value ? label : "";
            if (!wanted.toString().contentEquals(item.getText())) item.setText(wanted);
            item.setCompoundDrawablePadding(TvUi.dp(nav.getContext(), value ? 14 : 0));
            item.setGravity(value ? Gravity.CENTER_VERTICAL | Gravity.START : Gravity.CENTER);
            int pad = TvUi.dp(nav.getContext(), value ? 14 : 4);
            item.setPadding(pad, 0, pad, 0);
        }
        ViewGroup.LayoutParams params = nav.getLayoutParams();
        int width = TvUi.dp(nav.getContext(), value ? EXPANDED_DP : COMPACT_DP);
        if (params != null && params.width != width) { params.width = width; nav.setLayoutParams(params); }
        nav.setContentDescription(value ? "منوی اصلی باز" : "منوی اصلی جمع‌شده");
    }

    // ---------------------------------------------------------------- key handling

    private static boolean isDpad(int key) {
        return key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN
                || key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT;
    }

    /**
     * Offered every key event first. Returns true when the event was consumed.
     * Keys outside the rail return false untouched, so poster/hero/detail navigation is unchanged.
     */
    boolean dispatch(KeyEvent event, View focused) {
        int key = event.getKeyCode();
        if (!isDpad(key)) return false;
        LinearLayout nav = host.navigationBar();
        if (nav == null) return false;
        boolean inRail = focused != null && isInside(focused, nav);
        boolean orphaned = focused == null && inSidebar && nav.isShown();
        if (!inRail && !orphaned) {
            if (focused != null) inSidebar = false;
            return false;
        }
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (orphaned) {            // focus vanished while in the rail: put it back, do not move
            if (down && event.getRepeatCount() == 0) enterSidebar();
            return true;
        }
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (down && gate.accept(key, event.getRepeatCount(), event.getEventTime()))
                    moveOne(focused, key == KeyEvent.KEYCODE_DPAD_DOWN);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (down && event.getRepeatCount() == 0) leaveToContent();
                return true;
            default: // RIGHT: nothing lies beyond the rail
                return true;
        }
    }

    private void moveOne(View focused, boolean down) {
        List<View> items = items();
        if (items.isEmpty()) return;
        int active = indexOfLabel(items, host.activeNavigationLabel());
        int current = NavigationFocusPolicy.resolveCurrent(items.indexOf(focused), trackedIndex, active, items.size());
        int next = NavigationFocusPolicy.next(current, items.size(), down);
        if (next < 0 || next == current) return;          // edge: stay put
        View target = items.get(next);
        if (target.requestFocus()) trackedIndex = next;
    }

    /** LEFT: back to the content view the user came from, else the first focusable content. */
    boolean leaveToContent() {
        ViewGroup content = host.content();
        View target = null;
        if (returnView != null && content != null && isInside(returnView, content) && returnView.isShown()) target = returnView;
        if (target == null && returnTag != null && content != null) target = content.findViewWithTag(returnTag);
        if (target == null) target = host.firstContentFocus();
        if (target == null || !host.focusContentView(target)) return false;
        // An explicit exit has a confirmed target. Debounce only transient focus changes.
        inSidebar = false;
        setExpanded(false);
        return true;
    }
}
