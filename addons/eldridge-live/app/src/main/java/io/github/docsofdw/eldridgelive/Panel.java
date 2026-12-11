package io.github.docsofdw.eldridgelive;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The rows the launcher's panel under the clock rotates through (docs/modules.md, game_day): a small top line
 * and "word in N min". One row per station: the lead direction's next train is the headline, and the top line
 * carries either the most severe active alert or the other direction's next two trains.
 */
final class Panel {
    /** Trains further out than this are not worth a turn. */
    static final long LOOKAHEAD_MS = 90 * 60_000L;

    static final class Row {
        final String topLine;
        final String word;
        final long startMs;
        /** startMs + 1: the launcher shows "Live now" between start and end, and a train is never "live". */
        final long endMs;
        final int colour;
        /** "subway", "weather" or "fact"; not shown. */
        final String source;
        /** The big line in place of "word in N min" (docs/modules.md, the optional headline); empty for a countdown. */
        final String headline;

        Row(String topLine, String word, long startMs, int colour, String source) {
            this(topLine, word, startMs, startMs + 1, colour, source, "");
        }

        /** A row that is not a countdown: Home shows {@code headline} from {@code startMs} until {@code endMs}. */
        Row(String topLine, String headline, long startMs, long endMs, int colour, String source) {
            this(topLine, "", startMs, endMs, colour, source, headline);
        }

        private Row(String topLine, String word, long startMs, long endMs, int colour, String source, String headline) {
            this.topLine = topLine;
            this.word = word;
            this.startMs = startMs;
            this.endMs = endMs;
            this.colour = colour;
            this.source = source;
            this.headline = headline;
        }
    }

    /**
     * Alert types worth a line on Home, most severe first. "Planned - " versions rank after every live one.
     * Station notices, extra service and the like are left out.
     */
    private static final List<String> SEVERITY = Collections.unmodifiableList(java.util.Arrays.asList(
            "suspended", "part suspended", "severe delays", "delays", "some delays", "slow speeds",
            "multiple changes", "trains rerouted", "reroute", "stops skipped", "express to local",
            "local to express", "reduced service"));
    private static final String PLANNED = "planned - ";
    private static final Pattern DIRECTION =
            Pattern.compile("(?i)\\b(uptown|downtown|[a-z0-9.' ]*?[a-z0-9.']+-bound)\\s*\\[");

    private Panel() {
    }

    /** The station's row, or null when no train is due within the lookahead in either direction. */
    static Row train(Stations.Station s, List<Gtfs.Arrival> arrivals, List<Gtfs.Alert> alerts, long nowMs) {
        List<Gtfs.Arrival> lead = due(s.lead, arrivals, nowMs);
        List<Gtfs.Arrival> other = due(s.other, arrivals, nowMs);
        Stations.Direction headDir = s.lead;
        List<Gtfs.Arrival> head = lead;
        List<Gtfs.Arrival> rest = other;
        Stations.Direction restDir = s.other;
        if (lead.isEmpty()) {
            if (other.isEmpty()) return null;
            headDir = s.other;
            head = other;
            rest = Collections.emptyList();
        }
        Gtfs.Arrival next = head.get(0);
        StringBuilder top = new StringBuilder(s.lines).append(" · ").append(s.name);
        String tag = alertTag(s, alerts, nowMs);
        if (tag != null) {
            top.append(" · ").append(tag);
        } else if (!rest.isEmpty()) {
            top.append(" · ").append(restDir.label).append(' ').append(minutes(rest.get(0).atSec * 1000, nowMs));
            if (rest.size() > 1) top.append(", ").append(minutes(rest.get(1).atSec * 1000, nowMs));
            top.append(" min");
        }
        return new Row(top.toString(), headDir.label + " " + next.route, next.atSec * 1000, s.colour, "subway");
    }

    private static List<Gtfs.Arrival> due(Stations.Direction d, List<Gtfs.Arrival> arrivals, long nowMs) {
        List<Gtfs.Arrival> out = new ArrayList<>();
        for (Gtfs.Arrival a : arrivals) {
            long at = a.atSec * 1000;
            if (d.matches(a) && at > nowMs && at - nowMs <= LOOKAHEAD_MS) out.add(a);
        }
        out.sort((x, y) -> Long.compare(x.atSec, y.atSec));
        return out;
    }

    /**
     * The most severe active alert that touches this station - its line as a whole, or the line at this stop -
     * as a few words for the top line ("Uptown delays", "Part suspended"), or null.
     */
    static String alertTag(Stations.Station s, List<Gtfs.Alert> alerts, long nowMs) {
        long nowS = nowMs / 1000;
        Gtfs.Alert best = null;
        int bestRank = Integer.MAX_VALUE;
        for (Gtfs.Alert a : alerts) {
            int rank = rank(a.type);
            if (rank == Integer.MAX_VALUE || !active(a, nowS) || !touches(s, a)) continue;
            if (rank < bestRank) {
                best = a;
                bestRank = rank;
            }
        }
        if (best == null) return null;
        String type = best.type.toLowerCase(Locale.US);
        if (type.startsWith(PLANNED)) type = type.substring(PLANNED.length());
        Matcher m = DIRECTION.matcher(best.header);
        int bracket = best.header.indexOf('[');
        if (m.find() && (bracket < 0 || m.start() < bracket)) {
            return capitalise(m.group(1).trim()) + " " + type;
        }
        return capitalise(type);
    }

    private static final Map<String, Integer> RANKS = new HashMap<>();

    static {
        for (int i = 0; i < SEVERITY.size(); i++) {
            RANKS.put(SEVERITY.get(i), i);
            RANKS.put(PLANNED + SEVERITY.get(i), SEVERITY.size() + i);
        }
    }

    private static int rank(String type) {
        if (type == null) return Integer.MAX_VALUE;
        Integer r = RANKS.get(type.toLowerCase(Locale.US).trim());
        return r == null ? Integer.MAX_VALUE : r;
    }

    private static boolean active(Gtfs.Alert a, long nowS) {
        if (a.periods.isEmpty()) return true;
        for (long[] p : a.periods) {
            if (p[0] <= nowS && (p[1] == 0 || nowS < p[1])) return true;
        }
        return false;
    }

    /** "D/" (the line) or "D/D22" (the line here) or "/D22" (this station) count; another station does not. */
    private static boolean touches(Stations.Station s, Gtfs.Alert a) {
        for (String e : a.entities) {
            int slash = e.indexOf('/');
            String route = e.substring(0, slash);
            String stop = e.substring(slash + 1);
            if (stop.length() > s.stop.length()) stop = stop.substring(0, s.stop.length()); // "F16N" -> "F16"
            boolean routeOk = route.isEmpty() || s.routes().contains(route);
            boolean stopOk = stop.isEmpty() || stop.equals(s.stop);
            if (routeOk && stopOk) return true;
        }
        return false;
    }

    /** Whole minutes until {@code atMs}, rounded up and at least 1, as the launcher's countdown shows them. */
    static int minutes(long atMs, long nowMs) {
        long seconds = Math.max(0, (atMs - nowMs) / 1000);
        return (int) Math.max(1, (seconds + 59) / 60);
    }

    private static String capitalise(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
