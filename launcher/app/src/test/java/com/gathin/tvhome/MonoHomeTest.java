package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** mono_home: subway labels and the flat focus, as plain JVM tests. */
public class MonoHomeTest {

    @Test public void routeIsOnlyExtractedFromSubwayCountdownRows() {
        java.util.List<GameDay.Turn> turns = GameDay.fromRows(java.util.Arrays.asList(
                new Object[]{"B D · Grand St", "Uptown D", 1000L, 1001L, 0, "subway", 10},
                new Object[]{"Game", "Group D", 1000L, 2000L, 0, "sports", 10},
                new Object[]{"Station", "Uptown", 1000L, 1001L, 0, "subway", 10},
                new Object[]{"Station", "Uptown D", 1000L, 1001L, 0, "subway", 10, "Suspended"}));
        assertEquals("D", turns.get(0).route);
        assertEquals("Uptown", turns.get(0).direction());
        for (int i = 1; i < turns.size(); i++) assertEquals("", turns.get(i).route);
    }

    @Test public void aFlatFocusDoesNotZoom() {
        assertEquals(1f, AppAdapter.focusScale(true, true, true), 0f);
        assertEquals(1.12f, AppAdapter.focusScale(true, true, false), 0f);
        assertEquals(1.10f, AppAdapter.focusScale(true, false, false), 0f);
        assertEquals(1f, AppAdapter.focusScale(false, true, false), 0f);
    }
}
