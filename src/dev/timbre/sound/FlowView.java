package dev.timbre.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.Choreographer;
import android.view.View;

/**
 * The way of the sound: player, this app, device. Beads run along it while Android
 * confirms the connection. They show the state, not the music.
 */
final class FlowView extends View implements Choreographer.FrameCallback {
    private static final int OFF = 0, WAIT = 1, ON = 2;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Spring lit = new Spring(0, .7f, 1, new Spring.Moved() {
        @Override public void at(float x) { invalidate(); }
    });
    private int state = OFF, device = R.drawable.i_speaker, a, b;
    private String name = "手机扬声器";
    private float phase;
    private boolean live, posted;
    private long last;

    FlowView(Context c) {
        super(c);
        int[] t = Look.tint("通透");
        a = t[0];
        b = t[1];
    }

    void show(State s) {
        state = s.connected() ? ON : s.waiting() ? WAIT : OFF;
        int[] t = Look.tint(s.preset);
        a = t[0];
        b = t[1];
        device = s.icon();
        name = s.device();
        lit.to(state == ON ? 1 : 0, !isLaidOut() || Look.calm(getContext()));
        setContentDescription("音乐应用，经过声澜，到" + name + "。" + (state == ON ? "已接通" : state == WAIT ? "还没接通" : "声澜已关闭"));
        invalidate();
        wake();
    }
    void live(boolean yes) {
        live = yes;
        last = 0;
        wake();
    }
    private void wake() {
        if (posted || !live || state == OFF || !isAttachedToWindow() || Look.calm(getContext())) return;
        posted = true;
        Choreographer.getInstance().postFrameCallback(this);
    }
    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        Choreographer.getInstance().removeFrameCallback(this);
        posted = false;
    }
    @Override public void doFrame(long t) {
        posted = false;
        if (last != 0) phase += Math.min(.05f, (t - last) / 1e9f);
        last = t;
        invalidate();
        wake();
    }
    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Math.round(Look.dp(this, 104)));
    }

    @Override protected void onDraw(Canvas c) {
        float d = Look.dp(this, 1), w = getWidth(), r = 25 * d, y = 36 * d;
        float[] x = {r + 14 * d, w / 2, w - r - 14 * d};
        for (int s = 0; s < 2; s++) {
            float x0 = x[s] + r + 7 * d, x1 = x[s + 1] - r - 7 * d;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(2 * d);
            p.setShader(null);
            p.setColor(Look.alpha(0xffcfe0f5, .13f));
            c.drawLine(x0, y, x1, y, p);
            p.setStyle(Paint.Style.FILL);
            if (lit.x > .01f) {
                p.setColor(0xffffffff);
                p.setShader(new LinearGradient(x[0], 0, x[2], 0, a, b, Shader.TileMode.CLAMP));
                p.setAlpha(Math.round(70 * lit.x));
                c.drawRect(x0, y - d, x1, y + d, p);
                p.setShader(null);
                for (int i = 0; i < 4; i++) {
                    float t = (phase * .42f + i / 4f + s * .13f) % 1, k = (float) Math.sin(Math.PI * t);
                    int col = Look.mix(a, b, (s + t) / 2);
                    p.setColor(Look.alpha(col, .30f * k * lit.x));
                    c.drawCircle(x0 + (x1 - x0) * t, y, 6 * d, p);
                    p.setColor(Look.alpha(Look.mix(col, 0xffffffff, .5f), k * lit.x));
                    c.drawCircle(x0 + (x1 - x0) * t, y, 2.5f * d, p);
                }
            } else if (state == WAIT && s == 0) {
                for (int i = 0; i < 3; i++) {
                    float k = .5f + .5f * (float) Math.sin(phase * 3.4f - i * .9f);
                    p.setColor(Look.alpha(Look.AMBER, .25f + .65f * k));
                    c.drawCircle(x0 + (x1 - x0) * (i + 1) / 4, y, 2.4f * d, p);
                }
            }
        }
        int[] icons = {R.drawable.i_music, R.drawable.i_waves, device};
        String[] words = {"音乐应用", "声澜", name};
        for (int i = 0; i < 3; i++) {
            float on = i == 1 && state == WAIT ? .35f : lit.x;
            int tone = i == 1 && state == WAIT ? Look.AMBER : Look.mix(a, b, i / 2f);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xffffffff);
            p.setShader(new LinearGradient(0, y - r, 0, y + r, Look.alpha(Look.mix(0xffffffff, tone, on), .13f + .20f * on), Look.alpha(tone, .04f + .12f * on), Shader.TileMode.CLAMP));
            c.drawCircle(x[i], y, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(d);
            p.setShader(new LinearGradient(0, y - r, 0, y + r, Look.alpha(Look.mix(0xffffffff, tone, on * .6f), .30f + .45f * on), Look.alpha(tone, .08f + .25f * on), Shader.TileMode.CLAMP));
            c.drawCircle(x[i], y, r - d / 2, p);
            p.setShader(null);
            Drawable icon = getContext().getDrawable(icons[i]).mutate();
            icon.setTint(Look.mix(0xffa9b6c8, 0xffffffff, on));
            int h = Math.round(11.5f * d);
            icon.setBounds(Math.round(x[i]) - h, Math.round(y) - h, Math.round(x[i]) + h, Math.round(y) + h);
            icon.draw(c);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Look.SOFT);
            p.setTypeface(Look.font(i == 1 ? 500 : 400));
            p.setTextSize(Math.min(Look.sp(this, 12), 15 * d));
            String s = words[i];
            float wide = p.measureText(s), room = i == 1 ? w * .3f : w * .40f;
            if (wide > room) {
                p.setTextSize(p.getTextSize() * Math.max(.78f, room / wide));
                wide = p.measureText(s);
            }
            float cx = Math.max(wide / 2 + 2 * d, Math.min(w - wide / 2 - 2 * d, x[i]));
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText(s, cx, y + r + 22 * d, p);
        }
    }
}
