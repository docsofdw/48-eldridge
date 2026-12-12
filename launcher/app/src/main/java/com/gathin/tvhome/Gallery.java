package com.gathin.tvhome;

import android.graphics.Bitmap;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Locale;

/** Layout decisions for mono_home. Measure the visible centre crop once, never on a frame tick. */
final class Gallery {
    static final long FADE_MS = 2400L;
    static final int STORY = 0, PLACE = 1, PHOTO = 2, NIGHT = 3;

    static int stage(long elapsedMs, int hour) {
        if (hour >= 23 || hour < 6) return NIGHT;
        if (elapsedMs >= 20 * 60_000L) return PHOTO;
        return elapsedMs >= 5 * 60_000L ? PLACE : STORY;
    }

    static String nextSun(LocalDateTime now, String lat, String lon, ZoneId zone, boolean h24) {
        if (lat == null || lon == null || lat.trim().isEmpty() || lon.trim().isEmpty()) return "";
        // The fallback hours for wallpaper groups aren't actual solar events.
        try {
            double latitude = Double.parseDouble(lat), longitude = Double.parseDouble(lon);
            if (!(Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180)) return "";
            int[] sun = Sun.riseAndSet(now.toLocalDate(), latitude, longitude, zone);
            if (sun == null) return "";
            int minute = now.getHour() * 60 + now.getMinute();
            if (minute >= sun[1]) sun = Sun.riseAndSet(now.toLocalDate().plusDays(1), latitude, longitude, zone);
            else if (minute >= sun[0]) return time("SUNSET", sun[1], h24);
            return sun == null ? "" : time("SUNRISE", sun[0], h24);
        } catch (NumberFormatException invalid) {
            return "";
        }
    }

    static String time(String event, int minute, boolean h24) {
        minute = Math.floorMod(minute, 1440);
        int h = minute / 60, m = minute % 60;
        if (h24) return String.format(Locale.US, "%s %02d:%02d", event, h, m);
        return String.format(Locale.US, "%s %d:%02d %s", event, (h + 11) % 12 + 1, m, h < 12 ? "AM" : "PM");
    }

    // Smaller is better. The four costs are top left, top right, bottom left and bottom right.
    static int[] costs(Bitmap image, int width, int height) {
        float scale = Math.min(image.getWidth() / (float) width, image.getHeight() / (float) height);
        int[] luma = new int[32 * 18];
        for (int y = 0; y < 18; y++) {
            for (int x = 0; x < 32; x++) {
                int px = (int) (image.getWidth() * .5f + ((x + .5f) / 32 - .5f) * width * scale);
                int py = (int) (image.getHeight() * .5f + ((y + .5f) / 18 - .5f) * height * scale);
                int c = image.getPixel(px, py);
                luma[y * 32 + x] = (54 * ((c >> 16) & 255) + 183 * ((c >> 8) & 255) + 19 * (c & 255)) >> 8;
            }
        }
        return score(luma);
    }

    static int[] score(int[] luma) {
        int[] costs = new int[4];
        for (int y = 1; y < 17; y++) {
            for (int x = 1; x < 31; x++) {
                int i = y * 32 + x, v = luma[i];
                int corner = (x < 16 ? 0 : 1) + (y < 9 ? 0 : 2);
                costs[corner] += v + Math.abs(v - luma[i - 1]) + Math.abs(v - luma[i - 32]);
            }
        }
        for (int i = 0; i < 4; i++) costs[i] /= 120;
        return costs;
    }

    static int corner(int[] costs, int previous) {
        int best = 0, low = Integer.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            int cost = costs[i] + (i == previous ? 80 : 0);
            if (cost < low) {
                best = i;
                low = cost;
            }
        }
        return best;
    }

    static int shade(int cost) {
        return Math.min(224, 116 + cost / 2);
    }

    private Gallery() { }
}
