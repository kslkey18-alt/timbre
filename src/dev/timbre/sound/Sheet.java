package dev.timbre.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** A pane that slides up over the page and can be pulled away again. */
final class Sheet extends FrameLayout {
    private final LinearLayout pane;
    private final ScrollView scroll;
    private final TextView title;
    private final View[] behind;
    private final Spring up;
    private float downY, start;
    private boolean pulling, open;
    private Runnable closed;

    Sheet(Context c, View... behind) {
        super(c);
        this.behind = behind;
        setVisibility(GONE);
        setBackgroundColor(0x00000000);
        setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { close(); }
        });
        setSoundEffectsEnabled(false);
        setContentDescription("关闭");
        final int side = Look.px(c, 20);
        pane = new LinearLayout(c) {
            private final Paint grip = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void dispatchDraw(Canvas canvas) {
                float d = Look.dp(this, 1), x = getWidth() / 2f;
                grip.setColor(Look.alpha(0xffffffff, .26f));
                canvas.drawRoundRect(x - 18 * d, 10 * d, x + 18 * d, 14 * d, 2 * d, 2 * d, grip);
                super.dispatchDraw(canvas);
            }
            @Override public boolean onInterceptTouchEvent(MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    downY = e.getRawY();
                    start = pane.getTranslationY();
                    pulling = false;
                } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    float dy = e.getRawY() - downY;
                    if (dy > ViewConfiguration.get(getContext()).getScaledTouchSlop() && scroll.getScrollY() == 0) pulling = true;
                }
                return pulling;
            }
            @Override public boolean onTouchEvent(MotionEvent e) {
                float dy = e.getRawY() - downY;
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    downY = e.getRawY();
                    start = pane.getTranslationY();
                } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    place(Math.max(0, start + dy) / Math.max(1, getHeight()));
                } else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    up.snap(1 - Math.max(0, start + dy) / Math.max(1, getHeight()));
                    if (dy > getHeight() * .22f) close();
                    else up.to(1, Look.calm(getContext()));
                    pulling = false;
                }
                return true;
            }
        };
        pane.setOrientation(LinearLayout.VERTICAL);
        pane.setBackground(new Look.Glass(c, 30).solid());
        pane.setPadding(side, Look.px(c, 30), side, 0);
        pane.setClipToOutline(true);
        title = Look.text(c, "", 21, 600, Look.TEXT);
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        pane.addView(title);
        scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, Look.px(c, 14), 0, Look.px(c, 24));
        pane.addView(scroll, new LinearLayout.LayoutParams(-1, -2, 1));
        addView(pane, new LayoutParams(-1, -2, Gravity.BOTTOM));
        up = new Spring(0, .42f, .86f, new Spring.Moved() {
            @Override public void at(float x) {
                place(1 - x);
                if (!open && x <= .01f) finish();
            }
        });
    }

    /** @param down 0 in place, 1 out of sight */
    private void place(float down) {
        pane.setTranslationY(down * Math.max(1, pane.getHeight()));
        setBackgroundColor(Look.alpha(0xff02040a, .62f * Math.max(0, Math.min(1, 1 - down))));
    }
    private void finish() {
        if (getVisibility() == GONE) return;
        setVisibility(GONE);
        scroll.removeAllViews();
        for (View v : behind) v.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        if (closed != null) {
            Runnable r = closed;
            closed = null;
            r.run();
        }
    }

    boolean isOpen() { return open; }

    void open(String name, View content, Runnable whenClosed) {
        boolean fresh = !open;
        open = true;
        closed = whenClosed;
        title.setText(name);
        scroll.removeAllViews();
        scroll.addView(content);
        scroll.scrollTo(0, 0);
        setVisibility(VISIBLE);
        for (View v : behind) v.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        if (fresh) {
            up.snap(0);
            pane.setTranslationY(getResources().getDisplayMetrics().heightPixels);
            pane.post(new Runnable() {
                @Override public void run() {
                    if (!open) return;
                    place(1);
                    up.to(1, Look.calm(getContext()));
                    title.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED);
                }
            });
        }
    }
    void close() {
        if (!open) return;
        open = false;
        up.to(0, Look.calm(getContext()));
    }

    void insets(int top, int bottom) {
        setPadding(0, top + Look.px(getContext(), 28), 0, 0);
        scroll.setPadding(0, Look.px(getContext(), 14), 0, bottom + Look.px(getContext(), 20));
    }
}
