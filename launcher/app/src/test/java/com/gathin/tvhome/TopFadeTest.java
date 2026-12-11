package com.gathin.tvhome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** Plain JVM tests for fade_rows: how tall the fades at the grid's top and bottom edges are for a given scroll. */
public class TopFadeTest {

    @Test
    public void theDockAtRestIsUntouched() {
        assertEquals(0f, TopFade.height(0, 72f), 0f);
        assertEquals(0f, TopFade.height(-5, 72f), 0f);   // an overscroll never fades anything
    }

    @Test
    public void theFadeGrowsInWithTheFirstPixelsOfScrolling() {
        assertEquals(10f, TopFade.height(10, 72f), 0f);
        assertEquals(71f, TopFade.height(71, 72f), 0f);
    }

    @Test
    public void thenItStaysAtItsFullLength() {
        assertEquals(72f, TopFade.height(72, 72f), 0f);
        assertEquals(72f, TopFade.height(5000, 72f), 0f);
    }

    @Test
    public void atRestTheRowPeekingUnderTheDockFadesOut() {
        assertEquals(56f, TopFade.bottomHeight(0, true, 56f), 0f);
    }

    @Test
    public void theBottomFadeGivesWayAsTheGridScrolls() {
        assertEquals(46f, TopFade.bottomHeight(10, true, 56f), 0f);
        assertEquals(0f, TopFade.bottomHeight(56, true, 56f), 0f);
        assertEquals(0f, TopFade.bottomHeight(5000, true, 56f), 0f);
    }

    @Test
    public void nothingBelowTheDockNothingToFade() {
        assertEquals(0f, TopFade.bottomHeight(0, false, 56f), 0f);
    }

    @Test
    public void belowItsFadeTheBottomIsErasedSolid() {
        // 54 high with a 24 fade: the bottom 30, where the row under the dock peeks in, is gone completely.
        assertEquals(30f, TopFade.bottomSolid(54f, 24f), 0f);
        assertEquals(0f, TopFade.bottomSolid(20f, 24f), 0f);   // scrolled: only the fade is left, and it shrinks
    }
}
