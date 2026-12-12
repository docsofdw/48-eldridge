package com.gathin.tvhome;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.style.ReplacementSpan;

/** Keep the route letter in the text for accessibility and draw the line colour behind it. */
final class RouteBadge extends ReplacementSpan {
    private final int colour;

    RouteBadge(int colour) {
        this.colour = colour;
    }

    @Override public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
        return Math.round(paint.getTextSize());
    }

    @Override public void draw(Canvas canvas, CharSequence text, int start, int end, float x,
                               int top, int y, int bottom, Paint paint) {
        Paint ink = new Paint(paint);
        float radius = ink.getTextSize() / 2f;
        float cy = (top + bottom) / 2f;
        ink.setColor(colour);
        canvas.drawCircle(x + radius, cy, radius, ink);
        ink.setColor(android.graphics.Color.luminance(colour) > .27 ? 0xFF08111C : 0xFFFFFFFF);
        ink.setTextSize(radius * 1.38f);
        ink.setFakeBoldText(true);
        ink.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(text, start, end, x + radius, cy - (ink.ascent() + ink.descent()) / 2f, ink);
    }
}
