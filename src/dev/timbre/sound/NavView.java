package dev.timbre.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Three places. The light under the current one glides over. */
final class NavView extends LinearLayout {
    interface Go { void go(int page); }
    private static final String[] NAME = {"声音", "调音", "连接"};
    private static final int[] ICON = {R.drawable.i_waves, R.drawable.i_sliders, R.drawable.i_radio};
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Spring at = new Spring(0, .45f, .74f, new Spring.Moved() {
        @Override public void at(float x) { invalidate(); }
    });
    private int a = Look.tint("通透")[0], b = Look.tint("通透")[1];

    NavView(Context c, final Go go) {
        super(c);
        setWillNotDraw(false);
        setPadding(Look.px(c, 6), Look.px(c, 6), Look.px(c, 6), Look.px(c, 6));
        for (int i = 0; i < 3; i++) {
            final int page = i;
            TextView t = new TextView(c) {
                @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(info);
                    info.setClassName("android.widget.TabWidget");
                    info.setSelected(isSelected());
                }
            };
            t.setText(NAME[i]);
            t.setTextSize(11);
            t.setIncludeFontPadding(false);
            t.setTypeface(Look.font(500));
            t.setGravity(Gravity.CENTER_HORIZONTAL);
            t.setSingleLine();
            t.setCompoundDrawablePadding(Look.px(c, 4));
            t.setPadding(0, Look.px(c, 5), 0, 0);
            t.setClickable(true);
            t.setFocusable(true);
            t.setOnClickListener(new OnClickListener() {
                @Override public void onClick(View v) { go.go(page); }
            });
            Look.press(t, .92f);
            addView(t, new LayoutParams(0, -1, 1));
        }
        show(0, a, b);
    }

    void show(int page, int a, int b) {
        this.a = a;
        this.b = b;
        at.to(page, !isLaidOut() || Look.calm(getContext()));
        for (int i = 0; i < 3; i++) {
            TextView t = (TextView) getChildAt(i);
            boolean me = i == page;
            t.setSelected(me);
            t.setTextColor(me ? Look.TEXT : Look.FAINT);
            t.setCompoundDrawables(null, Look.icon(getContext(), ICON[i], me ? Look.TEXT : Look.FAINT, 21), null, null);
        }
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float d = Look.dp(this, 1), w = getWidth(), h = getHeight();
        r.set(d / 2, d / 2, w - d / 2, h - d / 2);
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(0xd90c121d);
        c.drawRoundRect(r, h / 2, h / 2, p);
        p.setColor(0xffffffff);
        p.setShader(new LinearGradient(0, 0, 0, h, Look.alpha(0xffffffff, .09f), Look.alpha(0xffffffff, .02f), Shader.TileMode.CLAMP));
        c.drawRoundRect(r, h / 2, h / 2, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(d);
        p.setShader(new LinearGradient(0, 0, 0, h, Look.alpha(0xffffffff, .26f), Look.alpha(0xffffffff, .06f), Shader.TileMode.CLAMP));
        c.drawRoundRect(r, h / 2, h / 2, p);
        float pad = getPaddingLeft(), cell = (w - 2 * pad) / 3, x = pad + cell * at.x;
        r.set(x, pad, x + cell, h - pad);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(x, 0, x + cell, h, Look.alpha(a, .34f), Look.alpha(b, .16f), Shader.TileMode.CLAMP));
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, p);
        p.setStyle(Paint.Style.STROKE);
        p.setShader(new LinearGradient(x, 0, x + cell, h, Look.alpha(a, .65f), Look.alpha(b, .15f), Shader.TileMode.CLAMP));
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, p);
        p.setShader(null);
    }
}
