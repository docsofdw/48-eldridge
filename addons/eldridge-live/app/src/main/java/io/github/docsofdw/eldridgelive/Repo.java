package io.github.docsofdw.eldridgelive;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The last good copy of each feed, in memory, and the one thread that refreshes them. A refresh runs only when
 * something asks for the rows (the launcher's query, or this add-on's screen) and a feed is stale, then tells the
 * launcher once if anything came in. A failed fetch keeps the last good copy. Nothing is written to disk.
 */
final class Repo {
    /**
     * Where the weather is read for: city level, Lower Manhattan, rounded to two decimals (about a kilometre).
     * Rain and the sun do not change within that, and no address goes to Open-Meteo.
     */
    static final double LAT = 40.71;
    static final double LON = -74.01;

    private static final String PREFS = "live";
    private static final String WEATHER_ON = "weather";
    private static final String FACT_ON = "fact";
    /** The day (epoch day) and the minute Home first read the panel on it: the day's on-this-day facts start there. */
    private static final String FACT_DAY = "fact_day";
    private static final String FACT_FIRST = "fact_first";
    private static final String DECK = "facts.tsv";

    private static Repo instance;

    private final Context app;
    private final SharedPreferences prefs;
    private final ExecutorService one = Executors.newSingleThreadExecutor();
    private final AtomicBoolean refreshing = new AtomicBoolean();
    private final Handler main = new Handler(Looper.getMainLooper());

    private final Map<String, Live.Feed> status = new HashMap<>();
    private final Map<String, List<Gtfs.Arrival>> trains = new HashMap<>();
    private List<Gtfs.Alert> alerts = Collections.emptyList();
    private Weather.Now weather;
    private List<Facts.Fact> deck;

    private Repo(Context ctx) {
        app = ctx.getApplicationContext();
        prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static synchronized Repo get(Context ctx) {
        if (instance == null) instance = new Repo(ctx);
        return instance;
    }

    // Settings, from this add-on's screen.

    int state(Stations.Station s) {
        return prefs.getInt(s.id, s.onByDefault ? Live.ON : Live.OFF);
    }

    void setState(Stations.Station s, int state) {
        prefs.edit().putInt(s.id, state).apply();
    }

    boolean weatherOn() {
        return prefs.getBoolean(WEATHER_ON, true);
    }

    void setWeatherOn(boolean on) {
        prefs.edit().putBoolean(WEATHER_ON, on).apply();
    }

    boolean factOn() {
        return prefs.getBoolean(FACT_ON, true);
    }

    void setFactOn(boolean on) {
        prefs.edit().putBoolean(FACT_ON, on).apply();
    }

    /** The deck shipped in the APK, read once; empty if it cannot be read. */
    synchronized List<Facts.Fact> deck() {
        if (deck == null) {
            try (java.io.InputStream in = app.getAssets().open(DECK)) {
                java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                for (int n; (n = in.read(buf)) > 0; ) bytes.write(buf, 0, n);
                deck = Facts.parse(new String(bytes.toByteArray(), java.nio.charset.StandardCharsets.UTF_8));
            } catch (java.io.IOException e) {
                deck = Collections.emptyList();
            }
        }
        return deck;
    }

    /** The screensaver's rows: this minute's fact alone, or none when it is off; nothing is fetched. */
    synchronized List<Panel.Row> factRows(long nowMs) {
        if (!factOn()) return Collections.emptyList();
        ZoneId zone = ZoneId.systemDefault();
        Panel.Row fact = Facts.row(deck(), nowMs, zone, firstMinute(java.time.Instant.ofEpochMilli(nowMs).atZone(zone)));
        return fact == null ? Collections.<Panel.Row>emptyList() : Collections.singletonList(fact);
    }

    /** This minute's fact for the card's screen, or null when it is off. */
    Facts.Pick fact(long nowMs) {
        if (!factOn()) return null;
        java.time.ZonedDateTime now = java.time.Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault());
        return Facts.at(deck(), now.toLocalDate(), now.getHour() * 60 + now.getMinute(), firstMinute(now));
    }

    /** The minute of the day the panel was first read today, written once a day. */
    private int firstMinute(java.time.ZonedDateTime now) {
        long day = now.toLocalDate().toEpochDay();
        int minute = now.getHour() * 60 + now.getMinute();
        if (prefs.getLong(FACT_DAY, -1) != day) {
            prefs.edit().putLong(FACT_DAY, day).putInt(FACT_FIRST, minute).apply();
            return minute;
        }
        return prefs.getInt(FACT_FIRST, 0);
    }

    List<Stations.Station> stations() {
        Map<String, Integer> states = new HashMap<>();
        for (Stations.Station s : Stations.all()) states.put(s.id, state(s));
        return Live.effective(Stations.all(), states);
    }

    // What Home shows.

    synchronized List<Panel.Row> rows(long nowMs) {
        List<Gtfs.Arrival> all = new ArrayList<>();
        for (List<Gtfs.Arrival> l : trains.values()) all.addAll(l);
        ZoneId zone = ZoneId.systemDefault();
        Panel.Row fact = factOn()
                ? Facts.row(deck(), nowMs, zone, firstMinute(java.time.Instant.ofEpochMilli(nowMs).atZone(zone))) : null;
        return Live.rows(stations(), weatherOn(), all, alerts, weather, fact, nowMs, zone);
    }

    synchronized Live.Feed status(String url) {
        Live.Feed f = status.get(url);
        if (f == null) {
            f = new Live.Feed();
            status.put(url, f);
        }
        return f;
    }

    /** Fetch whatever is stale, tell the launcher if anything came in, then run {@code after} on the main thread. */
    void refresh(Runnable after) {
        if (!refreshing.compareAndSet(false, true)) {
            if (after != null) main.post(after);
            return;
        }
        one.execute(() -> {
            boolean changed = false;
            try {
                long now = System.currentTimeMillis();
                List<Stations.Station> on = stations();
                Set<String> routes = new LinkedHashSet<>();
                for (Stations.Station s : on) routes.addAll(s.routes());
                Set<String> stops = new LinkedHashSet<>();
                for (Stations.Station s : Stations.all()) stops.add(s.stop);

                for (String url : Live.feedsFor(routes)) {
                    if (!Live.due(status(url), now, Live.TRAINS_TTL, Live.TRAINS_RETRY)) continue;
                    try {
                        List<Gtfs.Arrival> got = Gtfs.arrivals(Fetch.get(url), stops);
                        synchronized (this) {
                            trains.put(url, got);
                        }
                        ok(url, now);
                        changed = true;
                    } catch (Exception e) {
                        failed(url, now, e);
                    }
                }
                if (!routes.isEmpty() && Live.due(status(Live.ALERTS), now, Live.ALERTS_TTL, Live.OTHER_RETRY)) {
                    try {
                        List<Gtfs.Alert> got = Gtfs.alerts(Fetch.get(Live.ALERTS), routes);
                        synchronized (this) {
                            alerts = got;
                        }
                        ok(Live.ALERTS, now);
                        changed = true;
                    } catch (Exception e) {
                        failed(Live.ALERTS, now, e);
                    }
                }
                String w = Weather.url(LAT, LON);
                if (weatherOn() && Live.due(status(w), now, Live.WEATHER_TTL, Live.OTHER_RETRY)) {
                    try {
                        Weather.Now got = Weather.parse(new String(Fetch.get(w), StandardCharsets.UTF_8));
                        synchronized (this) {
                            weather = got;
                        }
                        ok(w, now);
                        changed = true;
                    } catch (Exception e) {
                        failed(w, now, e);
                    }
                }
            } finally {
                refreshing.set(false);
            }
            if (changed) LiveProvider.changed(app);
            if (after != null) main.post(after);
        });
    }

    /** Settings changed: Home re-reads the rows now, from the copies already here. */
    void changed() {
        LiveProvider.changed(app);
    }

    private synchronized void ok(String url, long now) {
        Live.Feed f = status(url);
        f.okMs = now;
        f.error = null;
    }

    private synchronized void failed(String url, long now, Exception e) {
        Live.Feed f = status(url);
        f.failMs = now;
        String m = e.getMessage();
        f.error = m == null || m.isEmpty() ? e.getClass().getSimpleName() : m;
    }
}
