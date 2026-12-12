package com.gathin.tvhome;

import static org.junit.Assert.*;

import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.Test;

public class GalleryTest {
    @Test public void storiesGiveWayToPlacesThenPhotos() {
        assertEquals(Gallery.STORY, Gallery.stage(0, 6));
        assertEquals(Gallery.STORY, Gallery.stage(299999, 9));
        assertEquals(Gallery.PLACE, Gallery.stage(300000, 12));
        assertEquals(Gallery.PLACE, Gallery.stage(1199999, 18));
        assertEquals(Gallery.PHOTO, Gallery.stage(1200000, 22));
        assertEquals(Gallery.NIGHT, Gallery.stage(0, 23));
        assertEquals(Gallery.NIGHT, Gallery.stage(5000000, 5));
        assertEquals(Gallery.PHOTO, Gallery.stage(5000000, 6));
    }

    @Test public void nextEventFollowsTheDateAndChosenClockFormat() {
        ZoneId utc = ZoneId.of("UTC");
        LocalDateTime day = LocalDateTime.of(2026, 3, 21, 0, 0);
        int[] times = WallpaperMood.sun(day.toLocalDate(), "51", "0", utc);
        int[] tomorrow = WallpaperMood.sun(day.toLocalDate().plusDays(1), "51", "0", utc);
        assertEquals("", Gallery.nextSun(day, "", "", utc, true));
        assertEquals(Gallery.time("SUNRISE", times[0], false),
                Gallery.nextSun(day.plusMinutes(times[0] - 1), "51", "0", utc, false));
        assertEquals(Gallery.time("SUNSET", times[1], true),
                Gallery.nextSun(day.plusMinutes(times[0]), "51", "0", utc, true));
        assertEquals(Gallery.time("SUNRISE", tomorrow[0], false),
                Gallery.nextSun(day.plusMinutes(times[1]), "51", "0", utc, false));
    }

    @Test public void unknownOrMissingSolarEventsStayHidden() {
        LocalDateTime noon = LocalDateTime.of(2026, 6, 21, 12, 0);
        ZoneId utc = ZoneId.of("UTC");
        assertEquals("", Gallery.nextSun(noon, "?", "0", utc, true));
        assertEquals("", Gallery.nextSun(noon, "NaN", "0", utc, true));
        assertEquals("", Gallery.nextSun(noon, "89", "0", utc, true));
        assertEquals("SUNRISE 00:05", Gallery.time("SUNRISE", 1445, true));
    }

    @Test public void preferQuietDarkSpaceAndMoveBetweenComparableCorners() {
        int[] luma = new int[32 * 18];
        for (int i = 0; i < luma.length; i++) {
            int x = i % 32, y = i / 32;
            luma[i] = y >= 9 ? 220 : x < 16 ? 120 * (x % 2) : 60;
        }
        int[] costs = Gallery.score(luma);
        assertTrue(costs[0] > costs[1]);
        assertEquals(1, Gallery.corner(costs, -1));
        assertEquals(2, Gallery.corner(new int[]{90, 110, 92, 150}, 0));
        assertTrue(Gallery.shade(200) > Gallery.shade(40));
        assertTrue(Gallery.shade(700) < 255);
    }
}
