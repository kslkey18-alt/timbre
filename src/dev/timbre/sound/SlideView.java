package dev.timbre.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;

/** A glass tube that fills with colour. */
final class SlideView extends View {
    interface Slid { void slid(int value, boolean done); }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Spring fill, held;
    private final String title;
    private final int max, mark;
    private final Slid slid;
    private int value, a, b;
    private float downX, downY;
    private boolean dragging;

    /** @param mark a value worth stopping at, or 0 */
    SlideView(Context c, String title, int max, int mark, Slid slid) {
        super(c);
        this.title = title;
        this.max = max;
        this.mark = mark;
        this.slid = slid;
        Spring.Moved redraw = new Spring.Moved() {
            @Override public void at(float x) { invalidate(); }
        };
        fill = new Spring(0, .38f, .78f, redraw);
        held = new Spring(0, .28f, .7f, redraw);
        int[] t = Look.tint("通透");
        a = t[0];
        b = t[1];
        setFocusable(true);
        setContentDescription(title);
    }

    boolean busy() { return dragging; }
    private boolean still() { return !isLaidOut() || Look.calm(getContext()); }

    void show(int v, int a, int b) {
        if (this.a != a || this.b != b) {
            this.a = a;
            this.b = b;
            invalidate();
        }
        if (dragging || (v == value && fill.goal == v / (float) max)) return;
        value = v;
        fill.to(v / (float) max, still());
        invalidate();
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Math.round(Look.dp(this, 48)));
    }

    private void set(float x, boolean done) {
        float pad = Look.dp(this, 12), t = (x - pad) / (getWidth() - 2 * pad);
        int v = Math.max(0, Math.min(max, Math.round(t * max / 5) * 5));
        if (mark > 0 && Math.abs(t * max - mark) < max * .028f) v = mark;
        if (v != value) {
            if (v == mark && mark > 0 || v == 0 || v == max) Look.bump(this, true);
            else Look.tick(this);
            value = v;
            slid.slid(v, false);
        }
        fill.to(v / (float) max, still());
        if (done) slid.slid(value, true);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                held.to(1, still());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && Math.abs(e.getX() - downX) > ViewConfiguration.get(getContext()).getScaledTouchSlop()
                        && Math.abs(e.getX() - downX) > Math.abs(e.getY() - downY)) {
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (dragging) set(e.getX(), false);
                return true;
            case MotionEvent.ACTION_UP:
                dragging = false;
                set(e.getX(), true);
                held.to(0, still());
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (dragging) slid.slid(value, true);
                dragging = false;
                held.to(0, still());
                return true;
            default: return false;
        }
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo i) {
        super.onInitializeAccessibilityNodeInfo(i);
        i.setClassName("android.widget.SeekBar");
        i.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0, max, value));
        i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }
    @Override public boolean performAccessibilityAction(int action, Bundle args) {
        int step = action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 5 : action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD ? -5 : 0;
        if (step == 0) return super.performAccessibilityAction(action, args);
        value = Math.max(0, Math.min(max, value + step));
        fill.to(value / (float) max, still());
        slid.slid(value, true);
        return true;
    }

    @Override protected void onDraw(Canvas c) {
        float d = Look.dp(this, 1), w = getWidth(), y = getHeight() / 2f, tube = (7 + 5 * held.x) * d, pad = 12 * d;
        float x = pad + (w - 2 * pad) * Math.max(0, Math.min(1, fill.x));
        p.setShader(null);
        r.set(pad - tube / 2, y - tube / 2, w - pad + tube / 2, y + tube / 2);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Look.alpha(0xffcfe0f5, .12f));
        c.drawRoundRect(r, tube / 2, tube / 2, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(d);
        p.setColor(Look.alpha(0xffffffff, .08f));
        c.drawRoundRect(r, tube / 2, tube / 2, p);
        p.setStyle(Paint.Style.FILL);
        if (mark > 0) {
            float mx = pad + (w - 2 * pad) * mark / max;
            p.setColor(Look.alpha(0xffffffff, .35f));
            c.drawCircle(mx, y - tube / 2 - 6 * d, 1.6f * d, p);
        }
        Shader glow = new LinearGradient(pad, 0, w - pad, 0, a, b, Shader.TileMode.CLAMP);
        if (fill.x > .004f) {
            p.setColor(0xffffffff);
            p.setShader(glow);
            p.setAlpha(50);
            r.set(pad - tube, y - tube, x + tube, y + tube);
            c.drawRoundRect(r, tube, tube, p);
            p.setAlpha(255);
            r.set(pad - tube / 2, y - tube / 2, x, y + tube / 2);
            c.drawRoundRect(r, tube / 2, tube / 2, p);
            p.setShader(new LinearGradient(0, y - tube / 2, 0, y, 0x66ffffff, 0x00ffffff, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, tube / 2, tube / 2, p);
        }
        float k = (9.5f + 2.5f * held.x) * d;
        int here = Look.mix(a, b, fill.x);
        p.setShader(null);
        p.setColor(Look.alpha(here, .20f + .15f * held.x));
        c.drawCircle(x, y, k + 6 * d, p);
        p.setColor(0xffffffff);
        p.setShader(new LinearGradient(0, y - k, 0, y + k, 0xffffffff, Look.mix(0xffffffff, here, .30f), Shader.TileMode.CLAMP));
        c.drawCircle(x, y, k, p);
        p.setShader(null);
        p.setColor(here);
        c.drawCircle(x, y, 2.6f * d, p);
    }
}
