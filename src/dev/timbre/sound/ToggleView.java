package dev.timbre.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** Drawn state only. The row around it takes the tap and speaks for it. */
final class ToggleView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Spring at = new Spring(0, .36f, .68f, new Spring.Moved() {
        @Override public void at(float x) { invalidate(); }
    });
    private int a = Look.tint("通透")[0], b = Look.tint("通透")[1];

    ToggleView(Context c) {
        super(c);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    void show(boolean on, int a, int b) {
        this.a = a;
        this.b = b;
        at.to(on ? 1 : 0, !isLaidOut() || Look.calm(getContext()));
        invalidate();
    }
    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(Math.round(Look.dp(this, 50)), Math.round(Look.dp(this, 30)));
    }
    @Override protected void onDraw(Canvas c) {
        float d = Look.dp(this, 1), h = getHeight(), w = getWidth(), t = Math.max(0, Math.min(1, at.x));
        r.set(d, d, w - d, h - d);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Look.alpha(0xffcfe0f5, .13f));
        c.drawRoundRect(r, h / 2, h / 2, p);
        p.setShader(new LinearGradient(0, 0, w, h, a, b, Shader.TileMode.CLAMP));
        p.setAlpha(Math.round(235 * t));
        c.drawRoundRect(r, h / 2, h / 2, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(d);
        p.setColor(Look.alpha(0xffffffff, .16f));
        c.drawRoundRect(r, h / 2, h / 2, p);
        // The knob stretches while it travels
        float k = h / 2 - 4 * d, left = 4 * d + k, right = w - left, x = left + (right - left) * at.x;
        float stretch = 5 * d * (float) Math.sin(Math.PI * t);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Look.mix(0xffb9c5d6, 0xffffffff, t));
        r.set(x - k - stretch, h / 2 - k, x + k + stretch, h / 2 + k);
        c.drawRoundRect(r, k, k, p);
    }
}
