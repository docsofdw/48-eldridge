package com.gathin.tvhome;

import android.animation.ArgbEvaluator;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.View;
import android.widget.ImageView;

import java.io.File;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * The clock screensaver's scene (layout dream_clock): the thin clock and date on black over a slow ambient
 * glow. Every minute the clock drifts to a new spot and the glow shifts colour, so nothing burns in; a
 * ClockRefresh keeps its TextClocks current where Android would not.
 * Shared by ClockDream (the system screensaver) and ClockActivity (Home left idle).
 */
final class ClockScene {

    private static final long MOVE_MS = 60_000L;
    /** The glow's colour change: 16 steps over 8 s. Animated per frame it redrew the full-screen gradient ~480 times. */
    private static final int GLOW_STEPS = 16;
    private static final long GLOW_STEP_MS = 500L;
    /** Deep, low-brightness glow colours; the glow is drawn at partial alpha on black. */
    private static final int[] PALETTE = {0xFF2B5CFF, 0xFF00A39A, 0xFF8A3FFC, 0xFFE0661B, 0xFFD6336C};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    /** shuffle: what this clock has shown, so no picture repeats before the group has gone round. */
    private final Set<String> seen = new HashSet<>();
    private final View content;
    private final ClockRefresh clockRefresh;
    private final ImageView ambient;
    private final GradientDrawable glow;
    private int colorIndex;
    private int glowColor;
    /** clock_wallpaper: a picture replaced the coloured glow. */
    private boolean wallpaperShown;
    /** clock_glow false: plain black behind the clock, whether or not a picture shows. */
    private boolean glowOff;
    /** clock_wallpaper: the picture start() decodes, its darkening, and the resources to draw it with. */
    private File wallpaperFile;
    private int wallpaperShade;
    private Resources wallpaperRes;
    /** One number per decode request: a result whose number is no longer the current one is dropped. Main thread only. */
    private int wallpaperGeneration;
    /** clock_wallpaper with a collection: the pictures, how long each lasts, and how the next one is picked. */
    private List<File> rotation;
    private long rotationMs;
    private long shownMs;
    private String order;
    private Map<String, Set<String>> moods;
    private String latitude, longitude;
    /**
     * mono_home: the clock in the TV's monospace with a bar that fills each minute, the date and sunset on one line,
     * and Eldridge Live's fact under them, all in the block that drifts; a soft shade follows it over the picture.
     */
    private boolean mono;
    private View minuteFill;
    private TextView factKicker, factHeadline;
    private View factBar, factBlock;
    private GradientDrawable shade;
    private Context monoContext;
    private String gameDayPackage;
    private GameDay facts;
    private final Runnable minuteBar = new Runnable() {
        @Override
        public void run() {
            runMinuteBar();
        }
    };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            moveClock();
            shiftGlow();
            readFact();
            advanceWallpaper();
            handler.postDelayed(this, MOVE_MS);
        }
    };

    /** root is the inflated dream_clock layout. */
    ClockScene(View root) {
        content = root.findViewById(R.id.dreamContent);
        clockRefresh = new ClockRefresh(content);
        ambient = root.findViewById(R.id.dreamAmbient);
        glow = new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        ambient.setBackground(glow);
        ambient.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                glow.setGradientRadius((r - l) * 0.55f));
        colorIndex = random.nextInt(PALETTE.length);
        setGlow(PALETTE[colorIndex]);
    }

    void start() {
        content.setAlpha(0f);
        content.post(() -> {
            placeClock();
            content.animate().alpha(1f).setDuration(1200).start();
        });
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, MOVE_MS);
        clockRefresh.start();
        if (mono) {
            runMinuteBar();
            if (facts == null && gameDayPackage != null) facts = GameDay.create(monoContext, gameDayPackage, handler, () -> { });
            readFact();
        }
        if (wallpaperFile != null && !wallpaperShown) loadWallpaper();
    }

    void stop() {
        handler.removeCallbacksAndMessages(null);   // the tick, the minute bar and any glow steps still queued
        clockRefresh.stop();
        if (minuteFill != null) minuteFill.animate().cancel();
        if (facts != null) {
            facts.shutdown();
            facts = null;
        }
        content.animate().cancel();
        wallpaperGeneration++;   // a decode still running must not attach its picture to a stopped scene
    }

    /**
     * clock_wallpaper: put the picture Home is showing behind the clock, darkened by clock_wallpaper_dim, in
     * place of the glow, and carry a collection's rotation on while the screensaver is up. Decoded off the main
     * thread at screen size in RGB_565 (4 MB at 1080p), like Home's own; until then, or if it cannot be read,
     * the glow stays, unless clock_glow is false.
     * Call before start(), which starts the decode (again after a stop() that dropped an unfinished one).
     */
    void useHomeWallpaper(Context ctx) {
        Config cfg;
        try {
            cfg = Config.load(ctx);
        } catch (RuntimeException e) {
            return;
        }
        if (cfg.monoHome) applyMono(ctx, cfg);
        // clock_glow false: plain black behind the clock (OLED); the clock itself still moves every minute.
        glowOff = !cfg.clockGlow;
        if (glowOff) ambient.setBackground(null);
        if (!cfg.clockWallpaper) return;
        // What Home plays, and Config puts the single wallpaper in it when a theme has no collection.
        // Reading cfg.wallpaper first held the screensaver on wallpaper.jpg while Home rotated.
        if (cfg.wallpapers.isEmpty()) {
            wallpaperFile = null;
        } else {
            // Start on the picture Home is showing. WallpaperPlayer records it under the same
            // preferences and the screensaver runs in the same process, so this is just a read.
            rotation = new ArrayList<>(cfg.wallpapers);
            String shown = ctx.getSharedPreferences("wallpaper_rotation", Context.MODE_PRIVATE)
                    .getString("image", "");
            File current = WallpaperRotation.find(rotation, shown);
            wallpaperFile = current != null ? current : rotation.get(0);
            // Home only rotates while it is visible, so the screensaver carries the rotation on
            // itself; without this it holds one picture for as long as it is up.
            rotationMs = cfg.wallpaperRotationMinutes * 60_000L;
            order = cfg.wallpaperOrder;
            moods = cfg.wallpaperMoods;
            latitude = moods.isEmpty() ? "" : ctx.getString(R.string.latitude);
            longitude = moods.isEmpty() ? "" : ctx.getString(R.string.longitude);
        }
        wallpaperShade = (cfg.clockWallpaperDim * 255 / 100) << 24;
        wallpaperRes = ctx.getResources();
    }

    private void loadWallpaper() {
        File file = wallpaperFile;
        int shade = wallpaperShade;
        Resources res = wallpaperRes;
        DisplayMetrics dm = res.getDisplayMetrics();
        int w = dm.widthPixels, h = dm.heightPixels;
        int generation = ++wallpaperGeneration;
        new Thread(() -> {
            Bitmap bmp = decode(file, w, h);
            if (bmp == null) return;
            handler.post(() -> {
                if (generation != wallpaperGeneration || wallpaperShown) {
                    bmp.recycle();   // stopped meanwhile (or already shown): this picture was never attached
                    return;
                }
                wallpaperShown = true;
                // As the image, not the background: a background is stretched to the view, so a picture of
                // another shape than the screen would be distorted. centerCrop scales and crops it like Home.
                ambient.setBackground(null);
                ambient.setImageDrawable(new LayerDrawable(new Drawable[]{
                        new BitmapDrawable(res, bmp), new ColorDrawable(shade)}));
            });
        }, "clock-wallpaper").start();
    }

    /** WallpaperPlayer's decode: sampled and scaled down to cover the screen, never bigger than 4K. */
    private static Bitmap decode(File file, int screenW, int screenH) {
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), options);
            int width = options.outWidth, height = options.outHeight;
            if (width <= 0 || height <= 0) return null;
            int sample = WallpaperSize.sampleSize(width, height, screenW, screenH);
            if (!WallpaperSize.accepted(width / sample, height / sample)) return null;
            options.inJustDecodeBounds = false;
            options.inSampleSize = sample;
            int[] scale = WallpaperSize.coverScale(width / sample, height / sample, screenW, screenH);
            if (scale != null) {
                options.inScaled = true;
                options.inDensity = scale[0];
                options.inTargetDensity = scale[1];
            }
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            // sRGB at decode time, as WallpaperPlayer: a colour-profiled photo would be converted every frame.
            options.inPreferredColorSpace = android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB);
            return BitmapFactory.decodeFile(file.getPath(), options);
        } catch (Exception | OutOfMemoryError failure) {
            return null;
        }
    }

    /** Step to the next picture once its turn is up; the tick already runs every minute. */
    private void advanceWallpaper() {
        if (rotation == null || rotationMs <= 0 || rotation.size() < 2) return;
        shownMs += MOVE_MS;
        if (shownMs < rotationMs) return;
        shownMs = 0;
        // The same pick as Home's, so a shuffled collection stays shuffled and wallpaper_moods still
        // decides what may show at this hour.
        File next = WallpaperRotation.ORDER_SHUFFLE.equals(order)
                ? WallpaperRotation.pickFresh(playable(), seen, wallpaperFile.getName(), random)
                : WallpaperRotation.pick(playable(), wallpaperFile.getName(), order, random);
        if (next.equals(wallpaperFile)) return;   // a mood group of one
        wallpaperFile = next;
        wallpaperShown = false;
        loadWallpaper();
    }

    /** WallpaperPlayer's filter: the pictures wallpaper_moods allows at this hour, or all of them. */
    private List<File> playable() {
        if (moods.isEmpty()) return rotation;
        LocalDateTime now = LocalDateTime.now();
        int[] sun = WallpaperMood.sun(now.toLocalDate(), latitude, longitude, ZoneId.systemDefault());
        return WallpaperMood.select(rotation, moods,
                WallpaperMood.timeOfDay(now.getHour() * 60 + now.getMinute(), sun[0], sun[1]));
    }

    private void moveClock() {
        content.animate().alpha(0f).setDuration(900).withLayer().withEndAction(() -> {
            placeClock();
            content.animate().alpha(1f).setDuration(1200).withLayer().start();
        }).start();
    }

    /** A random spot that keeps the whole clock on screen, with the glow centred behind it. */
    private void placeClock() {
        View parent = (View) content.getParent();
        int maxX = Math.max(0, parent.getWidth() - content.getWidth());
        int maxY = Math.max(0, parent.getHeight() - content.getHeight());
        float x = maxX * (0.1f + 0.8f * random.nextFloat());
        float y = maxY * (0.1f + 0.8f * random.nextFloat());
        content.setX(x);
        content.setY(y);
        if (parent.getWidth() > 0 && parent.getHeight() > 0) {
            glow.setGradientCenter((x + content.getWidth() / 2f) / parent.getWidth(),
                    (y + content.getHeight() / 2f) / parent.getHeight());
            if (shade != null) {
                shade.setGradientCenter((x + content.getWidth() / 2f) / parent.getWidth(),
                        (y + content.getHeight() / 2f) / parent.getHeight());
                shade.setGradientRadius(Math.max(content.getWidth(), content.getHeight()) * 0.95f);
            }
        }
    }

    /** How far into its minute {@code nowMs} is, 0 to just under 1: where the minute bar starts. */
    static float minuteProgress(long nowMs) {
        return Math.floorMod(nowMs, 60_000L) / 60_000f;
    }

    /** "SUNSET 4:29 PM", or "SUNSET 16:29" with a 24-hour clock, for a sunset {@code minute} minutes into the day. */
    static String sunsetLine(int minute, boolean h24) {
        int h = minute / 60, m = minute % 60;
        if (h24) return String.format(java.util.Locale.US, "SUNSET %02d:%02d", h, m);
        int h12 = h % 12 == 0 ? 12 : h % 12;
        return String.format(java.util.Locale.US, "SUNSET %d:%02d %s", h12, m, h < 12 ? "AM" : "PM");
    }

    /** The bar fills from where this minute is to its end, then starts again on the next minute. */
    private void runMinuteBar() {
        if (minuteFill == null) return;
        long now = System.currentTimeMillis();
        minuteFill.animate().cancel();
        minuteFill.setScaleX(minuteProgress(now));
        long left = 60_000L - Math.floorMod(now, 60_000L);
        minuteFill.animate().scaleX(1f).setDuration(left).setInterpolator(new LinearInterpolator()).start();
        handler.removeCallbacks(minuteBar);
        handler.postDelayed(minuteBar, left + 20);
    }

    /** Eldridge Live's fact of the minute, or the fact lines hidden when there is none. */
    private void readFact() {
        if (facts == null) return;
        facts.readFact(t -> {
            if (factBlock == null) return;
            if (t == null) {
                factBlock.setVisibility(View.GONE);
                return;
            }
            factKicker.setText(t.topLine);
            factHeadline.setText(t.headline);
            GradientDrawable bar = new GradientDrawable();
            bar.setColor(t.colour);
            factBar.setBackground(bar);
            factBlock.setVisibility(View.VISIBLE);
        });
    }

    /** mono_home: the clock block rebuilt as Home's Option A, and a shade under it that follows it as it drifts. */
    private void applyMono(Context ctx, Config cfg) {
        mono = true;
        monoContext = ctx.getApplicationContext();
        gameDayPackage = cfg.gameDay == null || cfg.gameDay.trim().isEmpty() ? null : cfg.gameDay.trim();
        float dp = ctx.getResources().getDisplayMetrics().density;
        Typeface monoFace = Typeface.MONOSPACE;
        LinearLayout box = (LinearLayout) content;
        LinearLayout clockRow = (LinearLayout) box.getChildAt(0);
        TextClock clock = (TextClock) clockRow.getChildAt(0);
        TextClock ampm = (TextClock) clockRow.getChildAt(1);
        TextClock date = (TextClock) box.getChildAt(1);
        clock.setTypeface(monoFace);
        clock.setTextSize(104f);
        clock.setLetterSpacing(0f);
        clock.setTextColor(0xF2FFFFFF);
        ampm.setTypeface(monoFace);
        ampm.setTextSize(20f);
        ampm.setLetterSpacing(0f);

        FrameLayout bar = new FrameLayout(ctx);
        View track = new View(ctx);
        track.setBackgroundColor(0x33FFFFFF);
        bar.addView(track, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        minuteFill = new View(ctx);
        minuteFill.setBackgroundColor(0xD9FFFFFF);
        minuteFill.setPivotX(0f);
        bar.addView(minuteFill, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(Math.round(320 * dp), Math.round(2 * dp));
        barLp.topMargin = Math.round(14 * dp);
        barLp.setMarginStart(Math.round(4 * dp));
        box.addView(bar, 1, barLp);

        box.removeView(date);
        date.setTypeface(monoFace);
        date.setTextSize(14f);
        date.setLetterSpacing(0.06f);
        date.setTextColor(0xCCFFFFFF);
        date.setFormat12Hour("EEE d MMM");
        date.setFormat24Hour("EEE d MMM");
        LinearLayout.LayoutParams dateLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dateLp.setMarginStart(0);
        dateLp.topMargin = 0;
        LinearLayout dateRow = new LinearLayout(ctx);
        dateRow.setOrientation(LinearLayout.HORIZONTAL);
        dateRow.addView(date, dateLp);
        String lat = ctx.getString(R.string.latitude), lon = ctx.getString(R.string.longitude);
        if (!lat.trim().isEmpty() && !lon.trim().isEmpty()) {
            int[] sun = WallpaperMood.sun(LocalDate.now(), lat, lon, ZoneId.systemDefault());
            TextView sunset = monoText(ctx, "   \u00B7   " + sunsetLine(sun[1], ClockFormat.is24(ctx, cfg.clockFormat)),
                    14f, 0xCCFFFFFF, 0.06f);
            dateRow.addView(sunset);
        }
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = Math.round(14 * dp);
        rowLp.setMarginStart(Math.round(4 * dp));
        box.addView(dateRow, 2, rowLp);

        LinearLayout fact = new LinearLayout(ctx);
        fact.setOrientation(LinearLayout.VERTICAL);
        LinearLayout kickerRow = new LinearLayout(ctx);
        kickerRow.setOrientation(LinearLayout.HORIZONTAL);
        kickerRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        factBar = new View(ctx);
        LinearLayout.LayoutParams fbLp = new LinearLayout.LayoutParams(Math.round(3 * dp), Math.round(12 * dp));
        fbLp.setMarginEnd(Math.round(9 * dp));
        kickerRow.addView(factBar, fbLp);
        factKicker = monoText(ctx, "", 12f, 0xB3FFFFFF, 0.06f);
        factKicker.setAllCaps(true);
        kickerRow.addView(factKicker);
        fact.addView(kickerRow);
        factHeadline = monoText(ctx, "", 17f, 0xEBFFFFFF, 0f);
        LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headLp.topMargin = Math.round(10 * dp);
        fact.addView(factHeadline, headLp);
        LinearLayout.LayoutParams factLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        factLp.topMargin = Math.round(30 * dp);
        factLp.setMarginStart(Math.round(4 * dp));
        fact.setVisibility(View.GONE);
        factBlock = fact;
        box.addView(fact, factLp);

        // The shade sits between the picture and the block, and moves with the block (placeClock).
        ViewGroup root = (ViewGroup) box.getParent();
        View shadeView = new View(ctx);
        shade = new GradientDrawable();
        shade.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        shade.setColors(new int[] {0x8C000000, 0x4D000000, 0x00000000});
        shade.setGradientRadius(600 * dp);
        shadeView.setBackground(shade);
        shadeView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(shadeView, root.indexOfChild(ambient) + 1, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private static TextView monoText(Context ctx, String text, float sp, int colour, float spacing) {
        TextView t = new TextView(ctx);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextSize(sp);
        t.setTextColor(colour);
        t.setLetterSpacing(spacing);
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        t.setText(text);
        return t;
    }

    private void shiftGlow() {
        if (wallpaperShown || glowOff) return;
        int from = glowColor;
        colorIndex = (colorIndex + 1) % PALETTE.length;
        int to = PALETTE[colorIndex];
        ArgbEvaluator mix = new ArgbEvaluator();
        for (int i = 1; i <= GLOW_STEPS; i++) {
            float f = (float) i / GLOW_STEPS;
            handler.postDelayed(() -> setGlow((int) mix.evaluate(f, from, to)), i * GLOW_STEP_MS);
        }
    }

    private void setGlow(int color) {
        glowColor = color;
        int c = color & 0x00FFFFFF;
        glow.setColors(new int[]{0x40000000 | c, 0x14000000 | c, 0x00000000 | c});
    }
}
