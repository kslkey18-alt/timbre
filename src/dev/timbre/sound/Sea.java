package dev.timbre.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.view.Choreographer;
import android.view.View;

/**
 * The moving background: ribbons of silk on dark water.
 *
 * It shows settings, never the music: colour and shape come from the chosen sound,
 * brightness and pace from the switch. The app has no access to what is playing.
 */
final class Sea extends View implements Choreographer.FrameCallback {
    /** Set by tests to look at the version for Android 12 and older. */
    static boolean plain;

    private static final long IDLE_AFTER = 9_000_000_000L;
    private final float[] from = new float[10], to = new float[10], now = new float[10];
    private final Spring on = spring(0, 1.1f, 1), morph = spring(1, .9f, .72f), hush = spring(0, .6f, 1), touch = spring(0, .5f, 1);
    private int a0, b0, a1, b1;
    private float phase, ring = 1, heartX, heartY;
    private boolean live, posted, seen;
    private long last, busyUntil;
    private Silk silk;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    Sea(Context c) {
        super(c);
        int[] t = Look.tint("通透");
        a0 = a1 = t[0];
        b0 = b1 = t[1];
        if (Build.VERSION.SDK_INT >= 33 && !plain) silk = new Silk();
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private Spring spring(float start, float response, float damping) {
        return new Spring(start, response, damping, new Spring.Moved() {
            @Override public void at(float x) { if (seen) touchUp(); }
        });
    }

    /** Something changed: draw it, and stay at full pace for a while. */
    private void touchUp() {
        busyUntil = System.nanoTime() + IDLE_AFTER;
        invalidate();
        wake();
    }

    void sound(String preset, float[] gains, boolean dragging) {
        int[] t = Look.tint(preset);
        boolean same = t[0] == a1 && t[1] == b1;
        for (int i = 0; same && i < 10; i++) same = to[i] == gains[i] / 8;
        if (same) return;
        a0 = colorA();
        b0 = colorB();
        shape();
        System.arraycopy(now, 0, from, 0, 10);
        for (int i = 0; i < 10; i++) to[i] = gains[i] / 8;
        a1 = t[0];
        b1 = t[1];
        if (dragging) {
            System.arraycopy(to, 0, from, 0, 10);
            a0 = a1;
            b0 = b1;
        }
        morph.snap(0);
        morph.to(1, !seen || Look.calm(getContext()));
    }

    void power(boolean lit, boolean splash) {
        if (on.goal == (lit ? 1 : 0)) return;
        boolean still = !seen || Look.calm(getContext());
        on.to(lit ? 1 : 0, still);
        if (splash && !still) splash();
    }

    /** One wave running out from the heart of the screen. */
    void splash() {
        if (Look.calm(getContext())) return;
        ring = 0;
        touchUp();
    }

    /** 0 on the main page, 1 behind pages with more to read. */
    void hush(float h) { hush.to(h, !seen || Look.calm(getContext())); }
    void lean(float t) { touch.to(t, !seen || Look.calm(getContext())); }

    void heart(float x, float y) {
        if (heartX == x && heartY == y) return;
        heartX = x;
        heartY = y;
        invalidate();
    }

    void live(boolean yes) {
        live = yes;
        last = 0;
        if (yes) touchUp();
    }

    private void wake() {
        if (posted || !live || !isAttachedToWindow() || Look.calm(getContext())) return;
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
        if (!live) return;
        long step = t - last;
        // Slow water needs no 120 pictures a second: 60, and 30 once nobody touches it.
        long pace = System.nanoTime() < busyUntil ? 15_000_000L : 31_000_000L;
        if (last == 0 || step >= pace) {
            float dt = last == 0 ? .016f : Math.min(.05f, step / 1e9f);
            last = t;
            phase += dt * (.22f + .55f * on.x + .9f * touch.x);
            if (ring < 1) ring = Math.min(1, ring + dt / 1.5f);
            invalidate();
        }
        wake();
    }

    private int colorA() { return Look.mix(a0, a1, morph.x); }
    private int colorB() { return Look.mix(b0, b1, morph.x); }
    private void shape() { for (int i = 0; i < 10; i++) now[i] = from[i] + (to[i] - from[i]) * morph.x; }

    @Override protected void onDraw(Canvas c) {
        seen = true;
        float w = getWidth(), h = getHeight(), unit = getResources().getDisplayMetrics().density;
        float hx = heartX == 0 ? w / 2 : heartX, hy = heartY == 0 ? h * .34f : heartY;
        shape();
        if (silk != null && c.isHardwareAccelerated()) {
            silk.set(w, h, unit, hx, hy, phase, on.x, hush.x, ring, colorA(), colorB(), now);
            paint.setShader(silk.shader);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
        } else {
            waves(c, w, h, hx, hy, unit);
        }
    }

    /** The same picture from plain lines, for versions without shaders. */
    private void waves(Canvas c, float w, float h, float hx, float hy, float unit) {
        int a = colorA(), b = colorB();
        float lit = .25f + .75f * on.x, open = 1 - .62f * hush.x;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, 0, 0, h, 0xff060910, 0xff0b1220, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, paint);
        float r = 210 * unit;
        paint.setShader(new RadialGradient(hx, hy, r, Look.alpha(a, .22f * lit * open), Look.alpha(a, 0), Shader.TileMode.CLAMP));
        c.drawCircle(hx, hy, r, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(unit * .8f);
        for (int k = 0; k < 3; k++) {
            paint.setShader(new LinearGradient(0, 0, w, 0, Look.alpha(a, 1), Look.alpha(b, 1), Shader.TileMode.CLAMP));
            for (int l = 0; l < 13; l++) {
                float v = l / 6f - 1;
                path.rewind();
                for (int i = 0; i <= 36; i++) {
                    float x = i / 36f;
                    float y = ribbon(x, k) + v * thick(x, k);
                    if (i == 0) path.moveTo(0, y * h);
                    else path.lineTo(x * w, y * h);
                }
                paint.setAlpha(Math.round(255 * (1 - v * v * .8f) * (.34f - .06f * k) * lit * open));
                c.drawPath(path, paint);
            }
        }
        if (ring < 1) {
            paint.setShader(null);
            paint.setColor(a);
            paint.setStrokeWidth(18 * unit);
            paint.setAlpha(Math.round(70 * (1 - ring)));
            c.drawCircle(hx, hy, ring * 520 * unit, paint);
        }
        paint.setShader(null);
        paint.setAlpha(255);
        paint.setStyle(Paint.Style.FILL);
    }
    private float ribbon(float x, int k) {
        double s = 0;
        for (int i = 0; i < 10; i++) {
            double d = (x - (i + .5) / 10) * 7.5;
            s += now[i] * Math.exp(-d * d);
        }
        double w1 = Math.sin(x * (3.1 + k * .9) + phase * (.55 + .13 * k) + k * 1.9), w2 = Math.sin(x * (6.7 - k * .6) - phase * (.38 + .09 * k) + k * 4.1);
        return (float) (.665 + .05 * k - s * (.085 - .014 * k) * (.35 + .65 * on.x) + (w1 * .03 + w2 * .016) * (.55 + .45 * on.x));
    }
    private float thick(float x, int k) {
        return (float) (.022 + .034 * (.5 + .5 * Math.sin(x * 4.3 + phase * .41 + k * 2.3)) + .012 * on.x);
    }

    /** Kept apart so that older versions never load RuntimeShader. */
    private static final class Silk {
        private static final String CODE =
            "float sq(float x) { return x * x; } uniform float2 size; uniform float time, lit, hush, ring, unit; uniform float2 heart;"
            + "uniform float3 a, b; uniform float curve[10];"
            + "float shape(float x) { float s = 0; for (int i = 0; i < 10; i++) { float d = (x - (float(i) + .5) / 10.) * 7.5; s += curve[i] * exp(-d * d); } return s; }"
            // Squares are written out: pow() of a negative number is undefined on a GPU.
            // Threads run along a ribbon. Where it turns edge-on they crowd, so they fade into a sheen before they shimmer.
            + "float silk(float y, float f, float h, float n) {"
            + "  float v = (y - f) / h; float in1 = 1. - smoothstep(.62, 1., abs(v));"
            + "  float t = .5 + .5 * cos(v * n * 3.14159); t = t * t * t;"
            + "  float px = 2. * h * size.y / n; float clear = smoothstep(3., 9., px / (unit * .8));"
            + "  float rim = smoothstep(.55, .95, abs(v)) * in1;"
            + "  return in1 * mix(.30, .10 + .95 * t, clear) + rim * .35; }"
            + "half4 main(float2 p) {"
            + "  float2 u = p / size; float e = .35 + .65 * lit;"
            + "  float3 col = mix(float3(.022, .032, .058), float3(.036, .058, .102), u.y);"
            + "  float3 tint = mix(a, b, u.x);"
            + "  float r = length(p - heart) / unit;"
            + "  col += a * (.17 * e) * exp(-r * r / 26000.) + b * (.07 * e) * exp(-sq(length(p - heart - float2(120., 90.) * unit) / unit) / 30000.);"
            + "  float band = exp(-sq((r - ring * 620.) / 26.)) * (1. - ring);"
            + "  float s = shape(u.x);"
            + "  for (int i = 0; i < 4; i++) {"
            + "    float k = float(i);"
            + "    float w1 = sin(u.x * (3.1 + k * .9) + time * (.55 + .13 * k) + k * 1.9);"
            + "    float w2 = sin(u.x * (6.7 - k * .6) - time * (.38 + .09 * k) + k * 4.1);"
            + "    float f = .655 + .045 * k - s * (.085 - .014 * k) * e + (w1 * .030 + w2 * .016) * (.55 + .45 * lit) - band * .018;"
            + "    float h = .016 + .046 * (.5 + .5 * sin(u.x * 4.3 + time * .41 + k * 2.3)) + .010 * lit;"
            + "    float g = silk(u.y, f, h, 15. + 5. * k);"
            + "    float3 c = mix(a, b, clamp(u.x * .75 + .22 * k - .12 + .2 * w1, 0., 1.));"
            + "    col += c * g * (.36 - .06 * k) * (.20 + .80 * lit);"
            + "    col += c * (.075 * e) * exp(-sq((u.y - f) / .13));"
            + "  }"
            + "  col += tint * band * .42;"
            + "  col = mix(col, col * .30 + float3(.008, .012, .022), hush);"
            + "  col *= 1. - .28 * smoothstep(.55, 1.05, u.y);"
            + "  float n = fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453);"
            + "  col += (n - .5) / 170.;"
            + "  return half4(half3(clamp(col, 0., 1.)), 1.); }";

        final RuntimeShader shader = new RuntimeShader(CODE);

        void set(float w, float h, float unit, float x, float y, float time, float lit, float hush, float ring, int a, int b, float[] curve) {
            shader.setFloatUniform("size", w, h);
            shader.setFloatUniform("unit", unit);
            shader.setFloatUniform("heart", x, y);
            shader.setFloatUniform("time", time);
            shader.setFloatUniform("lit", lit);
            shader.setFloatUniform("hush", hush);
            shader.setFloatUniform("ring", ring);
            color("a", a);
            color("b", b);
            shader.setFloatUniform("curve", curve);
        }
        private void color(String name, int c) {
            shader.setFloatUniform(name, (c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f);
        }
    }
}
