package io.github.docsofdw.eldridgelive;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The stations this add-on watches, with stop IDs from the MTA's static GTFS (stops.txt) and directions read
 * from its trips: a direction is a set of route + stop-with-suffix pairs, because "N" is not one way for every
 * route. At Delancey St-Essex St a J "N" trip runs to Jamaica through Brooklyn while an M "N" trip runs to
 * Forest Hills through Manhattan.
 */
final class Stations {
    /** MTA line colours: the short bar beside the panel's top line. */
    static final int ORANGE = 0xFFFF6319; // B D F M
    static final int BROWN = 0xFF996633; // J Z

    static final class Direction {
        final String label;
        /** "route:stopId", e.g. "D:D22N". */
        final Set<String> keys;

        Direction(String label, String... keys) {
            this.label = label;
            this.keys = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(keys)));
        }

        boolean matches(Gtfs.Arrival a) {
            return keys.contains(a.route + ":" + a.stopId);
        }
    }

    static final class Station {
        final String id;
        final String name;
        /** The routes as the top line spells them: "B D". */
        final String lines;
        /** The stop without its direction suffix: "D22". */
        final String stop;
        final int colour;
        /** The direction the headline leads with; the other rides on the top line. */
        final Direction lead;
        final Direction other;
        final boolean onByDefault;

        Station(String id, String name, String lines, String stop, int colour, Direction lead, Direction other,
                boolean onByDefault) {
            this.id = id;
            this.name = name;
            this.lines = lines;
            this.stop = stop;
            this.colour = colour;
            this.lead = lead;
            this.other = other;
            this.onByDefault = onByDefault;
        }

        Set<String> routes() {
            return new LinkedHashSet<>(Arrays.asList(lines.split(" ")));
        }

        /** The same station leading with its other direction. */
        Station flipped() {
            return new Station(id, name, lines, stop, colour, other, lead, onByDefault);
        }
    }

    private static final List<Station> ALL = Collections.unmodifiableList(Arrays.asList(
            new Station("grand", "Grand St", "B D", "D22", ORANGE,
                    new Direction("Uptown", "B:D22N", "D:D22N"),
                    new Direction("Brooklyn", "B:D22S", "D:D22S"), true),
            new Station("east-broadway", "East Broadway", "F", "F16", ORANGE,
                    new Direction("Uptown", "F:F16N"),
                    new Direction("Brooklyn", "F:F16S"), true),
            new Station("bowery", "Bowery", "J Z", "M19", BROWN,
                    new Direction("Brooklyn", "J:M19N", "Z:M19N"),
                    new Direction("Downtown", "J:M19S", "Z:M19S"), true),
            new Station("delancey", "Delancey St", "F", "F15", ORANGE,
                    new Direction("Uptown", "F:F15N"),
                    new Direction("Brooklyn", "F:F15S"), false),
            new Station("essex", "Essex St", "J M Z", "M18", BROWN,
                    new Direction("Brooklyn", "J:M18N", "Z:M18N", "M:M18S"),
                    new Direction("Manhattan", "J:M18S", "Z:M18S", "M:M18N"), false)));

    private Stations() {
    }

    static List<Station> all() {
        return ALL;
    }
}
