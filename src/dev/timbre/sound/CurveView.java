package dev.timbre.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/** The ten bands as one glowing line that can be pulled. */
final class CurveView extends View {
    interface Pull {
        void selected(int band);
        /** @param done the finger has left */
        void pulled(int band, float db, boolean done);
    }

    private static final String[] LABEL = {"31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k"};
    private final float[] from = new float[10], to = new float[10], now = new float[10];
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path line = new Path(), area = new Path(), base = new Path();
    private final RectF tag = new RectF();
    private final Spring morph, range, held, hue;
    private final Pull pull;
    private int a0, b0, a1, b1, selected = 6, drag = -1;
    private float grabY, grabDb;
    private Fit fit = Fit.NONE;
    private float share = 1;

    CurveView(Context c, Pull pull) {
        super(c);
        this.pull = pull;
        int[] t = Look.tint("通透");
        a0 = a1 = t[0];
        b0 = b1 = t[1];
        Spring.Moved redraw = new Spring.Moved() {
            @Override public void at(float x) { invalidate(); }
        };
        morph = new Spring(1, .55f, .68f, redraw);
        range = new Spring(6, .5f, 1, redraw);
        held = new Spring(0, .3f, .65f, redraw);
        hue = new Spring(1, .7f, 1, redraw);
        setContentDescription("均衡曲线。用下面的按钮选择频段和调整增益");
    }

    private boolean still() { return !isLaidOut() || Look.calm(getContext()); }

    void show(String preset, float[] gains, Fit fit, float share) {
        int[] t = Look.tint(preset);
        if (t[0] != a1 || t[1] != b1) {
            a0 = Look.mix(a0, a1, hue.x);
            b0 = Look.mix(b0, b1, hue.x);
            a1 = t[0];
            b1 = t[1];
            hue.snap(0);
            hue.to(1, still());
        }
        if (this.fit != fit || this.share != share) {
            this.fit = fit;
            this.share = share;
            invalidate();
        }
        if (drag >= 0 || java.util.Arrays.equals(to, gains)) return;
        step();
        System.arraycopy(now, 0, from, 0, 10);
        System.arraycopy(gains, 0, to, 0, 10);
        morph.snap(0);
        morph.to(1, still());
        scale();
    }

    void select(int band) {
        selected = band;
        invalidate();
    }

    private void step() { for (int i = 0; i < 10; i++) now[i] = from[i] + (to[i] - from[i]) * morph.x; }
    private void scale() {
        float m = 0;
        for (float v : to) m = Math.max(m, Math.abs(v));
        range.to(m > 6 ? 12 : 6, still());
    }

    private float left() { return Look.dp(this, 30); }
    private float x(float band) { return left() + (getWidth() - left() - Look.dp(this, 16)) * band / 9; }
    private float top() { return Look.dp(this, 26); }
    private float bottom() { return getHeight() - Look.dp(this, 30); }
    private float y(float db) { return top() + (bottom() - top()) * (range.x - db) / (2 * range.x); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                int band = Math.max(0, Math.min(9, Math.round((e.getX() - left()) * 9 / (x(9) - left()))));
                getParent().requestDisallowInterceptTouchEvent(true);
                step();
                System.arraycopy(to, 0, from, 0, 10);
                morph.snap(1);
                drag = selected = band;
                grabY = e.getY();
                grabDb = to[band];
                held.to(1, still());
                Look.tick(this);
                pull.selected(band);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (drag < 0) return false;
                float slack = Look.dp(this, 5), dy = grabY - e.getY();
                if (Math.abs(dy) <= slack && to[drag] == grabDb) return true;
                float db = grabDb + (dy - Math.signum(dy) * slack) * 2 * range.x / (bottom() - top());
                db = Math.max(-12, Math.min(12, Math.round(db * 2) / 2f));
                if (db != to[drag]) {
                    if (db == Math.rint(db)) Look.tick(this);
                    from[drag] = to[drag] = db;
                    if (Math.abs(db) >= range.goal) range.to(12, still());
                    pull.pulled(drag, db, false);
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (drag < 0) return false;
                int band = drag;
                drag = -1;
                held.to(0, still());
                scale();
                if (to[band] != grabDb) pull.pulled(band, to[band], true);
                return true;
            }
            default: return false;
        }
    }

    @Override protected void onDraw(Canvas c) {
        step();
        float d = Look.dp(this, 1), w = getWidth();
        int a = Look.mix(a0, a1, hue.x), b = Look.mix(b0, b1, hue.x);
        // Rulers
        p.setTypeface(Look.font(400));
        p.setTextSize(Look.sp(this, 10));
        p.setStrokeWidth(d);
        for (int i = -2; i <= 2; i++) {
            float db = range.x * i / 2, y = y(db);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(Look.alpha(0xffcfe0f5, i == 0 ? .20f : .07f));
            c.drawLine(left() - 2 * d, y, w - 8 * d, y, p);
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.LEFT);
            p.setColor(Look.FAINT);
            int n = Math.round(range.goal * i / 2);
            c.drawText(n > 0 ? "+" + n : String.valueOf(n), 2 * d, y + 3.5f * d, p);
        }
        // The band under the finger lights up
        float sx = x(selected), lit = .5f + .5f * held.x;
        p.setShader(new LinearGradient(0, top(), 0, bottom(), Look.alpha(a, .05f + .20f * held.x), Look.alpha(a, 0), Shader.TileMode.CLAMP));
        tag.set(sx - 15 * d, top() - 6 * d, sx + 15 * d, bottom());
        c.drawRoundRect(tag, 15 * d, 15 * d, p);
        p.setShader(null);

        // The device's own correction, dashed
        if (fit != Fit.NONE) {
            base.rewind();
            for (int i = 0; i <= 72; i++) {
                float band = i / 8f, hz = (float) (31.25 * Math.pow(2, band));
                float at = fit.at(hz) * Math.min(1, share), y = y(Math.max(-range.x, Math.min(range.x, at)));
                if (i == 0) base.moveTo(x(band), y);
                else base.lineTo(x(band), y);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.4f * d);
            p.setPathEffect(new DashPathEffect(new float[]{4 * d, 4 * d}, 0));
            p.setColor(Look.alpha(0xffdce8f7, .42f));
            c.drawPath(base, p);
            p.setPathEffect(null);
        }

        line.rewind();
        for (int i = 0; i < 10; i++) {
            float x = x(i), y = y(now[i]);
            if (i == 0) {
                line.moveTo(x, y);
                continue;
            }
            float px = x(i - 1), py = y(now[i - 1]), k = (x - px) * .44f;
            line.cubicTo(px + k, py, x - k, y, x, y);
        }
        area.set(line);
        area.lineTo(x(9), bottom());
        area.lineTo(x(0), bottom());
        area.close();
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, top(), 0, bottom(), Look.alpha(a, .30f), Look.alpha(b, 0), Shader.TileMode.CLAMP));
        c.drawPath(area, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        Shader along = new LinearGradient(x(0), 0, x(9), 0, a, b, Shader.TileMode.CLAMP);
        p.setShader(along);
        for (int g = 3; g >= 0; g--) {
            p.setStrokeWidth((g == 0 ? 2.6f : 2.6f + g * 4.5f) * d);
            p.setAlpha(g == 0 ? 255 : Math.round((30 - g * 6) * (1 + .5f * held.x)));
            c.drawPath(line, p);
        }
        p.setAlpha(255);
        p.setShader(null);
        for (int i = 0; i < 10; i++) {
            float x = x(i), y = y(now[i]);
            boolean me = i == selected;
            p.setStyle(Paint.Style.FILL);
            if (me) {
                p.setColor(Look.alpha(Look.mix(a, b, i / 9f), .22f + .12f * held.x));
                c.drawCircle(x, y, (11 + 7 * held.x) * d, p);
            }
            p.setColor(me ? 0xffffffff : 0xff0d1420);
            c.drawCircle(x, y, (me ? 5.6f + 1.4f * held.x : 3.7f) * d, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.9f * d);
            p.setColor(Look.mix(a, b, i / 9f));
            c.drawCircle(x, y, (me ? 5.6f + 1.4f * held.x : 3.7f) * d, p);
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Look.font(me ? 600 : 400));
            p.setColor(me ? Look.TEXT : Look.FAINT);
            c.drawText(LABEL[i], x, getHeight() - 9 * d, p);
        }
        // The value rises above the finger while it pulls
        if (held.x > .02f) {
            float v = to[selected], up = 34 * d + 10 * d * held.x, y = Math.max(16 * d, y(now[selected]) - up);
            float half = 29 * d, x = Math.max(half + d, Math.min(w - half - d, sx));
            tag.set(x - half, y - 14 * d, x + half, y + 14 * d);
            p.setColor(Look.alpha(Look.mix(a, b, selected / 9f), Math.min(1, held.x)));
            c.drawRoundRect(tag, 14 * d, 14 * d, p);
            p.setColor(Look.alpha(0xff071018, Math.min(1, held.x)));
            p.setTypeface(Look.font(600));
            p.setTextSize(Look.sp(this, 13));
            c.drawText(text(v), x, y + 4.8f * d, p);
        }
        p.setStrokeCap(Paint.Cap.BUTT);
    }

    static String text(float db) { return (db > 0 ? "+" : db < 0 ? "−" : "") + String.format(java.util.Locale.ROOT, "%.1f", Math.abs(db)); }
}
