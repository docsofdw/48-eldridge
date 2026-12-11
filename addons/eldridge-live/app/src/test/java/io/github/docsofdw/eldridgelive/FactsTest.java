package io.github.docsofdw.eldridgelive;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;

/** A fact a minute over a small synthetic deck: today's on-this-day facts first, then the four tags in turn. */
public class FactsTest {
    private static final ZoneId NYC = ZoneId.of("America/New_York");
    private static final String HEADER = "tag\tdate\tyear\twhere\theadline\ttext\turl\n";
    private static final String DECK = "# A synthetic deck for the tests\n" + HEADER
            + "crime\t\t1903\tRivington St\tCrime one\tThe first crime fact.\thttps://example.org/c1\n"
            + "crime\t\t\t\tCrime two\tThe second crime fact.\thttps://example.org/c2\n"
            + "crime\t\t1912\t\tCrime three\tThe third crime fact.\thttps://example.org/c3\n"
            + "money\t\t1930\t54 Canal St\tMoney one\tThe first money fact.\thttps://example.org/m1\n"
            + "money\t\t\t\tMoney two\tThe second money fact.\thttps://example.org/m2\n"
            + "law\t04-12\t1878\tLudlow St\tBoss Tweed died in the Ludlow Street Jail\tTweed died in the jail.\thttps://example.org/l1\n"
            + "law\t04-12\t1900\t\tLaw on the same day\tAnother April 12 fact.\thttps://example.org/l2\n"
            + "law\t\t\t\tLaw three\tAn undated law fact.\thttps://example.org/l3\n"
            + "block\t\t\t\tBlock one\tThe first block fact.\thttps://example.org/b1\n"
            + "\n";
    private static final List<Facts.Fact> FACTS = Facts.parse(DECK);

    private static List<Facts.Fact> without(String tag) {
        List<Facts.Fact> out = new ArrayList<>();
        for (Facts.Fact f : FACTS) if (!f.tag.equals(tag)) out.add(f);
        return out;
    }

    @Test public void parseReadsTheRowsAndSkipsCommentsTheHeaderAndBadRows() {
        String bad = HEADER
                + "crime\t\t\t\tSix columns\tNo url\n"
                + "sports\t\t\t\tUnknown tag\tText.\thttps://example.org/x\n"
                + "law\t4-12\t\t\tShort date\tText.\thttps://example.org/x\n"
                + "law\t13-01\t\t\tNo such month\tText.\thttps://example.org/x\n"
                + "law\t\t78\t\tShort year\tText.\thttps://example.org/x\n"
                + "block\t\t\t\t\tNo headline.\thttps://example.org/x\n"
                + "block\t\t\t\tPlain http\tText.\thttp://example.org/x\n"
                + "block\t\t\t\t  Kept  \t  Trimmed.  \thttps://example.org/ok\n";
        List<Facts.Fact> parsed = Facts.parse(bad);
        assertEquals(1, parsed.size());
        assertEquals("Kept", parsed.get(0).headline);
        assertEquals("Trimmed.", parsed.get(0).text);
        assertEquals(9, FACTS.size());
        assertEquals("04-12", FACTS.get(5).date);
        assertEquals("Ludlow St", FACTS.get(5).where);
    }

    /** Home first read on 12 April at 8:00; the deck has two facts from 12 April. */
    private static final int EIGHT = 8 * 60;

    @Test public void todaysFactsFromThisDayComeFirstFromHomesFirstRead() {
        LocalDate day = LocalDate.of(2027, 4, 12);
        Facts.Pick first = Facts.at(FACTS, day, EIGHT, EIGHT);
        Facts.Pick second = Facts.at(FACTS, day, EIGHT + 1, EIGHT);
        assertTrue(first.onThisDay);
        assertTrue(second.onThisDay);
        assertNotEquals(first.fact.headline, second.fact.headline);
        assertEquals("04-12", first.fact.date);
        assertEquals("04-12", second.fact.date);
    }

    @Test public void twoFactsFromTheSameDayTakeTheLeadByYear() {
        Facts.Pick a = Facts.at(FACTS, LocalDate.of(2027, 4, 12), EIGHT, EIGHT);
        Facts.Pick b = Facts.at(FACTS, LocalDate.of(2028, 4, 12), EIGHT, EIGHT);
        assertNotEquals(a.fact.headline, b.fact.headline);
    }

    @Test public void afterThemTheMinutesTakeTheFourTagsInTurn() {
        LocalDate day = LocalDate.of(2027, 1, 1);
        for (int start = 0; start < 8; start++) {
            Set<String> tags = new HashSet<>();
            for (int i = 0; i < 4; i++) {
                Facts.Pick p = Facts.at(FACTS, day, EIGHT + start + i, EIGHT);
                assertTrue(!p.onThisDay);
                tags.add(p.fact.tag);
            }
            assertEquals("any four minutes in a row hold every tag", 4, tags.size());
        }
    }

    @Test public void theNextMinuteBringsAnotherFact() {
        LocalDate day = LocalDate.of(2027, 6, 3);
        for (int m = 0; m < 1439; m++) {
            assertNotEquals(Facts.at(FACTS, day, m, 0).fact.headline, Facts.at(FACTS, day, m + 1, 0).fact.headline);
        }
    }

    @Test public void theRotationRunsOnAcrossMidnight() {
        Facts.Pick lastOfDay = Facts.at(FACTS, LocalDate.of(2027, 6, 3), 1439, 0);
        Facts.Pick firstOfNext = Facts.at(FACTS, LocalDate.of(2027, 6, 4), 0, 0);
        assertNotEquals(lastOfDay.fact.tag, firstOfNext.fact.tag);
    }

    @Test public void everyFactOfATagShowsBeforeOneRepeats() {
        LocalDate day = LocalDate.of(2027, 1, 1);
        List<String> crime = new ArrayList<>();
        for (int m = EIGHT; crime.size() < 4; m++) {
            Facts.Pick p = Facts.at(FACTS, day, m, EIGHT);
            if (p.fact.tag.equals("crime")) crime.add(p.fact.headline);
        }
        assertEquals(3, new HashSet<>(crime.subList(0, 3)).size());
        assertEquals(crime.get(0), crime.get(3));
    }

    @Test public void theSameMinuteAlwaysGivesTheSameFact() {
        LocalDate day = LocalDate.of(2027, 6, 3);
        assertEquals(Facts.at(FACTS, day, 600, EIGHT).fact.headline,
                Facts.at(Facts.parse(DECK), day, 600, EIGHT).fact.headline);
    }

    @Test public void aTagWithNoFactsHandsItsMinuteToAnother() {
        List<Facts.Fact> deck = without("money");
        LocalDate day = LocalDate.of(2027, 1, 1);
        for (int i = 0; i < 8; i++) {
            Facts.Pick p = Facts.at(deck, day, EIGHT + i, EIGHT);
            assertNotNull(p);
            assertNotEquals("money", p.fact.tag);
        }
    }

    @Test public void anEmptyDeckGivesNothing() {
        assertNull(Facts.at(Collections.emptyList(), LocalDate.of(2027, 4, 12), EIGHT, EIGHT));
        assertNull(Facts.row(Collections.emptyList(), 0L, NYC, 0));
    }

    @Test public void theTopLineGivesTheTagTheYearAndThePlace() {
        assertEquals("Law · On this day, 1878 · Ludlow St", Facts.topLine(new Facts.Pick(FACTS.get(5), true)));
        assertEquals("Crime · 1903 · Rivington St", Facts.topLine(new Facts.Pick(FACTS.get(0), false)));
        assertEquals("Money · 1930 · 54 Canal St", Facts.topLine(new Facts.Pick(FACTS.get(3), false)));
        assertEquals("The block", Facts.topLine(new Facts.Pick(FACTS.get(8), false)));
        assertEquals("Crime", Facts.topLine(new Facts.Pick(FACTS.get(1), false)));
    }

    @Test public void theRowLastsTheDayAndCarriesThisMinutesFact() {
        ZonedDateTime eight = ZonedDateTime.of(2027, 4, 12, 8, 0, 20, 0, NYC);
        Panel.Row r = Facts.row(FACTS, eight.toInstant().toEpochMilli(), NYC, EIGHT);
        assertEquals(ZonedDateTime.of(2027, 4, 12, 0, 0, 0, 0, NYC).toInstant().toEpochMilli(), r.startMs);
        assertEquals(ZonedDateTime.of(2027, 4, 13, 0, 0, 0, 0, NYC).toInstant().toEpochMilli(), r.endMs);
        assertEquals(Facts.at(FACTS, LocalDate.of(2027, 4, 12), EIGHT, EIGHT).fact.headline, r.headline);
        assertTrue(r.topLine.startsWith("Law · On this day, "));
        assertEquals("", r.word);
        assertEquals("fact", r.source);

        Panel.Row later = Facts.row(FACTS, eight.plusMinutes(5).toInstant().toEpochMilli(), NYC, EIGHT);
        assertEquals(r.startMs, later.startMs);
        assertNotEquals(r.headline, later.headline);
    }

    @Test public void aDayWithAClockChangeStillEndsAtTheNextMidnight() {
        ZonedDateTime spring = ZonedDateTime.of(2027, 3, 14, 12, 0, 0, 0, NYC); // 23 hours long
        Panel.Row r = Facts.row(FACTS, spring.toInstant().toEpochMilli(), NYC, 0);
        assertEquals(23 * 3_600_000L, r.endMs - r.startMs);
    }
}
