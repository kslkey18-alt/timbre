package dev.timbre.sound;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.PowerManager;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.TextView;

/** Colours, sizes and the small shared pieces of the interface. */
final class Look {
    static final int NIGHT = 0xff070a12, TEXT = 0xfff4f7fb, SOFT = 0xb3e6edf7, FAINT = 0x7ad6e0ee, AMBER = 0xffffc46b;
    static final PathInterpolator EASE = new PathInterpolator(.2f, 0, 0, 1);

    private Look() {}

    static float dp(View v, float n) { return n * v.getResources().getDisplayMetrics().density; }
    static int px(Context c, float n) { return Math.round(n * c.getResources().getDisplayMetrics().density); }
    static float sp(View v, float n) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, n, v.getResources().getDisplayMetrics());
    }

    /** Two colours for each sound. The whole screen moves between them. */
    static int[] tint(String preset) {
        switch (preset) {
            case "通透": return new int[]{0xff4fe3e0, 0xff8cf7b8};
            case "人声": return new int[]{0xffff8fa8, 0xffffc08a};
            case "宽阔": return new int[]{0xff6f9bff, 0xffbd8bff};
            case "低音": return new int[]{0xffff5d6c, 0xffff9d4d};
            case "空气感": return new int[]{0xff74c5ff, 0xffd3f1ff};
            case "温暖": return new int[]{0xffff9254, 0xffffd37a};
            case "对白": return new int[]{0xff45d49a, 0xffc4ec7c};
            case "平直": return new int[]{0xff8593a6, 0xffc2ccd8};
            default: return new int[]{0xffa6f25c, 0xff4fe0a8};
        }
    }

    static int mix(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int r = 0;
        for (int s = 0; s < 32; s += 8) {
            int x = a >>> s & 255, y = b >>> s & 255;
            r |= Math.round(x + (y - x) * t) << s;
        }
        return r;
    }
    static int alpha(int color, float a) {
        return color & 0xffffff | Math.round(Math.max(0, Math.min(1, a)) * 255) << 24;
    }

    static Typeface font(int weight) { return Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), weight, false); }

    static TextView text(Context c, CharSequence s, float sp, int weight, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTypeface(font(weight));
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    static Drawable icon(Context c, int id, int color, float dp) {
        Drawable d = c.getDrawable(id).mutate();
        d.setTint(color);
        int n = px(c, dp);
        d.setBounds(0, 0, n, n);
        return d;
    }

    /** True where the system or the battery asks for less movement. */
    static boolean calm(Context c) {
        if (!ValueAnimator.areAnimatorsEnabled()) return true;
        PowerManager p = c.getSystemService(PowerManager.class);
        return p != null && p.isPowerSaveMode();
    }

    static void tick(View v) {
        v.performHapticFeedback(Build.VERSION.SDK_INT >= 34 ? HapticFeedbackConstants.SEGMENT_FREQUENT_TICK : HapticFeedbackConstants.CLOCK_TICK);
    }
    static void bump(View v, boolean on) {
        v.performHapticFeedback(Build.VERSION.SDK_INT >= 34
            ? on ? HapticFeedbackConstants.TOGGLE_ON : HapticFeedbackConstants.TOGGLE_OFF : HapticFeedbackConstants.VIRTUAL_KEY);
    }

    /** Gives under the finger and springs back. */
    static void press(final View v, final float depth) {
        final Spring scale = new Spring(1, .28f, .62f, new Spring.Moved() {
            @Override public void at(float x) { v.setScaleX(x); v.setScaleY(x); }
        });
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View view, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN && v.isEnabled()) scale.to(depth, calm(v.getContext()));
                else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) scale.to(1, calm(v.getContext()));
                return false;
            }
        });
    }

    /** A pane of dark glass: a tinted body, light along the upper edge, a hairline around it. */
    static final class Glass extends Drawable {
        private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG), sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final float radius, line;
        private float strength = 1;
        private int tint = 0xffa9c4e8;
        private boolean solid;

        Glass(Context c, float radiusDp) {
            float d = c.getResources().getDisplayMetrics().density;
            radius = radiusDp * d;
            line = Math.max(1, d);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(line);
        }
        Glass solid() { solid = true; return this; }
        Glass strength(float s) { strength = s; shade(); invalidateSelf(); return this; }
        Glass tint(int color) { if (color != tint) { tint = color; shade(); invalidateSelf(); } return this; }

        @Override protected void onBoundsChange(android.graphics.Rect b) { shade(); }
        private void shade() {
            android.graphics.Rect b = getBounds();
            if (b.isEmpty()) return;
            int top = mix(0xffffffff, tint, .35f), low = mix(0xffffffff, tint, .7f);
            body.setShader(new LinearGradient(b.left, b.top, b.left + b.width() * .35f, b.bottom,
                alpha(top, .115f * strength), alpha(low, .045f * strength), Shader.TileMode.CLAMP));
            edge.setShader(new LinearGradient(b.left, b.top, b.left + b.width() * .5f, b.bottom,
                new int[]{alpha(top, .36f * strength), alpha(low, .07f * strength), alpha(low, .15f * strength)},
                new float[]{0, .55f, 1}, Shader.TileMode.CLAMP));
            sheen.setShader(new LinearGradient(0, b.top, 0, b.top + Math.min(b.height(), radius * 1.6f),
                alpha(0xffffffff, .07f * strength), 0x00ffffff, Shader.TileMode.CLAMP));
        }
        @Override public void draw(Canvas c) {
            r.set(getBounds());
            if (solid) {
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setColor(0xff10161f);
                c.drawRoundRect(r, radius, radius, p);
            }
            c.drawRoundRect(r, radius, radius, body);
            c.drawRoundRect(r, radius, radius, sheen);
            r.inset(line / 2, line / 2);
            c.drawRoundRect(r, radius - line / 2, radius - line / 2, edge);
        }
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(android.graphics.ColorFilter f) {}
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        @Override public void getOutline(android.graphics.Outline o) { o.setRoundRect(getBounds(), radius); }
    }

}
