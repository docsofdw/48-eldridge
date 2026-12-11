package io.github.docsofdw.eldridgelive;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * The card's screen: what Home shows under the clock right now, the stations (OK cycles on, the other direction
 * first, off), the weather switch and when each feed last came in. Remote only: every row takes focus and OK.
 */
public final class LiveActivity extends Activity {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("h:mm:ss", Locale.US);

    private LinearLayout preview;
    private LinearLayout stations;
    private TextView weatherRow;
    private TextView factRow;
    private TextView status;
    private Repo repo;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_live);
        repo = Repo.get(this);
        preview = findViewById(R.id.preview);
        stations = findViewById(R.id.stations);
        weatherRow = findViewById(R.id.weather);
        factRow = findViewById(R.id.fact);
        status = findViewById(R.id.status);
        weatherRow.setOnClickListener(v -> {
            repo.setWeatherOn(!repo.weatherOn());
            repo.changed();
            render();
            repo.refresh(this::render);
        });
        factRow.setOnClickListener(v -> {
            repo.setFactOn(!repo.factOn());
            repo.changed();
            render();
        });
        findViewById(R.id.refresh).setOnClickListener(v -> repo.refresh(this::render));
        buildStations();
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
        repo.refresh(this::render);
    }

    private void buildStations() {
        stations.removeAllViews();
        for (Stations.Station s : Stations.all()) {
            TextView row = (TextView) getLayoutInflater().inflate(R.layout.item_row, stations, false);
            row.setOnClickListener(v -> {
                int next = (repo.state(s) + 1) % 3; // on -> flipped -> off -> on
                repo.setState(s, next);
                repo.changed();
                render();
                repo.refresh(this::render);
            });
            row.setTag(s);
            stations.addView(row);
        }
        stations.getChildAt(0).requestFocus();
    }

    private void render() {
        long now = System.currentTimeMillis();
        preview.removeAllViews();
        List<Panel.Row> rows = repo.rows(now);
        if (rows.isEmpty()) {
            TextView empty = line(getString(R.string.nothing_yet), R.style.Sub);
            preview.addView(empty);
        }
        for (Panel.Row r : rows) {
            preview.addView(line(r.topLine.toUpperCase(Locale.US), R.style.Kicker));
            if (!r.headline.isEmpty()) {
                preview.addView(line(r.headline, R.style.Headline));
                Facts.Pick p = repo.fact(now);
                if (p != null) {
                    preview.addView(line(p.fact.text, R.style.Sub));
                    preview.addView(line(getString(R.string.source, android.net.Uri.parse(p.fact.url).getHost()), R.style.Sub));
                }
            } else {
                preview.addView(line(getString(R.string.countdown, r.word, Panel.minutes(r.startMs, now)), R.style.Headline));
            }
        }
        for (int i = 0; i < stations.getChildCount(); i++) {
            TextView row = (TextView) stations.getChildAt(i);
            Stations.Station s = (Stations.Station) row.getTag();
            int st = repo.state(s);
            String how = st == Live.OFF ? getString(R.string.off)
                    : getString(R.string.first, (st == Live.FLIPPED ? s.other : s.lead).label);
            row.setText(getString(R.string.station_row, s.name, s.lines, how));
        }
        weatherRow.setText(repo.weatherOn() ? R.string.weather_on : R.string.weather_off);
        factRow.setText(repo.factOn() ? R.string.fact_on : R.string.fact_off);
        status.setText(getString(R.string.status,
                when(repo, Live.BDFM, now), when(repo, Live.JZ, now), when(repo, Live.ALERTS, now),
                when(repo, Weather.url(Repo.LAT, Repo.LON), now)));
    }

    private String when(Repo r, String url, long now) {
        Live.Feed f = r.status(url);
        if (f.error != null) return getString(R.string.failed, f.error);
        if (f.okMs == 0) return getString(R.string.not_yet);
        return CLOCK.format(Instant.ofEpochMilli(f.okMs).atZone(ZoneId.systemDefault()));
    }

    private TextView line(String text, int style) {
        TextView t = new TextView(this, null, 0, style);
        t.setText(text);
        t.setFocusable(false);
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        return t;
    }
}
