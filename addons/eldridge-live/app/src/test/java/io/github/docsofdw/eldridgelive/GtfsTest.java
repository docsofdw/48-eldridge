package io.github.docsofdw.eldridgelive;

import static io.github.docsofdw.eldridgelive.ProtoWriter.alert;
import static io.github.docsofdw.eldridgelive.ProtoWriter.feed;
import static io.github.docsofdw.eldridgelive.ProtoWriter.trip;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;

public class GtfsTest {
    private static final Set<String> STOPS = new HashSet<>(Arrays.asList("D22", "F16", "M19"));
    private static final long T = 1_765_000_000L;

    @Test
    public void keepsOnlyTheWatchedStopsWithTheirDirection() throws IOException {
        byte[] bytes = feed(
                trip("d1", "D", "D24N", T + 60, "D22N", T + 180, "D21N", T + 300),
                trip("f1", "F", "F14S", T + 30, "F16S", T + 240, "F18S", T + 400)).toBytes();

        List<Gtfs.Arrival> got = Gtfs.arrivals(bytes, STOPS);

        assertEquals(2, got.size());
        assertEquals("D", got.get(0).route);
        assertEquals("D22N", got.get(0).stopId);
        assertEquals(T + 180, got.get(0).atSec);
        assertEquals("F16S", got.get(1).stopId);
    }

    @Test
    public void aTrainThatEndsAtTheStopIsNotOneToCatch() throws IOException {
        // Some M trips end at Delancey St-Essex St; a terminating train takes nobody anywhere.
        Set<String> essex = new HashSet<>(Arrays.asList("M18"));
        byte[] bytes = feed(
                trip("m-ends", "M", "M16N", T + 60, "M18N", T + 200),
                trip("m-goes", "M", "M18N", T + 400, "M20N", T + 500)).toBytes();

        List<Gtfs.Arrival> got = Gtfs.arrivals(bytes, essex);

        assertEquals(1, got.size());
        assertEquals(T + 400, got.get(0).atSec);
    }

    @Test
    public void stepsOverFieldsItDoesNotKnow() throws IOException {
        ProtoWriter odd = trip("b1", "B", "D22S", T + 90, "R30S", T + 300)
                .fixed64(77, 123456789L).fixed32(78, 42).varint(79, 1).string(80, "future field");
        byte[] bytes = feed(odd).toBytes();

        List<Gtfs.Arrival> got = Gtfs.arrivals(bytes, STOPS);

        assertEquals(1, got.size());
        assertEquals("B", got.get(0).route);
    }

    @Test
    public void aTruncatedFeedIsRefusedNotHalfRead() {
        byte[] whole = feed(trip("d1", "D", "D22N", T + 180)).toBytes();
        byte[] cut = Arrays.copyOf(whole, whole.length - 5);
        try {
            Gtfs.arrivals(cut, STOPS);
            fail("a truncated feed must throw");
        } catch (IOException expected) {
            // the last good copy stays on screen
        }
    }

    @Test
    public void readsAnAlertWithItsMercuryType() throws IOException {
        byte[] bytes = feed(alert("a1", "Delays", "Uptown [D][N] trains are running with delays",
                new long[] {T - 600, 0}, "D/", "N/")).toBytes();

        List<Gtfs.Alert> got = Gtfs.alerts(bytes, new HashSet<>(Arrays.asList("B", "D")));

        assertEquals(1, got.size());
        Gtfs.Alert a = got.get(0);
        assertEquals("Delays", a.type);
        assertEquals("Uptown [D][N] trains are running with delays", a.header);
        assertEquals(T - 600, a.periods.get(0)[0]);
        assertEquals(0, a.periods.get(0)[1]);
        assertTrue(a.entities.contains("D/"));
    }

    @Test
    public void alertsOnOtherLinesAreLeftOut() throws IOException {
        byte[] bytes = feed(
                alert("a1", "Delays", "[A] trains are delayed", new long[] {T, 0}, "A/"),
                alert("a2", "Station Notice", "Enter 5 Av/53 St [E][F] at 5 Av", new long[] {T, 0}, "F/F12")).toBytes();

        List<Gtfs.Alert> got = Gtfs.alerts(bytes, new HashSet<>(Arrays.asList("F")));

        assertEquals(1, got.size());
        assertEquals("F/F12", got.get(0).entities.get(0));
    }

    @Test
    public void anAlertWithoutTheExtensionHasNoType() throws IOException {
        byte[] bytes = feed(alert("a1", null, "[J] trains run every 10 minutes", new long[] {T, 0}, "J/")).toBytes();

        List<Gtfs.Alert> got = Gtfs.alerts(bytes, new HashSet<>(Arrays.asList("J")));

        assertNull(got.get(0).type);
    }
}
