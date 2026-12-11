package io.github.docsofdw.eldridgelive;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

/** The deck the APK ships, assets/facts.tsv: every row is read, fits Home and the card's screen, and none repeats. */
public class DeckTest {
    private static String deck() throws IOException {
        return new String(Files.readAllBytes(Paths.get("src/main/assets/facts.tsv")), StandardCharsets.UTF_8);
    }

    @Test public void everyRowOfTheDeckIsRead() throws IOException {
        String text = deck();
        int lines = 0;
        for (String line : text.split("\n")) {
            if (line.trim().isEmpty() || line.startsWith("#") || line.startsWith("tag\t")) continue;
            lines++;
        }
        assertEquals("a row the parser skips never shows: fix its tag, date, year or link", lines,
                Facts.parse(text).size());
    }

    @Test public void everyFactFitsHomeAndTheScreen() throws IOException {
        for (Facts.Fact f : Facts.parse(deck())) {
            assertTrue("headline over 44 characters, one line on Home: " + f.headline, f.headline.length() <= 44);
            assertTrue("text over 160 characters: " + f.text, f.text.length() <= 160);
            assertTrue("place over 24 characters: " + f.where, f.where.length() <= 24);
            assertTrue("the headline ends with a period: " + f.headline, !f.headline.endsWith("."));
        }
    }

    @Test public void noFactRepeats() throws IOException {
        Set<String> headlines = new HashSet<>();
        Set<String> texts = new HashSet<>();
        for (Facts.Fact f : Facts.parse(deck())) {
            assertTrue("headline twice: " + f.headline, headlines.add(f.headline.toLowerCase()));
            assertTrue("text twice: " + f.text, texts.add(f.text.toLowerCase()));
        }
    }

    @Test public void everyTagHasEnoughForAMix() throws IOException {
        Map<String, Integer> count = new HashMap<>();
        for (Facts.Fact f : Facts.parse(deck())) count.merge(f.tag, 1, Integer::sum);
        List<String> short_ = new ArrayList<>();
        for (String tag : Facts.TAGS) if (count.getOrDefault(tag, 0) < 20) short_.add(tag);
        assertTrue("tags with fewer than 20 facts: " + short_, short_.isEmpty());
    }
}
