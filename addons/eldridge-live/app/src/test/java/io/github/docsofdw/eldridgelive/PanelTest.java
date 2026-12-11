package io.github.docsofdw.eldridgelive;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class PanelTest {
    private static final long NOW = 1_765_000_000_000L; // ms
    private static final long NOW_S = NOW / 1000;

    private static Stations.Station station(String id) {
        for (Stations.Station s : Stations.all()) if (s.id.equals(id)) return s;
        throw new AssertionError("no station " + id);
    }

    private static Gtfs.Arrival at(String route, String stop, long secondsFromNow) {
        return new Gtfs.Arrival(route, stop, NOW_S + secondsFromNow);
    }

    private static Gtfs.Alert alert(String type, String header, long start, long end, String... entities) {
        Gtfs.Alert a = new Gtfs.Alert(type, header);
        a.periods.add(new long[] {start, end});
        a.entities.addAll(Arrays.asList(entities));
        return a;
    }

    private static final List<Gtfs.Alert> NO_ALERTS = Collections.emptyList();

    @Test
    public void theLeadDirectionIsTheHeadlineAndTheOtherRidesOnTheTopLine() {
        List<Gtfs.Arrival> trains = Arrays.asList(
                at("D", "D22N", 120), at("B", "D22N", 240), at("B", "D22S", 50), at("D", "D22S", 360));

        Panel.Row row = Panel.train(station("grand"), trains, NO_ALERTS, NOW);

        assertEquals("Uptown D", row.word);
        assertEquals(NOW + 120_000, row.startMs);
        assertEquals(row.startMs + 1, row.endMs); // never "Live now": the row ends as the train arrives
        assertEquals("B D · Grand St · Brooklyn 1, 6 min", row.topLine);
        assertEquals(station("grand").colour, row.colour);
    }

    @Test
    public void trainsAlreadyGoneOrBeyondTheLookaheadAreLeftOut() {
        List<Gtfs.Arrival> trains = Arrays.asList(at("F", "F16N", -30), at("F", "F16N", 100 * 60));

        assertNull(Panel.train(station("east-broadway"), trains, NO_ALERTS, NOW));
    }

    @Test
    public void withNothingInTheLeadDirectionTheOtherTakesTheHeadline() {
        List<Gtfs.Arrival> trains = Arrays.asList(at("B", "D22S", 200));

        Panel.Row row = Panel.train(station("grand"), trains, NO_ALERTS, NOW);

        assertEquals("Brooklyn B", row.word);
        assertEquals("B D · Grand St", row.topLine);
    }

    @Test
    public void atEssexStTheMsDirectionComesFromItsRoute() {
        // M "N" trips run to Forest Hills through Manhattan; J "N" trips run to Jamaica through Brooklyn.
        Stations.Station essex = station("essex");
        List<Gtfs.Arrival> trains = Arrays.asList(at("M", "M18N", 90), at("J", "M18N", 300));

        Panel.Row row = Panel.train(essex, trains, NO_ALERTS, NOW);

        assertEquals("Brooklyn J", row.word);
        assertEquals("J M Z · Essex St · Manhattan 2 min", row.topLine);
    }

    @Test
    public void aFlippedStationLeadsWithItsOtherDirection() {
        List<Gtfs.Arrival> trains = Arrays.asList(at("D", "D22N", 120), at("B", "D22S", 50));

        Panel.Row row = Panel.train(station("grand").flipped(), trains, NO_ALERTS, NOW);

        assertEquals("Brooklyn B", row.word);
        assertEquals("B D · Grand St · Uptown 2 min", row.topLine);
    }

    @Test
    public void anActiveDelayReplacesTheOtherDirection() {
        List<Gtfs.Arrival> trains = Arrays.asList(at("D", "D22N", 120), at("B", "D22S", 50));
        List<Gtfs.Alert> alerts = Arrays.asList(alert("Delays",
                "Uptown [D][N] trains are running with delays after a disruptive person", NOW_S - 600, 0, "D/", "N/"));

        Panel.Row row = Panel.train(station("grand"), trains, alerts, NOW);

        assertEquals("B D · Grand St · Uptown delays", row.topLine);
    }

    @Test
    public void stationNoticesAndOtherStationsAlertsAreNotShown() {
        List<Gtfs.Alert> alerts = Arrays.asList(
                alert("Station Notice", "Enter East Broadway [F] at Rutgers St only", NOW_S - 60, 0, "F/F16"),
                alert("Planned - Stops Skipped", "Manhattan-bound [F] skips 14 St", NOW_S - 60, 0, "F/F14"));

        assertNull(Panel.alertTag(station("east-broadway"), alerts, NOW));
    }

    @Test
    public void aPlannedChangeAtThisStationIsShownWithoutPlanned() {
        List<Gtfs.Alert> alerts = Arrays.asList(alert("Planned - Stops Skipped",
                "In Manhattan, Brooklyn-bound [F] skips East Broadway", NOW_S - 60, NOW_S + 3600, "F/F16"));

        assertEquals("Brooklyn-bound stops skipped", Panel.alertTag(station("east-broadway"), alerts, NOW));
    }

    @Test
    public void anAlertOutsideItsActivePeriodIsNotShown() {
        List<Gtfs.Alert> alerts = new ArrayList<>();
        alerts.add(alert("Delays", "[F] trains are delayed", NOW_S - 7200, NOW_S - 3600, "F/"));
        alerts.add(alert("Suspended", "[F] trains are suspended tonight", NOW_S + 3600, NOW_S + 7200, "F/"));

        assertNull(Panel.alertTag(station("east-broadway"), alerts, NOW));
    }

    @Test
    public void theMostSevereAlertWins() {
        List<Gtfs.Alert> alerts = Arrays.asList(
                alert("Reduced Service", "[J] trains run every 10 minutes", NOW_S - 60, 0, "J/"),
                alert("Part Suspended", "[J][Z] trains are not running between Bowery and Broad St", NOW_S - 60, 0, "J/", "Z/"));

        assertEquals("Part suspended", Panel.alertTag(station("bowery"), alerts, NOW));
    }

    @Test
    public void anAlertWithoutATypeIsNotShown() {
        List<Gtfs.Alert> alerts = Arrays.asList(alert(null, "[J] something happened", NOW_S - 60, 0, "J/"));

        assertNull(Panel.alertTag(station("bowery"), alerts, NOW));
    }

    @Test
    public void minutesRoundUpTheWayTheLauncherCountsDown() {
        assertEquals(1, Panel.minutes(NOW + 20_000, NOW));
        assertEquals(1, Panel.minutes(NOW + 60_000, NOW));
        assertEquals(2, Panel.minutes(NOW + 61_000, NOW));
    }

    @Test
    public void theDefaultsWatchGrandStEastBroadwayAndBowery() {
        List<String> on = new ArrayList<>();
        for (Stations.Station s : Stations.all()) if (s.onByDefault) on.add(s.id);

        assertEquals(Arrays.asList("grand", "east-broadway", "bowery"), on);
        assertNotNull(station("delancey"));
        assertNotNull(station("essex"));
    }
}
