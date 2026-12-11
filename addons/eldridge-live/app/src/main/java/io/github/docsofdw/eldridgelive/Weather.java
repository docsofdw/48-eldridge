package io.github.docsofdw.eldridgelive;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The weather turn, from Open-Meteo (no key): the temperature and sky, a warning when rain or snow starts within
 * the hour, a countdown to the dry break while it falls, and otherwise the next sunset or sunrise. Open-Meteo's
 * 15-minute values are the total of the 15 minutes before their timestamp, so a wet 13:00 value means rain from
 * 12:45.
 */
final class Weather {
    /** Below this, a 15-minute total is dry. */
    static final double WET_MM = 0.1;
    static final double RAIN_MM = 0.5;
    static final double HEAVY_MM = 2.0;
    static final long SLOT_MS = 15 * 60_000L;
    static final long WARN_MS = 60 * 60_000L;

    static final int RAIN_BLUE = 0xFF5AA0E6;
    static final int SUNSET_AMBER = 0xFFE8A33D;
    static final int SUNRISE_PALE = 0xFF9FB4D9;

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("h:mm", Locale.US);

    static final class Now {
        Double tempF;
        int code;
        double precipNow;
        long[] slotEndMs = new long[0];
        double[] precip = new double[0];
        double[] snow = new double[0];
        long[] sunriseMs = new long[0];
        long[] sunsetMs = new long[0];
    }

    private Weather() {
    }

    /** The request for one place, in Fahrenheit and Unix seconds. Two decimals is about a kilometre. */
    static String url(double lat, double lon) {
        return String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f"
                + "&current=temperature_2m,weather_code,precipitation"
                + "&minutely_15=precipitation,snowfall&forecast_minutely_15=8"
                + "&daily=sunrise,sunset&forecast_days=2"
                + "&temperature_unit=fahrenheit&timeformat=unixtime&timezone=UTC", lat, lon);
    }

    static Now parse(String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        Now w = new Now();
        JSONObject current = root.optJSONObject("current");
        if (current != null) {
            if (current.has("temperature_2m") && !current.isNull("temperature_2m")) {
                w.tempF = current.getDouble("temperature_2m");
            }
            w.code = current.optInt("weather_code", 0);
            w.precipNow = current.optDouble("precipitation", 0);
        }
        JSONObject m = root.optJSONObject("minutely_15");
        if (m != null) {
            w.slotEndMs = millis(m.optJSONArray("time"));
            w.precip = doubles(m.optJSONArray("precipitation"), w.slotEndMs.length);
            w.snow = doubles(m.optJSONArray("snowfall"), w.slotEndMs.length);
        }
        JSONObject daily = root.optJSONObject("daily");
        if (daily != null) {
            w.sunriseMs = millis(daily.optJSONArray("sunrise"));
            w.sunsetMs = millis(daily.optJSONArray("sunset"));
        }
        return w;
    }

    /** The weather turn, or null without a temperature or anything to count down to. */
    static Panel.Row row(Now w, long nowMs, ZoneId zone) {
        if (w == null || w.tempF == null) return null;
        String temp = Math.round(w.tempF) + "°";
        int current = currentSlot(w, nowMs);
        boolean wetNow = w.precipNow >= WET_MM || (current >= 0 && w.precip[current] >= WET_MM);
        if (wetNow) {
            boolean slotWet = current >= 0 && w.precip[current] >= WET_MM;
            String what = kind(slotWet ? w.precip[current] : w.precipNow, current >= 0 ? w.snow[current] : 0);
            String top = what + " now · " + temp;
            for (int i = Math.max(0, current + 1); i < w.slotEndMs.length; i++) {
                if (w.precip[i] < WET_MM) {
                    long start = Math.max(w.slotEndMs[i] - SLOT_MS, nowMs + 60_000L);
                    return new Panel.Row(top, "Dry", start, RAIN_BLUE, "weather");
                }
            }
            return sun(w, nowMs, top);
        }
        for (int i = 0; i < w.slotEndMs.length; i++) {
            long start = w.slotEndMs[i] - SLOT_MS;
            if (start <= nowMs || start - nowMs > WARN_MS) continue;
            if (w.precip[i] >= WET_MM) {
                String what = kind(w.precip[i], w.snow[i]);
                String top = what + " from " + CLOCK.format(Instant.ofEpochMilli(start).atZone(zone)) + " · " + temp;
                return new Panel.Row(top, w.snow[i] > 0 ? "Snow" : "Rain", start, RAIN_BLUE, "weather");
            }
        }
        return sun(w, nowMs, temp + " · " + condition(w.code));
    }

    /** The slot whose 15 minutes hold now, or -1. */
    private static int currentSlot(Now w, long nowMs) {
        for (int i = 0; i < w.slotEndMs.length; i++) {
            if (w.slotEndMs[i] - SLOT_MS <= nowMs && nowMs < w.slotEndMs[i]) return i;
        }
        return -1;
    }

    private static Panel.Row sun(Now w, long nowMs, String top) {
        long next = Long.MAX_VALUE;
        boolean sunset = false;
        for (long t : w.sunsetMs) {
            if (t > nowMs && t < next) {
                next = t;
                sunset = true;
            }
        }
        for (long t : w.sunriseMs) {
            if (t > nowMs && t < next) {
                next = t;
                sunset = false;
            }
        }
        if (next == Long.MAX_VALUE) return null;
        return new Panel.Row(top, sunset ? "Sunset" : "Sunrise", next, sunset ? SUNSET_AMBER : SUNRISE_PALE, "weather");
    }

    private static String kind(double mm, double snowCm) {
        if (snowCm > 0) return "Snow";
        if (mm >= HEAVY_MM) return "Heavy rain";
        if (mm >= RAIN_MM) return "Rain";
        return "Light rain";
    }

    /** WMO weather codes, as Open-Meteo sends them, in a word or two. */
    static String condition(int code) {
        if (code == 0) return "Clear";
        if (code == 1) return "Mostly clear";
        if (code == 2) return "Partly cloudy";
        if (code == 3) return "Cloudy";
        if (code == 45 || code == 48) return "Fog";
        if (code >= 51 && code <= 57) return "Drizzle";
        if (code >= 61 && code <= 67) return "Rain";
        if (code >= 71 && code <= 77) return "Snow";
        if (code >= 80 && code <= 82) return "Showers";
        if (code == 85 || code == 86) return "Snow showers";
        if (code >= 95) return "Thunderstorms";
        return "Cloudy";
    }

    private static long[] millis(JSONArray a) throws JSONException {
        if (a == null) return new long[0];
        long[] out = new long[a.length()];
        for (int i = 0; i < out.length; i++) out[i] = a.getLong(i) * 1000;
        return out;
    }

    private static double[] doubles(JSONArray a, int n) {
        double[] out = new double[n];
        for (int i = 0; i < n; i++) out[i] = a == null ? 0 : a.optDouble(i, 0);
        return out;
    }
}
