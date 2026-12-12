package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

/** mono_home's screensaver: the minute bar, the sunset line and the fact it shows, as plain JVM tests. */
public class MonoClockTest {

    @Test public void theMinuteBarFillsOverTheMinute() {
        long minute = 1_797_019_440_000L;   // on a minute
        assertEquals(0f, ClockScene.minuteProgress(minute), 0f);
        assertEquals(0.5f, ClockScene.minuteProgress(minute + 30_000L), 1e-6f);
        assertEquals(59f / 60f, ClockScene.minuteProgress(minute + 59_000L), 1e-6f);
    }

    @Test public void theSunsetLineFollowsTheClocksFormat() {
        assertEquals("SUNSET 4:29 PM", Gallery.time("SUNSET", 16 * 60 + 29, false));
        assertEquals("SUNSET 16:29", Gallery.time("SUNSET", 16 * 60 + 29, true));
        assertEquals("SUNSET 12:00 PM", Gallery.time("SUNSET", 12 * 60, false));
        assertEquals("SUNSET 12:30 AM", Gallery.time("SUNSET", 30, false));
    }

    @Test public void theFactIsTheFirstTurnWithAHeadline() {
        List<GameDay.Turn> turns = GameDay.fromRows(Arrays.asList(
                new Object[] {"B D · Grand St", "Uptown D", 1000L, 1001L, 0, "subway", 10, null},
                new Object[] {"Money · 1903 · Ludlow St", "", 1000L, 9000L, 0xFF4CAF7A, "fact", 10,
                        "Katz's began as the Iceland Brothers deli"}));
        assertEquals("Katz's began as the Iceland Brothers deli", GameDay.factTurn(turns).headline);
        assertEquals("Money · 1903 · Ludlow St", GameDay.factTurn(turns).topLine);
    }

    @Test public void withoutAFactThereIsNothingToShow() {
        assertNull(GameDay.factTurn(Collections.emptyList()));
        assertNull(GameDay.factTurn(GameDay.fromRows(Collections.singletonList(
                new Object[] {"B D · Grand St", "Uptown D", 1000L, 1001L, 0, "subway", 10, null}))));
    }
}
