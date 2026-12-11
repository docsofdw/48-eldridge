package io.github.docsofdw.eldridgelive;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What to fetch and when, and the rows Home gets, kept free of Android so the JVM tests can hold it. Nothing is
 * scheduled: a feed is fetched only when the launcher (or this add-on's screen) asks for the rows and that feed's
 * copy is stale, so nothing runs while Home is off screen.
 */
final class Live {
    /** Arrival predictions move by the minute; the launcher re-reads at most once a minute as trains arrive. */
    static final long TRAINS_TTL = 45_000L;
    static final long TRAINS_RETRY = 60_000L;
    static final long ALERTS_TTL = 5 * 60_000L;
    static final long WEATHER_TTL = 10 * 60_000L;
    static final long OTHER_RETRY = 5 * 60_000L;

    /** MTA GTFS-realtime feeds; they answer without an API key. B D F M share one feed, J Z another. */
    static final String BDFM = "https://api-endpoint.mta.info/Dataservice/mtagtfsfeeds/nyct%2Fgtfs-bdfm";
    static final String JZ = "https://api-endpoint.mta.info/Dataservice/mtagtfsfeeds/nyct%2Fgtfs-jz";
    static final String ALERTS = "https://api-endpoint.mta.info/Dataservice/mtagtfsfeeds/camsys%2Fsubway-alerts";

    /** A station's setting on this add-on's screen. */
    static final int OFF = 0;
    static final int ON = 1;
    /** On, leading with its other direction. */
    static final int FLIPPED = 2;

    static final class Feed {
        long okMs;
        long failMs;
        /** The last failure, for the screen; null after a success. */
        String error;
    }

    private Live() {
    }

    static boolean due(Feed f, long nowMs, long ttl, long retry) {
        return nowMs - f.okMs >= ttl && nowMs - f.failMs >= retry;
    }

    /** The feeds that carry these routes, in the order the routes first need them. */
    static Set<String> feedsFor(Set<String> routes) {
        Set<String> out = new LinkedHashSet<>();
        for (String r : routes) {
            switch (r) {
                case "B":
                case "D":
                case "F":
                case "M":
                    out.add(BDFM);
                    break;
                case "J":
                case "Z":
                    out.add(JZ);
                    break;
                default:
                    break;
            }
        }
        return out;
    }

    /** The stations that are on, in their list order, each leading with the direction its setting picks. */
    static List<Stations.Station> effective(List<Stations.Station> all, Map<String, Integer> states) {
        List<Stations.Station> out = new ArrayList<>();
        for (Stations.Station s : all) {
            Integer state = states.get(s.id);
            int st = state == null ? (s.onByDefault ? ON : OFF) : state;
            if (st == ON) out.add(s);
            else if (st == FLIPPED) out.add(s.flipped());
        }
        return out;
    }

    /** The fact changes on the minute; the tick that tells Home lands this long after, clear of the boundary. */
    static final long TICK_LATE_MS = 300L;
    /** Home re-reads on every tick, so a quiet spell longer than this means it is off screen and the tick stops. */
    static final long HOME_QUIET_MS = 90_000L;

    /** Milliseconds from {@code nowMs} to just after the next minute starts. */
    static long untilNextMinute(long nowMs) {
        return 60_000L - Math.floorMod(nowMs, 60_000L) + TICK_LATE_MS;
    }

    /**
     * The launcher's clock screensaver asks with the selection "headline": only the fact, and nothing fetched or
     * ticked for it, so a screensaver left up all night does not pull the train feeds every minute.
     */
    static boolean factsOnly(String selection) {
        return "headline".equals(selection);
    }

    /** Whether Home read the panel recently enough that it is still on screen and listening. */
    static boolean homeReading(long lastReadMs, long nowMs) {
        return lastReadMs > 0 && nowMs - lastReadMs < HOME_QUIET_MS;
    }

    /** Home's rows, soonest first as docs/modules.md asks; {@code fact} is today's fact row, or null when it is off. */
    static List<Panel.Row> rows(List<Stations.Station> stations, boolean weatherOn, List<Gtfs.Arrival> trains,
            List<Gtfs.Alert> alerts, Weather.Now weather, Panel.Row fact, long nowMs, ZoneId zone) {
        List<Panel.Row> out = new ArrayList<>();
        if (fact != null) out.add(fact);
        for (Stations.Station s : stations) {
            Panel.Row r = Panel.train(s, trains, alerts, nowMs);
            if (r != null) out.add(r);
        }
        if (weatherOn) {
            Panel.Row r = Weather.row(weather, nowMs, zone);
            if (r != null) out.add(r);
        }
        out.sort((a, b) -> Long.compare(a.startMs, b.startMs));
        return out;
    }
}
