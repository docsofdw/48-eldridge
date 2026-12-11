package io.github.docsofdw.eldridgelive;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import org.junit.Test;

public class LiveTest {
    private static final long NOW = 1_797_009_600_000L; // 12:20 EST
    private static final ZoneId NYC = ZoneId.of("America/New_York");

    @Test
    public void aFeedIsDueOnceItsCopyIsStale() {
        Live.Feed f = new Live.Feed();
        assertTrue("never fetched", Live.due(f, NOW, Live.TRAINS_TTL, Live.TRAINS_RETRY));

        f.okMs = NOW - 10_000;
        assertFalse("fresh", Live.due(f, NOW, Live.TRAINS_TTL, Live.TRAINS_RETRY));

        f.okMs = NOW - Live.TRAINS_TTL;
        assertTrue("stale", Live.due(f, NOW, Live.TRAINS_TTL, Live.TRAINS_RETRY));
    }

    @Test
    public void aRecentFailureWaitsBeforeTryingAgain() {
        Live.Feed f = new Live.Feed();
        f.failMs = NOW - 10_000;
        assertFalse(Live.due(f, NOW, Live.TRAINS_TTL, Live.TRAINS_RETRY));

        f.failMs = NOW - Live.TRAINS_RETRY;
        assertTrue(Live.due(f, NOW, Live.TRAINS_TTL, Live.TRAINS_RETRY));
    }

    @Test
    public void onlyTheFeedsTheWatchedLinesNeedAreFetched() {
        assertEquals(new LinkedHashSet<>(Arrays.asList(Live.BDFM)),
                Live.feedsFor(new LinkedHashSet<>(Arrays.asList("B", "D", "F"))));
        assertEquals(new LinkedHashSet<>(Arrays.asList(Live.BDFM, Live.JZ)),
                Live.feedsFor(new LinkedHashSet<>(Arrays.asList("B", "D", "F", "J", "Z"))));
        assertEquals(new LinkedHashSet<>(Arrays.asList(Live.JZ, Live.BDFM)),
                Live.feedsFor(new LinkedHashSet<>(Arrays.asList("J", "M", "Z"))));
    }

    @Test
    public void theSettingsPickStationsAndTheirLeadDirection() {
        Map<String, Integer> states = new HashMap<>();
        states.put("grand", Live.FLIPPED);
        states.put("bowery", Live.OFF);
        states.put("essex", Live.ON);

        List<Stations.Station> on = Live.effective(Stations.all(), states);

        List<String> ids = new ArrayList<>();
        for (Stations.Station s : on) ids.add(s.id);
        assertEquals(Arrays.asList("grand", "east-broadway", "essex"), ids);
        assertEquals("Brooklyn", on.get(0).lead.label); // flipped
        assertEquals("Uptown", on.get(1).lead.label); // untouched default
    }

    @Test
    public void theRowsComeSortedBySoonestAndWeatherCanBeOff() throws Exception {
        long s = NOW / 1000;
        List<Gtfs.Arrival> trains = Arrays.asList(
                new Gtfs.Arrival("D", "D22N", s + 300), new Gtfs.Arrival("F", "F16N", s + 90));
        Weather.Now w = new Weather.Now();
        w.tempF = 48.0;
        w.sunsetMs = new long[] {NOW + 4 * 3_600_000L};
        List<Stations.Station> stations = Live.effective(Stations.all(), Collections.emptyMap());

        List<Panel.Row> rows = Live.rows(stations, true, trains, Collections.emptyList(), w, null, NOW, NYC);

        assertEquals(3, rows.size());
        assertEquals("Uptown F", rows.get(0).word);
        assertEquals("Uptown D", rows.get(1).word);
        assertEquals("Sunset", rows.get(2).word);

        List<Panel.Row> noWeather = Live.rows(stations, false, trains, Collections.emptyList(), w, null, NOW, NYC);
        assertEquals(2, noWeather.size());
    }

    @Test
    public void todaysFactJoinsTheRowsAndComesFirst() {
        long s = NOW / 1000;
        List<Gtfs.Arrival> trains = Collections.singletonList(new Gtfs.Arrival("F", "F16N", s + 90));
        List<Stations.Station> stations = Live.effective(Stations.all(), Collections.emptyMap());
        Panel.Row fact = new Panel.Row("Law · 1878", "Boss Tweed died in the Ludlow Street Jail",
                NOW - 3_600_000L, NOW + 3_600_000L, 0xFFC9A646, "fact");

        List<Panel.Row> rows = Live.rows(stations, false, trains, Collections.emptyList(), null, fact, NOW, NYC);

        assertEquals(2, rows.size());
        assertEquals("Boss Tweed died in the Ludlow Street Jail", rows.get(0).headline);
        assertEquals("Uptown F", rows.get(1).word);
        assertEquals("", rows.get(1).headline);
    }

    @Test
    public void theFactTickLandsJustAfterTheNextMinute() {
        long minute = 60_000L;
        long t = 1_797_019_440_000L; // on a minute
        assertEquals(minute + Live.TICK_LATE_MS, Live.untilNextMinute(t));
        assertEquals(1_000L + Live.TICK_LATE_MS, Live.untilNextMinute(t + 59_000L));
        assertEquals(minute + Live.TICK_LATE_MS - 1, Live.untilNextMinute(t + 1));
    }

    @Test
    public void theTickStopsOnceHomeStopsReading() {
        long t = 1_797_019_440_000L;
        assertTrue(Live.homeReading(t - 61_000L, t));
        assertTrue(!Live.homeReading(t - 2 * 60_000L, t));
        assertTrue(!Live.homeReading(0L, t));
    }

    @Test
    public void theScreensaverAsksForTheFactAlone() {
        assertTrue(Live.factsOnly("headline"));
        assertTrue(!Live.factsOnly(null));
        assertTrue(!Live.factsOnly("anything else"));
    }
}
