package com.gathin.tvhome;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

/**
 * fade_rows: the rows fade out as they scroll up under the clock, instead of being cut off at the grid's top
 * edge. It erases the top of the grid's own picture, so whatever is behind Home (a wallpaper, the sky) shows
 * through; the grid draws into a hardware layer for that ({@link #attach}), or the erasing would punch through
 * the whole window. Android's own requiresFadingEdge draws its fade in the wrong place with this grid's
 * clipChildren=false, so it is not used. The fade grows in over the first pixels of scrolling, so the dock at
 * rest is untouched. At the bottom edge it does the opposite: at rest the top of the row under the dock, which
 * the screen's edge would cut through, fades into the wallpaper instead, and the fade gives way as the grid scrolls.
 */
final class TopFade extends RecyclerView.ItemDecoration {

    private final float length;
    /** At rest: how much of the grid's bottom is erased, and the top part of that which fades rather than going. */
    private final float bottomLength, bottomFade;
    private final Paint paint = new Paint();
    private final Paint bottomPaint = new Paint();
    private final Paint solidPaint = new Paint();
    private float shaderHeight = -1f;
    private float bottomShaderTop = -1f;

    private TopFade(float length, float bottomLength, float bottomFade) {
        this.length = length;
        this.bottomLength = bottomLength;
        this.bottomFade = bottomFade;
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        bottomPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        solidPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        solidPaint.setColor(0xFF000000);
    }

    /**
     * {@code bottomLength}: the room under the dock where the next row peeks in, which goes at rest; its top
     * {@code bottomFade} fades so the edge is soft.
     */
    static void attach(RecyclerView grid, float length, float bottomLength, float bottomFade) {
        grid.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        grid.addItemDecoration(new TopFade(length, bottomLength, bottomFade));
    }

    /** Of a bottom erase {@code height} tall, the part below its fade that is erased completely. */
    static float bottomSolid(float height, float fade) {
        return Math.max(0f, height - fade);
    }

    /** How tall the fade is after scrolling {@code scrolled} pixels: nothing at rest, then up to {@code length}. */
    static float height(int scrolled, float length) {
        return Math.max(0f, Math.min(length, scrolled));
    }

    /** The bottom fade's height: {@code length} at rest while rows sit below the screen, then less as it scrolls. */
    static float bottomHeight(int scrolled, boolean rowsBelow, float length) {
        return rowsBelow ? Math.max(0f, length - Math.max(0, scrolled)) : 0f;
    }

    @Override
    public void onDrawOver(@NonNull Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        int scrolled = parent.computeVerticalScrollOffset();
        boolean rowsBelow = scrolled + parent.computeVerticalScrollExtent() < parent.computeVerticalScrollRange();
        float bottom = bottomHeight(scrolled, rowsBelow, bottomLength);
        if (bottom > 0f) {
            float solid = bottomSolid(bottom, bottomFade);
            float top = parent.getHeight() - bottom;
            float fadeEnd = parent.getHeight() - solid;
            if (top != bottomShaderTop) {
                bottomPaint.setShader(new LinearGradient(0f, top, 0f, fadeEnd, 0x00000000, 0xFF000000,
                        Shader.TileMode.CLAMP));
                bottomShaderTop = top;
            }
            if (fadeEnd > top) c.drawRect(0f, top, parent.getWidth(), fadeEnd, bottomPaint);
            if (solid > 0f) c.drawRect(0f, fadeEnd, parent.getWidth(), parent.getHeight(), solidPaint);
        }
        float fade = height(scrolled, length);
        if (fade <= 0f) return;
        if (fade != shaderHeight) {
            paint.setShader(new LinearGradient(0f, 0f, 0f, fade, 0xFF000000, 0x00000000, Shader.TileMode.CLAMP));
            shaderHeight = fade;
        }
        c.drawRect(0f, 0f, parent.getWidth(), fade, paint);
    }
}
