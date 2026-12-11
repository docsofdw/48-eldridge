package io.github.docsofdw.eldridgelive;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The facts on Home: a new one each minute from the deck in assets/facts.tsv, with no network. Each day starts,
 * from the first minute Home reads the panel, with the facts from this day in history; after them the minutes take
 * the four tags in turn (crime, money, law, the block), so any four minutes in a row hold all four, and each tag
 * shows every one of its facts before one repeats. The fact depends only on the day and the minute (and, for the
 * first ones, the minute Home first read that day), so it is the same after a restart.
 */
final class Facts {
    static final String[] TAGS = {"crime", "money", "law", "block"};
    private static final String[] LABELS = {"Crime", "Money", "Law", "The block"};
    private static final int[] COLOURS = {0xFFE0533D, 0xFF4CAF7A, 0xFFC9A646, 0xFF9AA5B1};
    private static final Pattern DATE = Pattern.compile("(0[1-9]|1[0-2])-(0[1-9]|[12][0-9]|3[01])");
    private static final Pattern YEAR = Pattern.compile("[0-9]{4}");

    static final class Fact {
        final String tag;
        /** "MM-DD" of the event, or empty. */
        final String date;
        /** Four digits, or empty. */
        final String year;
        /** A short place for the top line, or empty. */
        final String where;
        /** Home's big line: the fact at a glance. */
        final String headline;
        /** The fact in one or two sentences, for the card's screen. */
        final String text;
        /** Where it can be checked. Never handed to Home. */
        final String url;

        Fact(String tag, String date, String year, String where, String headline, String text, String url) {
            this.tag = tag;
            this.date = date;
            this.year = year;
            this.where = where;
            this.headline = headline;
            this.text = text;
            this.url = url;
        }
    }

    static final class Pick {
        final Fact fact;
        /** The fact happened on this day of the year. */
        final boolean onThisDay;

        Pick(Fact fact, boolean onThisDay) {
            this.fact = fact;
            this.onThisDay = onThisDay;
        }
    }

    private Facts() {
    }

    /**
     * The deck: one fact per line as tag, date, year, where, headline, text, url, separated by tabs. Lines that
     * start with '#', the header line and rows that break a rule (an unknown tag, a date or year in another form,
     * an empty headline or text, a link that is not https) are skipped.
     */
    static List<Fact> parse(String tsv) {
        List<Fact> out = new ArrayList<>();
        for (String line : tsv.split("\n")) {
            if (line.trim().isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split("\t", -1);
            if (f.length != 7) continue;
            for (int i = 0; i < f.length; i++) f[i] = f[i].trim();
            if (tagIndex(f[0]) < 0) continue;
            if (!f[1].isEmpty() && !DATE.matcher(f[1]).matches()) continue;
            if (!f[2].isEmpty() && !YEAR.matcher(f[2]).matches()) continue;
            if (f[4].isEmpty() || f[5].isEmpty() || !f[6].startsWith("https://")) continue;
            out.add(new Fact(f[0], f[1], f[2], f[3], f[4], f[5], f[6]));
        }
        return out;
    }

    /**
     * The fact for {@code minute} (0 to 1439) of {@code day}, or null for an empty deck. {@code firstMinute} is when
     * Home first read the panel that day: the facts from this day in history take the minutes from there, a different
     * one leading each year, so the first fact of the day is one of them.
     */
    static Pick at(List<Fact> deck, LocalDate day, int minute, int firstMinute) {
        if (deck.isEmpty()) return null;
        String today = String.format(Locale.US, "%02d-%02d", day.getMonthValue(), day.getDayOfMonth());
        List<Fact> thisDay = new ArrayList<>();
        for (Fact f : deck) if (f.date.equals(today)) thisDay.add(f);
        int since = minute - firstMinute;
        if (since >= 0 && since < thisDay.size()) {
            List<Fact> order = shuffled(thisDay);
            return new Pick(order.get(Math.floorMod(day.getYear() + since, order.size())), true);
        }
        // One stream across days: a day is 1440 minutes, a multiple of the four tags, so the tags keep their turn.
        long position = day.toEpochDay() * 1440 + minute;
        int slot = (int) Math.floorMod(position, TAGS.length);
        long round = Math.floorDiv(position, TAGS.length);
        for (int i = 0; i < TAGS.length; i++) {
            // A tag with no facts hands its minute to the next one.
            String tag = TAGS[(slot + i) % TAGS.length];
            List<Fact> ofTag = new ArrayList<>();
            for (Fact f : deck) if (f.tag.equals(tag)) ofTag.add(f);
            if (ofTag.isEmpty()) continue;
            Fact f = shuffled(ofTag).get((int) Math.floorMod(round, ofTag.size()));
            return new Pick(f, f.date.equals(today));
        }
        return null;
    }

    /** "Law · On this day, 1878 · Ludlow St": the tag, then the year and the place when the fact has them. */
    static String topLine(Pick p) {
        StringBuilder s = new StringBuilder(LABELS[tagIndex(p.fact.tag)]);
        if (p.onThisDay) {
            s.append(" · On this day");
            if (!p.fact.year.isEmpty()) s.append(", ").append(p.fact.year);
        } else if (!p.fact.year.isEmpty()) {
            s.append(" · ").append(p.fact.year);
        }
        if (!p.fact.where.isEmpty()) s.append(" · ").append(p.fact.where);
        return s.toString();
    }

    /**
     * Home's fact row: this minute's fact, for a row that runs from this midnight to the next in {@code zone}, so the
     * launcher keeps the turn while the add-on swaps its text each minute (LiveProvider); null for an empty deck.
     */
    static Panel.Row row(List<Fact> deck, long nowMs, ZoneId zone, int firstMinute) {
        ZonedDateTime now = java.time.Instant.ofEpochMilli(nowMs).atZone(zone);
        LocalDate day = now.toLocalDate();
        Pick p = at(deck, day, now.getHour() * 60 + now.getMinute(), firstMinute);
        if (p == null) return null;
        ZonedDateTime start = day.atStartOfDay(zone);
        ZonedDateTime end = day.plusDays(1).atStartOfDay(zone);
        return new Panel.Row(topLine(p), p.fact.headline, start.toInstant().toEpochMilli(),
                end.toInstant().toEpochMilli(), COLOURS[tagIndex(p.fact.tag)], "fact");
    }

    private static int tagIndex(String tag) {
        for (int i = 0; i < TAGS.length; i++) if (TAGS[i].equals(tag)) return i;
        return -1;
    }

    /**
     * A fixed order that is not the deck's: the deck is written in topic runs, and without this the same topic
     * would come back on every turn of its tag. Hashing the headline keeps the order the same on every TV.
     */
    private static List<Fact> shuffled(List<Fact> facts) {
        List<Fact> out = new ArrayList<>(facts);
        Collections.sort(out, Comparator.comparingLong((Fact f) -> fnv(f.headline)).thenComparing(f -> f.headline));
        return out;
    }

    /** FNV-1a, 32 bits: spreads near-identical headlines further apart than String.hashCode does. */
    private static long fnv(String s) {
        long h = 0x811C9DC5L;
        for (int i = 0; i < s.length(); i++) {
            h ^= s.charAt(i);
            h = (h * 0x01000193L) & 0xFFFFFFFFL;
        }
        return h;
    }
}
