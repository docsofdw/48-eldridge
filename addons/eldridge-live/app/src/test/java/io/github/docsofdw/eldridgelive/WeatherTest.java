package io.github.docsofdw.eldridgelive;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

/** Synthetic Open-Meteo answers in src/test/resources: Dec 11, 12:15 EST, sunrise 07:12, sunset 16:29. */
public class WeatherTest {
    private static final ZoneId NYC = ZoneId.of("America/New_York");
    private static final long B = 1_797_009_300L; // 12:15 EST, the fixtures' current slot
    private static final long NOW = (B + 300) * 1000; // 12:20 EST
    private static final long SUNSET = 1_797_024_540L * 1000; // 16:29 EST
    private static final long SUNRISE_TOMORROW = 1_797_077_580L * 1000; // 07:13 EST

    private static String fixture(String name) throws IOException {
        try (InputStream in = WeatherTest.class.getClassLoader().getResourceAsStream(name)) {
            if (in == null) throw new IOException("missing fixture " + name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static Panel.Row row(String json, long nowMs) throws JSONException {
        return Weather.row(Weather.parse(json), nowMs, NYC);
    }

    @Test
    public void aDryAfternoonCountsDownToSunset() throws Exception {
        Panel.Row r = row(fixture("weather-dry.json"), NOW);

        assertEquals("48° · Clear", r.topLine);
        assertEquals("Sunset", r.word);
        assertEquals(SUNSET, r.startMs);
        assertEquals(r.startMs + 1, r.endMs);
    }

    @Test
    public void afterSunsetItCountsDownToTomorrowsSunrise() throws Exception {
        long evening = SUNSET + 30 * 60_000L;

        Panel.Row r = row(fixture("weather-dry.json"), evening);

        assertEquals("Sunrise", r.word);
        assertEquals(SUNRISE_TOMORROW, r.startMs);
    }

    @Test
    public void rainWithinTheHourIsWarnedFromWhenItStarts() throws Exception {
        // The 13:00 value is the rain of 12:45-13:00, so it starts at 12:45: 25 minutes from 12:20.
        Panel.Row r = row(fixture("weather-rain-soon.json"), NOW);

        assertEquals("Light rain from 12:45 · 46°", r.topLine);
        assertEquals("Rain", r.word);
        assertEquals((B + 1800) * 1000, r.startMs);
        assertEquals(25, Panel.minutes(r.startMs, NOW));
    }

    @Test
    public void rainMoreThanAnHourOutIsNotAWarningYet() throws Exception {
        JSONObject j = new JSONObject(fixture("weather-rain-soon.json"));
        // Push the rain to the 13:45 value (13:30-13:45): 70 minutes from 12:20.
        j.getJSONObject("minutely_15").put("precipitation", new org.json.JSONArray(
                new double[] {0, 0, 0, 0, 0, 0, 0.6, 0.4}));

        Panel.Row r = row(j.toString(), NOW);

        assertEquals("Sunset", r.word);
        assertTrue(r.topLine.startsWith("46° · "));
    }

    @Test
    public void whileItRainsItCountsDownToTheDryBreak() throws Exception {
        Panel.Row r = row(fixture("weather-raining.json"), NOW);

        assertEquals("Rain now · 45°", r.topLine);
        assertEquals("Dry", r.word);
        assertEquals((B + 1800) * 1000, r.startMs);
    }

    @Test
    public void rainWithNoDryBreakInSightFallsBackToTheSun() throws Exception {
        JSONObject j = new JSONObject(fixture("weather-raining.json"));
        j.getJSONObject("minutely_15").put("precipitation", new org.json.JSONArray(
                new double[] {0.6, 0.7, 0.6, 0.5, 0.4, 0.4, 0.3, 0.3}));

        Panel.Row r = row(j.toString(), NOW);

        assertEquals("Rain now · 45°", r.topLine);
        assertEquals("Sunset", r.word);
    }

    @Test
    public void snowIsCalledSnow() throws Exception {
        Panel.Row r = row(fixture("weather-snow-soon.json"), NOW);

        assertEquals("Snow from 12:30 · 31°", r.topLine);
        assertEquals("Snow", r.word);
        assertEquals(10, Panel.minutes(r.startMs, NOW));
    }

    @Test
    public void heavyRainIsCalledHeavy() throws Exception {
        JSONObject j = new JSONObject(fixture("weather-rain-soon.json"));
        j.getJSONObject("minutely_15").put("precipitation", new org.json.JSONArray(
                new double[] {0, 0, 0, 2.4, 3.1, 1.0, 0, 0}));

        assertEquals("Heavy rain from 12:45 · 46°", row(j.toString(), NOW).topLine);
    }

    @Test
    public void anAnswerWithoutATemperatureGivesNoRow() throws Exception {
        JSONObject j = new JSONObject(fixture("weather-dry.json"));
        j.getJSONObject("current").remove("temperature_2m");

        assertNull(row(j.toString(), NOW));
    }

    @Test
    public void somethingThatIsNotJsonIsRefused() {
        try {
            Weather.parse("<html>rate limited</html>");
            fail("not JSON must throw");
        } catch (JSONException expected) {
            // the last good forecast stays
        }
    }

    @Test
    public void theRequestAsksForWhatTheRowReads() {
        String url = Weather.url(40.71, -74.01);

        assertTrue(url.startsWith("https://api.open-meteo.com/v1/forecast?latitude=40.71&longitude=-74.01&"));
        for (String part : new String[] {"current=temperature_2m,weather_code,precipitation",
                "minutely_15=precipitation,snowfall", "daily=sunrise,sunset", "temperature_unit=fahrenheit",
                "timeformat=unixtime"}) {
            assertTrue(part, url.contains(part));
        }
    }

    @Test
    public void weatherCodesReadAsWords() {
        assertEquals("Clear", Weather.condition(0));
        assertEquals("Partly cloudy", Weather.condition(2));
        assertEquals("Cloudy", Weather.condition(3));
        assertEquals("Fog", Weather.condition(45));
        assertEquals("Drizzle", Weather.condition(53));
        assertEquals("Rain", Weather.condition(63));
        assertEquals("Snow", Weather.condition(73));
        assertEquals("Showers", Weather.condition(81));
        assertEquals("Thunderstorms", Weather.condition(95));
    }
}
