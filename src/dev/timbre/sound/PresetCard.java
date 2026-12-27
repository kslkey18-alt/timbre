package dev.timbre.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/** One sound to choose: its sign, its curve, its name. */
final class PresetCard extends View {
    static int sign(String name) {
        switch (name) {
            case "通透": return R.drawable.i_bright;
            case "人声": return R.drawable.i_mic;
            case "宽阔": return R.drawable.i_wide;
            case "低音": return R.drawable.i_bass;
            case "空气感": return R.drawable.i_space;
            case "温暖": return R.drawable.i_warm;
            case "对白": return R.drawable.i_voice;
            case "平直": return R.drawable.i_minus;
            case "自定义": return R.drawable.i_sliders;
            default: return R.drawable.i_bookmark;
        }
    }

    final String name;
    private float[] gains = new float[10];
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path line = new Path();
    private final Spring chosen = new Spring(0, .42f, .7f, new Spring.Moved() {
        @Override public void at(float x) {
            setTranslationY(-Look.dp(PresetCard.this, 6) * x);
            invalidate();
        }
    });
    private final Drawable sign;

    PresetCard(Context c, String name) {
        super(c);
        this.name = name;
        sign = c.getDrawable(sign(name)).mutate();
        setClickable(true);
        setFocusable(true);
        setContentDescription(name);
        Look.press(this, .93f);
    }

    void show(float[] gains, boolean selected) {
        if (gains != null && !java.util.Arrays.equals(gains, this.gains)) {
            this.gains = gains.clone();
            invalidate();
        }
        chosen.to(selected ? 1 : 0, !isLaidOut() || Look.calm(getContext()));
        setSelected(selected);
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(Math.round(Look.dp(this, 96)), Math.round(Look.dp(this, 118)));
    }
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo i) {
        super.onInitializeAccessibilityNodeInfo(i);
        i.setClassName("android.widget.RadioButton");
        i.setCheckable(true);
        i.setChecked(isSelected());
    }

    @Override protected void onDraw(Canvas c) {
        float d = Look.dp(this, 1), w = getWidth(), h = getHeight(), t = Math.max(0, Math.min(1, chosen.x)), round = 22 * d;
        int[] tint = Look.tint(name);
        int a = tint[0], b = tint[1];
        r.set(d / 2, d / 2, w - d / 2, h - d / 2);
        p.setStyle(Paint.Style.FILL);
        // Dark body first, so that the water behind never eats the text
        p.setShader(null);
        p.setColor(Look.alpha(0xff0a101b, .42f));
        c.drawRoundRect(r, round, round, p);
        p.setColor(0xffffffff);
        p.setShader(new LinearGradient(0, 0, w * .5f, h, Look.alpha(Look.mix(0xffffffff, a, .35f + .65f * t), .13f + .39f * t),
            Look.alpha(Look.mix(0xffffffff, b, .5f + .5f * t), .04f + .20f * t), Shader.TileMode.CLAMP));
        c.drawRoundRect(r, round, round, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth((1 + .6f * t) * d);
        p.setShader(new LinearGradient(0, 0, w, h, Look.alpha(Look.mix(0xffffffff, a, t * .5f), .30f + .60f * t), Look.alpha(Look.mix(0xffffffff, b, t), .07f + .38f * t), Shader.TileMode.CLAMP));
        c.drawRoundRect(r, round, round, p);

        int s = Math.round(20 * d), pad = Math.round(13 * d);
        sign.setBounds(pad, pad, pad + s, pad + s);
        sign.setTint(Look.mix(Look.mix(a, 0xffffffff, .25f), 0xffffffff, t));
        sign.draw(c);

        float m = 0;
        for (float g : gains) m = Math.max(m, Math.abs(g));
        m = Math.max(m, 4);
        float x0 = 13 * d, x1 = w - 13 * d, mid = 60 * d, tall = 15 * d;
        line.rewind();
        for (int i = 0; i < 10; i++) {
            float x = x0 + (x1 - x0) * i / 9, y = mid - tall * gains[i] / m;
            if (i == 0) line.moveTo(x, y);
            else {
                float px = x0 + (x1 - x0) * (i - 1) / 9, py = mid - tall * gains[i - 1] / m, k = (x - px) * .44f;
                line.cubicTo(px + k, py, x - k, y, x, y);
            }
        }
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setShader(new LinearGradient(x0, 0, x1, 0, Look.mix(a, 0xffffffff, .35f * t), Look.mix(b, 0xffffffff, .35f * t), Shader.TileMode.CLAMP));
        p.setAlpha(Math.round(40 + 40 * t));
        p.setStrokeWidth(6 * d);
        c.drawPath(line, p);
        p.setAlpha(Math.round(170 + 85 * t));
        p.setStrokeWidth(2 * d);
        c.drawPath(line, p);
        p.setAlpha(255);
        p.setShader(null);

        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(Look.font(t > .5f ? 600 : 500));
        p.setTextSize(Math.min(Look.sp(this, 14.5f), 18 * d));
        p.setColor(Look.mix(0xffdfe7f1, 0xffffffff, t));
        String text = name;
        while (text.length() > 1 && p.measureText(text) > w - 24 * d) text = text.substring(0, text.length() - (text.endsWith("…") ? 2 : 1)) + "…";
        c.drawText(text, 13 * d, h - 15 * d, p);
    }
}
