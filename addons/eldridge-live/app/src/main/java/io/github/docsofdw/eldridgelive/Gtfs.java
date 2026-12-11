package io.github.docsofdw.eldridgelive;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The parts of the MTA's GTFS-realtime feeds this add-on shows: arrivals at the watched stops, and the service
 * alerts on the watched lines. Field numbers are gtfs-realtime.proto's; the alert type is the MTA's Mercury
 * extension (field 1001 on Alert, its alert_type in field 3), e.g. "Delays" or "Planned - Stops Skipped".
 */
final class Gtfs {
    /** One train due at a stop. stopId keeps its direction suffix: "D22N" is Grand St, northbound. */
    static final class Arrival {
        final String route;
        final String stopId;
        final long atSec;

        Arrival(String route, String stopId, long atSec) {
            this.route = route;
            this.stopId = stopId;
            this.atSec = atSec;
        }
    }

    /** A service alert. Entities are "route/stop" ("D/" the whole line, "/F12" one station, "J/J27" both). */
    static final class Alert {
        final String type;
        final String header;
        final List<long[]> periods = new ArrayList<>();
        final List<String> entities = new ArrayList<>();

        Alert(String type, String header) {
            this.type = type;
            this.header = header;
        }
    }

    private Gtfs() {
    }

    /** Arrivals at the given stops (no direction suffix: "D22"), leaving out trains that end there. */
    static List<Arrival> arrivals(byte[] feed, Set<String> stops) throws IOException {
        List<Arrival> out = new ArrayList<>();
        Proto msg = new Proto(feed);
        while (msg.next()) {
            if (msg.field() != 2) {
                msg.skip();
                continue;
            }
            Proto entity = msg.message();
            while (entity.next()) {
                if (entity.field() == 3) tripUpdate(entity.message(), stops, out);
                else entity.skip();
            }
        }
        return out;
    }

    private static void tripUpdate(Proto update, Set<String> stops, List<Arrival> out) throws IOException {
        String route = "";
        List<Arrival> mine = new ArrayList<>();
        String lastStop = null;
        while (update.next()) {
            if (update.field() == 1) {
                Proto trip = update.message();
                while (trip.next()) {
                    if (trip.field() == 5) route = trip.string();
                    else trip.skip();
                }
            } else if (update.field() == 2) {
                Proto stu = update.message();
                String stopId = null;
                long arrival = 0;
                long departure = 0;
                while (stu.next()) {
                    int f = stu.field();
                    if (f == 4) stopId = stu.string();
                    else if (f == 2) arrival = eventTime(stu.message());
                    else if (f == 3) departure = eventTime(stu.message());
                    else stu.skip();
                }
                if (stopId == null) continue;
                lastStop = stopId;
                long at = arrival > 0 ? arrival : departure;
                if (at > 0 && stopId.length() > 1 && stops.contains(stopId.substring(0, stopId.length() - 1))) {
                    mine.add(new Arrival(null, stopId, at));
                }
            } else {
                update.skip();
            }
        }
        for (Arrival a : mine) {
            if (a.stopId.equals(lastStop)) continue; // the train ends here
            out.add(new Arrival(route, a.stopId, a.atSec));
        }
    }

    private static long eventTime(Proto event) throws IOException {
        long time = 0;
        while (event.next()) {
            if (event.field() == 2) time = event.varint();
            else event.skip();
        }
        return time;
    }

    /** Alerts that name at least one of the given routes in an informed entity. */
    static List<Alert> alerts(byte[] feed, Set<String> routes) throws IOException {
        List<Alert> out = new ArrayList<>();
        Proto msg = new Proto(feed);
        while (msg.next()) {
            if (msg.field() != 2) {
                msg.skip();
                continue;
            }
            Proto entity = msg.message();
            while (entity.next()) {
                if (entity.field() != 5) {
                    entity.skip();
                    continue;
                }
                Alert a = alert(entity.message());
                for (String e : a.entities) {
                    if (routes.contains(e.substring(0, e.indexOf('/')))) {
                        out.add(a);
                        break;
                    }
                }
            }
        }
        return out;
    }

    private static Alert alert(Proto alert) throws IOException {
        String type = null;
        String header = "";
        List<long[]> periods = new ArrayList<>();
        List<String> entities = new ArrayList<>();
        while (alert.next()) {
            int f = alert.field();
            if (f == 1) {
                Proto range = alert.message();
                long start = 0;
                long end = 0;
                while (range.next()) {
                    if (range.field() == 1) start = range.varint();
                    else if (range.field() == 2) end = range.varint();
                    else range.skip();
                }
                periods.add(new long[] {start, end});
            } else if (f == 5) {
                Proto sel = alert.message();
                String route = "";
                String stop = "";
                while (sel.next()) {
                    if (sel.field() == 2) route = sel.string();
                    else if (sel.field() == 5) stop = sel.string();
                    else sel.skip();
                }
                if (!route.isEmpty() || !stop.isEmpty()) entities.add(route + "/" + stop);
            } else if (f == 10) {
                header = english(alert.message());
            } else if (f == 1001) {
                Proto mercury = alert.message();
                while (mercury.next()) {
                    if (mercury.field() == 3) type = mercury.string();
                    else mercury.skip();
                }
            } else {
                alert.skip();
            }
        }
        Alert a = new Alert(type, header);
        a.periods.addAll(periods);
        a.entities.addAll(entities);
        return a;
    }

    /** The plain-text English translation; the MTA also sends an "en-html" one. */
    private static String english(Proto translated) throws IOException {
        String fallback = "";
        while (translated.next()) {
            if (translated.field() != 1) {
                translated.skip();
                continue;
            }
            Proto t = translated.message();
            String text = "";
            String lang = "";
            while (t.next()) {
                if (t.field() == 1) text = t.string();
                else if (t.field() == 2) lang = t.string();
                else t.skip();
            }
            if (lang.equals("en") || lang.isEmpty()) return text;
            if (fallback.isEmpty() && !lang.endsWith("html")) fallback = text;
        }
        return fallback;
    }
}
