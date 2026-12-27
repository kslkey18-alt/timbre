package dev.timbre.sound;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Rows, buttons and panes that several places use. */
final class Kit {
    private Kit() {}

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    static LinearLayout line(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    static LinearLayout.LayoutParams wide(Context c, float top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = Look.px(c, top);
        return p;
    }
    static LinearLayout.LayoutParams rest() { return new LinearLayout.LayoutParams(0, -2, 1); }

    static LinearLayout pane(Context c, float radius, float pad) {
        LinearLayout l = column(c);
        l.setBackground(new Look.Glass(c, radius));
        int n = Look.px(c, pad);
        l.setPadding(n, n, n, n);
        return l;
    }

    static TextView title(Context c, String s) {
        TextView t = Look.text(c, s, 30, 700, Look.TEXT);
        t.setAccessibilityHeading(true);
        return t;
    }
    static TextView heading(Context c, String s) {
        TextView t = Look.text(c, s, 13, 500, Look.FAINT);
        t.setPadding(Look.px(c, 6), Look.px(c, 24), 0, Look.px(c, 10));
        t.setAccessibilityHeading(true);
        return t;
    }
    static TextView note(Context c, CharSequence s) {
        TextView t = Look.text(c, s, 14, 400, Look.SOFT);
        t.setLineSpacing(Look.px(c, 5), 1);
        t.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_BALANCED);
        return t;
    }

    /** A round glass button with a sign. */
    static ImageView round(Context c, int icon, String says, View.OnClickListener go) {
        ImageView v = new ImageView(c);
        v.setScaleType(ImageView.ScaleType.CENTER);
        v.setImageDrawable(sized(c, icon, Look.TEXT, 20));
        v.setBackground(new Look.Glass(c, 22));
        v.setContentDescription(says);
        v.setLayoutParams(new LinearLayout.LayoutParams(Look.px(c, 44), Look.px(c, 44)));
        v.setOnClickListener(go);
        v.setFocusable(true);
        Look.press(v, .88f);
        return v;
    }

    /** An icon that keeps its size inside an ImageView. */
    static Drawable sized(Context c, int id, int color, final float dp) {
        final int n = Look.px(c, dp);
        Drawable d = Look.icon(c, id, color, dp);
        return new android.graphics.drawable.InsetDrawable(d, 0) {
            @Override public int getIntrinsicWidth() { return n; }
            @Override public int getIntrinsicHeight() { return n; }
        };
    }

    static TextView button(Context c, String s, boolean strong, View.OnClickListener go) {
        TextView t = Look.text(c, s, 15.5f, 600, strong ? 0xff06121a : Look.TEXT);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Look.px(c, 50));
        t.setPadding(Look.px(c, 18), Look.px(c, 10), Look.px(c, 18), Look.px(c, 10));
        t.setBackground(strong ? new Fill(c, 25) : new Look.Glass(c, 25));
        t.setOnClickListener(go);
        t.setFocusable(true);
        Look.press(t, .965f);
        return t;
    }

    /** The two colours of the moment, for the one button that matters. Can fill up like a gauge. */
    static final class Fill extends Drawable {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF r = new android.graphics.RectF();
        private final float radius;
        private int a = Look.tint("通透")[0], b = Look.tint("通透")[1];
        private float level = 1;
        private boolean quiet;
        Fill(Context c, float dp) { radius = dp * c.getResources().getDisplayMetrics().density; }
        void tint(int a, int b) { this.a = a; this.b = b; invalidateSelf(); }
        void level(float l) { level = l; invalidateSelf(); }
        void quiet(boolean q) { quiet = q; invalidateSelf(); }
        @Override public void draw(android.graphics.Canvas c) {
            r.set(getBounds());
            p.setShader(null);
            p.setColor(Look.alpha(0xffcfe0f5, .14f));
            c.drawRoundRect(r, radius, radius, p);
            if (quiet) return;
            p.setColor(0xffffffff);
            p.setShader(new android.graphics.LinearGradient(r.left, r.top, r.right, r.bottom, a, b, android.graphics.Shader.TileMode.CLAMP));
            c.save();
            c.clipRect(r.left, r.top, r.left + r.width() * level, r.bottom);
            c.drawRoundRect(r, radius, radius, p);
            p.setShader(new android.graphics.LinearGradient(0, r.top, 0, r.centerY(), 0x59ffffff, 0x00ffffff, android.graphics.Shader.TileMode.CLAMP));
            c.drawRoundRect(r, radius, radius, p);
            c.restore();
        }
        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(android.graphics.ColorFilter f) {}
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /** A line of settings: sign, words, and a switch, a tick or an arrow. */
    static final class Row extends LinearLayout {
        final TextView name, info;
        final ToggleView toggle;
        private final ImageView end, sign;
        private boolean checked;
        private int shown;

        Row(Context c, int icon, String title, String sub, boolean switches, View.OnClickListener go) {
            super(c);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(Look.px(c, 58));
            setPadding(Look.px(c, 14), Look.px(c, 11), Look.px(c, 14), Look.px(c, 11));
            sign = new ImageView(c);
            sign.setScaleType(ImageView.ScaleType.CENTER);
            sign(icon);
            addView(sign, new LayoutParams(Look.px(c, 24), Look.px(c, 24)));
            LinearLayout words = column(c);
            name = Look.text(c, title, 15.5f, 500, Look.TEXT);
            info = Look.text(c, sub, 12.5f, 400, Look.FAINT);
            info.setLineSpacing(Look.px(c, 3), 1);
            info.setPadding(0, Look.px(c, 5), 0, 0);
            words.addView(name);
            words.addView(info);
            LayoutParams p = rest();
            p.leftMargin = Look.px(c, 14);
            p.rightMargin = Look.px(c, 12);
            addView(words, p);
            sub(sub);
            toggle = switches ? new ToggleView(c) : null;
            end = new ImageView(c);
            end.setScaleType(ImageView.ScaleType.CENTER);
            if (switches) addView(toggle);
            else {
                end.setImageDrawable(sized(c, R.drawable.i_right, 0x80d6e0ee, 16));
                addView(end, new LayoutParams(Look.px(c, 20), Look.px(c, 20)));
            }
            setOnClickListener(go);
            setFocusable(true);
            Look.press(this, .975f);
        }
        void sign(int icon) {
            if (icon == shown) return;
            shown = icon;
            sign.setImageDrawable(sized(getContext(), icon, 0xffcfdbea, 20));
        }
        void sub(String s) {
            if (!TextUtils.equals(info.getText(), s)) info.setText(s);
            info.setVisibility(s == null || s.isEmpty() ? GONE : VISIBLE);
        }
        void show(boolean on, int a, int b) {
            checked = on;
            toggle.show(on, a, b);
        }
        /** One of several choices. */
        Row pick(boolean on, int tint) {
            checked = on;
            end.setImageDrawable(sized(getContext(), R.drawable.i_tick, on ? tint : 0x00ffffff, 18));
            return this;
        }
        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo i) {
            super.onInitializeAccessibilityNodeInfo(i);
            i.setClassName(toggle != null ? "android.widget.Switch" : "android.widget.Button");
            if (toggle != null) {
                i.setCheckable(true);
                i.setChecked(checked);
            }
        }
    }

    static void rule(LinearLayout into) {
        View v = new View(into.getContext());
        v.setBackgroundColor(0x14d6e0ee);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 1);
        p.leftMargin = Look.px(into.getContext(), 52);
        into.addView(v, p);
    }

    static LinearLayout pair(Context c, String key, String value) {
        LinearLayout l = line(c);
        l.setPadding(0, Look.px(c, 7), 0, Look.px(c, 7));
        TextView k = Look.text(c, key, 13, 400, Look.FAINT), v = Look.text(c, value, 13, 500, 0xffdce5f0);
        v.setGravity(Gravity.END);
        LinearLayout.LayoutParams p = rest();
        p.leftMargin = Look.px(c, 16);
        l.addView(k);
        l.addView(v, p);
        return l;
    }

    static void detach(View v) { if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v); }
}
