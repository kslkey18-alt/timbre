package dev.timbre.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Matrix;
import android.os.Build;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/** The switch: a drop of glass that fills with moving colour while the sound is on. */
final class Orb extends View implements Choreographer.FrameCallback {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Matrix turn = new Matrix();
    private final Spring lit = spring(0, .75f, .8f), press = spring(0, .3f, .55f), tone = spring(1, .8f, 1), amber = spring(0, .6f, 1);
    private int a0, b0, a1, b1;
    private boolean on, waiting, live, posted;
    private float phase;
    private long last;
    private String label = "";
    private Drop drop;

    Orb(Context c) {
        super(c);
        int[] t = Look.tint("通透");
        a0 = a1 = t[0];
        b0 = b1 = t[1];
        if (Build.VERSION.SDK_INT >= 33 && !Sea.plain) drop = new Drop();
        setClickable(true);
        setFocusable(true);
        setDefaultFocusHighlightEnabled(false);
    }

    private Spring spring(float start, float response, float damping) {
        return new Spring(start, response, damping, new Spring.Moved() {
            @Override public void at(float x) { invalidate(); }
        });
    }

    void set(boolean on, boolean waiting, String label, String preset) {
        int[] t = Look.tint(preset);
        boolean still = !live || Look.calm(getContext());
        if (t[0] != a1 || t[1] != b1) {
            a0 = Look.mix(a0, a1, tone.x);
            b0 = Look.mix(b0, b1, tone.x);
            a1 = t[0];
            b1 = t[1];
            tone.snap(0);
            tone.to(1, still);
        }
        this.waiting = waiting;
        if (this.on != on || lit.goal != (on ? waiting ? .42f : 1 : 0)) lit.to(on ? waiting ? .42f : 1 : 0, still);
        this.on = on;
        amber.to(on && waiting ? 1 : 0, still);
        if (!label.equals(this.label)) {
            this.label = label;
            setContentDescription("全局音效，" + label);
            invalidate();
        }
    }

    void live(boolean yes) {
        live = yes;
        last = 0;
        wake();
    }
    private void wake() {
        if (posted || !live || !isAttachedToWindow() || Look.calm(getContext())) return;
        posted = true;
        Choreographer.getInstance().postFrameCallback(this);
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); wake(); }
    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        Choreographer.getInstance().removeFrameCallback(this);
        posted = false;
    }
    @Override public void doFrame(long t) {
        posted = false;
        if (!live) return;
        if (last == 0 || t - last >= 15_000_000L) {
            if (last != 0) phase += Math.min(.05f, (t - last) / 1e9f) * (.25f + .75f * lit.x);
            last = t;
            if (isShown()) invalidate();
        }
        wake();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int act = e.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            float dx = e.getX() - getWidth() / 2f, dy = e.getY() - getHeight() / 2f, r = radius() * 1.12f;
            if (dx * dx + dy * dy > r * r) return false;
            press.to(1, Look.calm(getContext()));
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            press.to(0, Look.calm(getContext()));
        }
        return super.onTouchEvent(e);
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo i) {
        super.onInitializeAccessibilityNodeInfo(i);
        i.setClassName("android.widget.Switch");
        i.setCheckable(true);
        i.setChecked(on);
    }

    private float radius() { return Math.min(getWidth(), getHeight()) * .335f; }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), r = radius() * (1 - .055f * press.x), x = w / 2, y = h / 2, d = getResources().getDisplayMetrics().density;
        int a = Look.mix(Look.mix(a0, a1, tone.x), Look.AMBER, .8f * amber.x), b = Look.mix(Look.mix(b0, b1, tone.x), Look.AMBER, .8f * amber.x);
        paint.setStyle(Paint.Style.FILL);
        if (drop != null && c.isHardwareAccelerated()) {
            drop.set(x, y, r, phase, lit.x, press.x, a, b);
            paint.setShader(drop.shader);
            c.drawRect(0, 0, w, h, paint);
        } else {
            paint.setShader(new RadialGradient(x, y, r * 1.45f, new int[]{Look.alpha(a, .4f * lit.x), Look.alpha(a, 0)}, new float[]{.62f, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r * 1.45f, paint);
            paint.setShader(new RadialGradient(x - r * .3f, y - r * .4f, r * 1.7f,
                new int[]{Look.mix(0xff2a3546, a, lit.x), Look.mix(0xff141b27, Look.mix(b, 0xff101828, .45f), lit.x), 0xff0a0f18}, new float[]{0, .55f, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r, paint);
        }
        // Two thin arcs circle the drop. They run while it is on and only breathe while it waits.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        float ring = r * 1.16f + 2 * d * lit.x;
        box.set(x - ring, y - ring, x + ring, y + ring);
        SweepGradient sweep = new SweepGradient(x, y, new int[]{Look.alpha(a, 0), Look.alpha(a, .9f), Look.alpha(b, 0), Look.alpha(b, 0), Look.alpha(b, .7f), Look.alpha(a, 0)},
            new float[]{0, .22f, .34f, .5f, .72f, .84f});
        turn.setRotate(phase * 34, x, y);
        sweep.setLocalMatrix(turn);
        paint.setShader(sweep);
        paint.setStrokeWidth(1.8f * d);
        float breath = waiting ? .45f + .4f * (float) Math.sin(phase * 5) : 1;
        paint.setAlpha(Math.round(255 * Math.min(1, waiting ? 1 : lit.x) * breath));
        c.drawOval(box, paint);
        paint.setShader(null);
        paint.setColor(Look.alpha(0xffffffff, .10f));
        paint.setStrokeWidth(d);
        c.drawOval(box, paint);

        // The sign and its caption.
        int ink = Look.mix(0xffc9d5e4, 0xffffffff, lit.x);
        float g = r * .19f, cy = y - r * .10f;
        paint.setColor(ink);
        paint.setStrokeWidth(r * .042f);
        box.set(x - g, cy - g, x + g, cy + g);
        c.drawArc(box, -58, 296, false, paint);
        c.drawLine(x, cy - g * 1.32f, x, cy - g * .18f, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Look.font(500));
        paint.setTextSize(Math.min(Look.sp(this, 13), r * .19f));
        paint.setAlpha(225);
        c.drawText(label, x, y + r * .42f, paint);
        paint.setAlpha(255);
    }

    private static final class Drop {
        private static final String CODE =
            "float sq(float x) { return x * x; } uniform float2 mid; uniform float radius, time, lit, press; uniform float3 a, b;"
            + "half4 main(float2 p) {"
            + "  float2 q = (p - mid) / radius; float d = length(q); float aa = 1.5 / radius;"
            + "  float glow = exp(-max(d - 1., 0.) * 4.6) * smoothstep(1.49, 1.05, d);"
            + "  float3 halo = mix(a, b, .5 + .5 * q.x) * glow * (.05 + .42 * lit);"
            + "  float3 col = halo; float alpha = glow * (.05 + .42 * lit);"
            + "  if (d < 1. + aa) {"
            + "    float z = sqrt(max(0., 1. - d * d));"
            // Refraction: the colour inside looks bent towards the rim.
            + "    float2 w = q * (1.35 + .9 * (1. - z)) + float2(0., .12 * press);"
            + "    float m = sin(w.x * 2.1 + time * .8 + 1.7 * sin(w.y * 1.9 - time * .55));"
            + "    float n = sin(w.y * 2.5 - time * .65 + 1.6 * sin(w.x * 2.2 + time * .45 + m * .6));"
            + "    float f = clamp(.5 + .27 * (m + n), 0., 1.);"
            + "    float veil = smoothstep(.35, 1., .5 + .5 * sin((w.x + w.y * 1.3) * 3.2 + n * 1.8 - time * .9));"
            + "    float3 deep = mix(a, b, .5) * .16 + float3(.012, .018, .035);"
            + "    float3 fluid = mix(deep, mix(a, b, f), .30 + .55 * f) + veil * mix(b, float3(1.), .35) * .20;"
            + "    fluid *= .62 + .38 * z;"
            + "    float3 empty = float3(.055, .075, .110) + float3(.05, .065, .09) * (z * .7 - q.y * .35) + mix(a, b, f) * .035;"
            + "    float3 body = mix(empty, fluid, lit);"
            + "    float rim = pow(1. - z, 2.6);"
            + "    body += rim * (mix(float3(.32, .38, .48), mix(b, float3(1.), .45), lit)) * (.55 + .45 * -q.y);"
            + "    body += float3(1.) * .46 * exp(-sq(length((q - float2(-.30, -.60)) * float2(1., 2.1)) / .30));"
            + "    body += float3(1.) * .10 * exp(-sq(length(q - float2(.52, .55)) / .16));"
            + "    float bounce = smoothstep(.55, .98, d) * smoothstep(.1, .95, q.y);"
            + "    body += bounce * mix(float3(.10, .13, .18), b * .55, lit);"
            + "    body = mix(body, body * .60, smoothstep(.62, .0, length((q - float2(0., .10)) * float2(1.05, 1.0))) * .50);"
            + "    float edge = 1. - smoothstep(1. - aa, 1. + aa, d);"
            + "    col = mix(col, clamp(body, 0., 1.), edge); alpha = mix(alpha, 1., edge);"
            + "  }"
            + "  return half4(half3(clamp(col, 0., 1.)), clamp(alpha, 0., 1.)); }";
        final RuntimeShader shader = new RuntimeShader(CODE);
        void set(float x, float y, float r, float time, float lit, float press, int a, int b) {
            shader.setFloatUniform("mid", x, y);
            shader.setFloatUniform("radius", r);
            shader.setFloatUniform("time", time);
            shader.setFloatUniform("lit", Math.max(0, Math.min(1.1f, lit)));
            shader.setFloatUniform("press", press);
            shader.setFloatUniform("a", (a >> 16 & 255) / 255f, (a >> 8 & 255) / 255f, (a & 255) / 255f);
            shader.setFloatUniform("b", (b >> 16 & 255) / 255f, (b >> 8 & 255) / 255f, (b & 255) / 255f);
        }
    }
}
