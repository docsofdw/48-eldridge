package io.github.docsofdw.eldridgelive;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

/**
 * The rows for the Clean Your TV launcher's panel under the clock (docs/modules.md, the game_day key). Read-only
 * and exported without a permission: it holds only what Home shows anyway - lines, station names, minutes and the
 * weather - never an account, a link or a location.
 */
public final class LiveProvider extends ContentProvider {
    static final String AUTHORITY = "io.github.docsofdw.eldridgelive.turns";
    static final Uri TURNS = Uri.parse("content://" + AUTHORITY + "/turns");
    /** The seven columns of docs/modules.md, then the optional headline the launcher reads by name. */
    static final String[] COLUMNS = {"top_line", "word", "start_ms", "end_ms", "colour", "calendar", "turn_seconds",
            "headline"};
    /** The shortest turn the launcher allows: three stations and the weather go round in 40 seconds. */
    static final int TURN_SECONDS = 10;

    static void changed(Context ctx) {
        ctx.getContentResolver().notifyChange(TURNS, null);
    }

    /*
     * The fact changes every minute, but Home only reads when it comes back, when a row ends or when told. So on
     * each minute, while Home is still reading, the provider tells it; Home reads, which sets the next tick. Once
     * Home goes off screen it stops reading, and the tick stops with it: nothing runs while Home is away.
     */
    private static final Handler TICK = new Handler(Looper.getMainLooper());
    private static long lastRead;
    private static boolean ticking;

    private static void tickAfterRead(Context app) {
        lastRead = System.currentTimeMillis();
        if (ticking) return;
        ticking = true;
        TICK.postDelayed(() -> {
            ticking = false;
            if (Live.homeReading(lastRead, System.currentTimeMillis())) changed(app);
        }, Live.untilNextMinute(lastRead));
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        if (!"turns".equals(uri.getLastPathSegment())) return null;
        Context ctx = getContext();
        if (ctx == null) return null;
        Repo repo = Repo.get(ctx);
        MatrixCursor c = new MatrixCursor(COLUMNS);
        boolean factsOnly = Live.factsOnly(selection);
        long now = System.currentTimeMillis();
        for (Panel.Row r : factsOnly ? repo.factRows(now) : repo.rows(now)) {
            c.addRow(new Object[] {r.topLine, r.word, r.startMs, r.endMs, r.colour, r.source, TURN_SECONDS,
                    r.headline.isEmpty() ? null : r.headline});
        }
        c.setNotificationUri(ctx.getContentResolver(), TURNS);
        if (factsOnly) return c;
        repo.refresh(null);
        Context app = ctx.getApplicationContext();
        TICK.post(() -> tickAfterRead(app));
        return c;
    }

    @Override
    public String getType(Uri uri) {
        return "vnd.android.cursor.dir/vnd." + AUTHORITY + ".turn";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("read-only");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("read-only");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("read-only");
    }
}
