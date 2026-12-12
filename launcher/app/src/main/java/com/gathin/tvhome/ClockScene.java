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
import android.graphics.drawable.TransitionDrawable;
import android.os.SystemClock;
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
     * mono_home: the clock in the TV's monospace with a bar that fills each minute, the date and next solar event,
     * and Eldridge Live's fact under them, all in the block that drifts; a soft shade follows it over the picture.
     */
    private boolean mono, h24, motion, running;
    private long started;
    private int stage = -1, corner = -1;
    private float driftX, driftY;
    private int[] costs = new int[4];
    private TextClock digits, period;
    private TextView solar, caption;
    private View dateLine, progress, shadeView;
    private Map<String, String> captions = java.util.Collections.emptyMap();
    private String displayed;
    private Drawable picture;
    private final Runnable settle = this::showPicture;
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
            if (stage != Gallery.NIGHT) {
                shiftGlow();
                advanceWallpaper();
            }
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
        running = true;
        started = SystemClock.elapsedRealtime();
        if (mono) updateStage();
        content.setAlpha(0f);
        content.post(() -> {
            if (!running) return;
            placeClock();
            content.animate().alpha(1f).setDuration(mono && !motion ? 0 : 1200).start();
        });
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, MOVE_MS);
        clockRefresh.start();
        if (stage != Gallery.NIGHT && wallpaperFile != null && !wallpaperShown) loadWallpaper();
    }

    /** Re-evaluate local time even across midnight and a timezone change, independent of photo rotation. */
    private void updateStage() {
        LocalDateTime now = LocalDateTime.now();
        int previous = stage;
        stage = Gallery.stage(SystemClock.elapsedRealtime() - started, now.getHour());
        boolean small = stage >= Gallery.PHOTO;
        boolean night = stage == Gallery.NIGHT;
        if (previous != stage) {
            if (night) {
                wallpaperGeneration++;
                handler.removeCallbacks(settle);
                picture = null;
                ambient.setImageDrawable(null);
                wallpaperShown = false;
                displayed = null;
            } else if (previous == Gallery.NIGHT && wallpaperFile != null) {
                List<File> group = playable();
                if (!group.contains(wallpaperFile)) wallpaperFile = group.get(0);
                loadWallpaper();
            }
            ambient.setVisibility(night ? View.INVISIBLE : View.VISIBLE);
            shadeView.setVisibility(night ? View.GONE : View.VISIBLE);
            dateLine.setVisibility(small ? View.GONE : View.VISIBLE);
            progress.setVisibility(small || !motion ? View.GONE : View.VISIBLE);
            digits.setTextSize(small ? 52f : 104f);
            period.setTextSize(small ? 14f : 20f);
            digits.setTextColor(night ? 0x70C8D3DF : 0xF2FFFFFF);
            period.setTextColor(night ? 0x60C8D3DF : 0xCCFFFFFF);
            if (small) {
                handler.removeCallbacks(minuteBar);
                minuteFill.animate().cancel();
            } else if (motion) runMinuteBar();
        }
        if (!small) {
            String sun = Gallery.nextSun(now, latitude, longitude, ZoneId.systemDefault(), h24);
            solar.setText(sun.isEmpty() ? "" : "   ·   " + sun);
        }
        updateCaption();
        if (stage == Gallery.STORY) {
            if (facts == null && gameDayPackage != null) {
                facts = GameDay.create(monoContext, gameDayPackage, handler, () -> { });
            }
            readFact();
        } else {
            factBlock.setVisibility(View.GONE);
            if (facts != null) {
                facts.shutdown();
                facts = null;
            }
        }
    }

    private void updateCaption() {
        String name = stage == Gallery.PLACE && displayed != null ? captions.get(displayed) : null;
        caption.setText(name);
        caption.setVisibility(name == null ? View.GONE : View.VISIBLE);
    }

    void stop() {
        running = false;
        stage = -1;
        if (mono) {
            showPicture();
            factBlock.setVisibility(View.GONE);
        }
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
            if (mono) captions = WallpaperCaptions.read(wallpaperFile.getParentFile());
            if (!moods.isEmpty()) {
                latitude = ctx.getString(R.string.latitude);
                longitude = ctx.getString(R.string.longitude);
            }
        }
        wallpaperShade = (cfg.clockWallpaperDim * 255 / 100) << 24;
        wallpaperRes = ctx.getResources();
    }

    private void showPicture() {
        ambient.setImageDrawable(picture);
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
            int[] sample = mono ? Gallery.costs(bmp, w, h) : null;
            handler.post(() -> {
                if (generation != wallpaperGeneration || wallpaperShown) {
                    bmp.recycle();   // stopped meanwhile (or already shown): this picture was never attached
                    return;
                }
                wallpaperShown = true;
                // As the image, not the background: a background is stretched to the view, so a picture of
                // another shape than the screen would be distorted. centerCrop scales and crops it like Home.
                ambient.setBackground(null);
                Drawable next = new LayerDrawable(new Drawable[]{
                        new BitmapDrawable(res, bmp), new ColorDrawable(shade)});
                if (mono) {
                    displayed = file.getName();
                    costs = sample;
                    updateCaption();
                    if (picture == null || !motion) placeClock();
                }
                Drawable old = picture;
                picture = next;
                if (old == null || !motion) showPicture();
                else {
                    TransitionDrawable fade = new TransitionDrawable(new Drawable[]{old, next});
                    ambient.setImageDrawable(fade);
                    fade.startTransition((int) Gallery.FADE_MS);
                    handler.postDelayed(settle, Gallery.FADE_MS + 50);
                }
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
        if (mono && !motion) {
            updateStage();
            placeClock();
            return;
        }
        content.animate().alpha(0f).setDuration(900).withLayer().withEndAction(() -> {
            if (!running) return;
            // Update stage and anchor at the fade's low point, after the next decode normally arrives.
            if (mono) updateStage();
            placeClock();
            content.animate().alpha(1f).setDuration(1200).withLayer().start();
        }).start();
    }

    /** A random spot that keeps the whole clock on screen, with the glow centred behind it. */
    private void placeClock() {
        if (mono) {
            corner = Gallery.corner(costs, corner);
            driftX = .06f + random.nextFloat() * .045f;
            driftY = .06f + random.nextFloat() * .045f;
            alignClock();
            return;
        }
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
        }
    }

    // Re-anchor when a fact, a wider hour or a new stage changes the measured bounds.
    private void alignClock() {
        View parent = (View) content.getParent();
        int w = parent.getWidth(), h = parent.getHeight();
        if (corner < 0 || w == 0 || h == 0) return;
        int dx = Math.max(0, w - content.getWidth()), dy = Math.max(0, h - content.getHeight());
        float insetX = Math.min(dx / 2f, w * driftX);
        float insetY = Math.min(dy / 2f, h * driftY);
        float x = (corner & 1) == 0 ? insetX : dx - insetX;
        float y = corner < 2 ? insetY : dy - insetY;
        content.setX(x);
        content.setY(y);
        int alpha = Gallery.shade(costs[corner]);
        shade.setColors(new int[]{alpha << 24 | 0x060F1B, (alpha * 3 / 4) << 24 | 0x060F1B, 0});
        shade.setGradientCenter((x + content.getWidth() / 2f) / w, (y + content.getHeight() / 2f) / h);
        shade.setGradientRadius(Math.max(content.getWidth(), content.getHeight()) * 1.2f);
    }

    /** How far into its minute {@code nowMs} is, 0 to just under 1: where the minute bar starts. */
    static float minuteProgress(long nowMs) {
        return Math.floorMod(nowMs, 60_000L) / 60_000f;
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
        GameDay request = facts;
        request.readFact(t -> {
            if (!running || stage != Gallery.STORY || facts != request) return;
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
        h24 = ClockFormat.is24(ctx, cfg.clockFormat);
        latitude = ctx.getString(R.string.latitude);
        longitude = ctx.getString(R.string.longitude);
        motion = cfg.animations && cfg.advancedEffects && !cfg.reducedMotion;
        monoContext = ctx.getApplicationContext();
        gameDayPackage = cfg.gameDay == null || cfg.gameDay.trim().isEmpty() ? null : cfg.gameDay.trim();
        float dp = ctx.getResources().getDisplayMetrics().density;
        Typeface monoFace = Typeface.MONOSPACE;
        LinearLayout box = (LinearLayout) content;
        LinearLayout clockRow = (LinearLayout) box.getChildAt(0);
        TextClock clock = (TextClock) clockRow.getChildAt(0);
        TextClock ampm = (TextClock) clockRow.getChildAt(1);
        TextClock date = (TextClock) box.getChildAt(1);
        digits = clock;
        period = ampm;
        clock.setTypeface(monoFace);
        clock.setTextSize(104f);
        clock.setLetterSpacing(0f);
        clock.setTextColor(0xF2FFFFFF);
        ampm.setTypeface(monoFace);
        ampm.setTextSize(20f);
        ampm.setLetterSpacing(0f);

        FrameLayout bar = new FrameLayout(ctx);
        progress = bar;
        View track = new View(ctx);
        track.setBackgroundColor(0x33FFFFFF);
        bar.addView(track, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        minuteFill = new View(ctx);
        minuteFill.setBackgroundColor(0xFFFFD39D);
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
        dateLine = dateRow;
        solar = monoText(ctx, "", 14f, 0xFFFFD39D, 0.04f);
        dateRow.addView(solar);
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
        factKicker.setTextColor(0xDCFFFFFF);
        factKicker.setMaxWidth(Math.round(480 * dp));
        factKicker.setEllipsize(android.text.TextUtils.TruncateAt.END);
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
        caption = monoText(ctx, "", 15f, 0xF2FFFFFF, 0.05f);
        caption.setAllCaps(true);
        caption.setMaxWidth(Math.round(460 * dp));
        caption.setEllipsize(android.text.TextUtils.TruncateAt.END);
        box.addView(caption, new LinearLayout.LayoutParams(factLp));
        shadeView = new View(ctx);
        content.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) alignClock();
        });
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
        t.setShadowLayer(3 * ctx.getResources().getDisplayMetrics().density, 0f, 1f, 0xCC000000);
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
