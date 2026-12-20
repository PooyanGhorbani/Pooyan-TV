package com.pooyan.namakadetv;

import static org.junit.Assert.*;
import org.junit.Test;

public class NavigationFocusPolicyTest {
    @Test public void movesExactlyOneItemAndNeverWraps() {
        assertEquals(1, NavigationFocusPolicy.next(0, 7, true));
        assertEquals(6, NavigationFocusPolicy.next(5, 7, true));
        assertEquals(6, NavigationFocusPolicy.next(6, 7, true));
        assertEquals(0, NavigationFocusPolicy.next(0, 7, false));
        assertEquals(2, NavigationFocusPolicy.next(3, 7, false));
    }

    @Test public void unknownFocusEntersFromTheMatchingEdge() {
        assertEquals(0, NavigationFocusPolicy.next(-1, 5, true));
        assertEquals(4, NavigationFocusPolicy.next(-1, 5, false));
        assertEquals(-1, NavigationFocusPolicy.next(0, 0, true));
    }

    @Test public void resolveCurrentPrefersFocusThenTrackedThenActive() {
        assertEquals(3, NavigationFocusPolicy.resolveCurrent(3, 1, 2, 7));
        assertEquals(1, NavigationFocusPolicy.resolveCurrent(-1, 1, 2, 7));
        assertEquals(2, NavigationFocusPolicy.resolveCurrent(-1, -1, 2, 7));
        assertEquals(0, NavigationFocusPolicy.resolveCurrent(-1, 9, 9, 7));
        assertEquals(-1, NavigationFocusPolicy.resolveCurrent(0, 0, 0, 0));
    }
}
