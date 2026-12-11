package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** mono_home: the panel's counter line and the flat focus, as plain JVM tests. */
public class MonoHomeTest {

    @Test public void theCounterNumbersTheTurnAndNamesTheNextOne() {
        assertEquals("01 / 03   next  Uptown B in 3 min", GameDay.counter(0, 3, "Uptown B in 3 min"));
        assertEquals("03 / 03   next  Crowds lined Delancey St", GameDay.counter(2, 3, "Crowds lined Delancey St"));
    }

    @Test public void aSingleTurnHasNoCounter() {
        assertEquals("", GameDay.counter(0, 1, "anything"));
        assertEquals("", GameDay.counter(0, 0, ""));
    }

    @Test public void withoutANextLineTheCounterStandsAlone() {
        assertEquals("02 / 04", GameDay.counter(1, 4, ""));
    }

    @Test public void aFlatFocusDoesNotZoom() {
        assertEquals(1f, AppAdapter.focusScale(true, true, true), 0f);
        assertEquals(1.12f, AppAdapter.focusScale(true, true, false), 0f);
        assertEquals(1.10f, AppAdapter.focusScale(true, false, false), 0f);
        assertEquals(1f, AppAdapter.focusScale(false, true, false), 0f);
    }
}
