package com.quiet.gate;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

/**
 * A single line of large text. With progress 1 it is solid white; below 1 it shows a thin
 * white outline that fills with white from the right (reading direction in Hebrew).
 */
public class FillText extends View {

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String text = "";
    private float progress = 1f;

    public FillText(Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        for (Paint p : new Paint[]{fill, line}) {
            p.setColor(0xFFFFFFFF);
            p.setTextAlign(Paint.Align.CENTER);
            p.setFontFeatureSettings("tnum");
        }
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(d);
    }

    public void setTextSizePx(float px) { fill.setTextSize(px); line.setTextSize(px); requestLayout(); invalidate(); }
    public void setTypeface(Typeface t) { fill.setTypeface(t); line.setTypeface(t); requestLayout(); invalidate(); }

    public void set(String t, float p) {
        p = Math.max(0f, Math.min(1f, p));
        if (t.equals(text) && p == progress) return;
        text = t;
        progress = p;
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        Paint.FontMetrics fm = fill.getFontMetrics();
        int height = (int) Math.ceil(fm.descent - fm.ascent);
        setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), w), resolveSize(height, h));
    }

    @Override
    protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f;
        Paint.FontMetrics fm = fill.getFontMetrics();
        float y = getHeight() / 2f - (fm.ascent + fm.descent) / 2f;

        if (progress >= 1f) { c.drawText(text, cx, y, fill); return; }

        c.drawText(text, cx, y, line);
        float pad = fill.getTextSize() * 0.1f;          // room for glyph overhang
        float w = fill.measureText(text) + 2 * pad;
        float right = cx + w / 2f;
        c.save();
        c.clipRect(right - w * progress, 0, right, getHeight());
        c.drawText(text, cx, y, fill);
        c.restore();
    }
}
