package dev.timbre.sound;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Everything on screen. It knows State and Host, and nothing about Android's audio. */
final class Deck extends FrameLayout {
    interface Host {
        void send(String action, Object value);
        void sound(String name, float[] gains, int stage, int detail);
        /** A page of the system's own settings, or the quick panel. */
        void system(String what);
        String version();
    }

    private static final String[] HZ = {"31 Hz", "62 Hz", "125 Hz", "250 Hz", "500 Hz", "1 kHz", "2 kHz", "4 kHz", "8 kHz", "16 kHz"};
    private static final String[] RANGE = {"超低频", "鼓的重量", "贝斯", "温暖，多了发浑", "人声的厚度", "人声的中心", "咬字", "清晰和临场", "亮度和齿音", "空气"};
    private static final long FLUSH = 45;

    private final Host host;
    private final Shelf shelf;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Sea sea;
    private final FrameLayout body;
    private final View above, below;
    private final ScrollView[] pages = new ScrollView[3];
    private final NavView nav;
    private final Sheet sheet;
    private final TextView toast;

    // Main page
    private final Orb orb;
    private final TextView device, name, hint, tailored, compare, all;
    private final HorizontalScrollView strip;
    private final LinearLayout cards;
    // Tuning page
    private final CurveView curve;
    private final TextView tuneName, legend, freq, range, value, stageNote;
    private final TextView[] amount = new TextView[3];
    private final SlideView[] slide = new SlideView[3];
    // Connection page
    private final FlowView flow;
    private final TextView mode, info, probe;
    private final Kit.Fill probeFill;
    private final LinearLayout facts;
    private final Kit.Row fitRow, contourRow, compatRow, headroomRow, profilesRow, bellRow;
    private final ImageView undo;

    private State s = new State();
    private float[] gains = Presets.ALL[0].gains(true).clone();
    private String preset = Presets.ALL[0].name, shownFacts = "", shownCards = "", sheetName = "";
    private int stage, detail, strength = 100, selected = 6, page;
    private boolean pending, received, comparing, alive;

    private final Runnable flush = new Runnable() {
        @Override public void run() { flush(); }
    };
    private final Runnable hideToast = new Runnable() {
        @Override public void run() { toast.animate().alpha(0).translationY(Look.dp(toast, 14)).setDuration(still() ? 0 : 180); }
    };

    Deck(final Context c, Shelf shelf, Host host) {
        super(c);
        this.host = host;
        this.shelf = shelf;
        setBackgroundColor(Look.NIGHT);
        setClipChildren(false);
        sea = new Sea(c);
        addView(sea, new LayoutParams(-1, -1));
        body = new FrameLayout(c);
        body.setClipChildren(false);
        addView(body, new LayoutParams(-1, -1));

        // ---- Main page ----
        LinearLayout home = page(c, 0);
        LinearLayout head = Kit.line(c);
        head.setMinimumHeight(Look.px(c, 56));
        TextView mark = Look.text(c, "声澜", 21, 700, Look.TEXT);
        mark.setCompoundDrawables(Look.icon(c, R.drawable.wave, Look.TEXT, 21), null, null, null);
        mark.setCompoundDrawablePadding(Look.px(c, 9));
        head.addView(mark);
        head.addView(new Space(c), Kit.rest());
        device = Look.text(c, "手机扬声器", 13, 500, Look.TEXT);
        device.setGravity(Gravity.CENTER_VERTICAL);
        device.setSingleLine();
        device.setEllipsize(TextUtils.TruncateAt.END);
        device.setMaxWidth(Look.px(c, 214));
        device.setMinHeight(Look.px(c, 40));
        device.setPadding(Look.px(c, 14), 0, Look.px(c, 14), 0);
        device.setCompoundDrawablePadding(Look.px(c, 8));
        device.setBackground(new Look.Glass(c, 20));
        device.setFocusable(true);
        device.setOnClickListener(click("devices"));
        Look.press(device, .95f);
        head.addView(device);
        home.addView(head, new LinearLayout.LayoutParams(-1, -2));
        home.addView(new Space(c), new LinearLayout.LayoutParams(1, 0, 3));
        orb = new Orb(c);
        orb.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { power(); }
        });
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(Look.px(c, 262), Look.px(c, 262));
        op.gravity = Gravity.CENTER_HORIZONTAL;
        home.addView(orb, op);
        name = Look.text(c, preset, 34, 700, Look.TEXT);
        name.setGravity(Gravity.CENTER);
        name.setAccessibilityHeading(true);
        home.addView(name, Kit.wide(c, 2));
        hint = Look.text(c, "", 14, 400, Look.SOFT);
        hint.setGravity(Gravity.CENTER);
        hint.setLineSpacing(Look.px(c, 4), 1);
        hint.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_BALANCED);
        hint.setPadding(Look.px(c, 18), 0, Look.px(c, 18), 0);
        home.addView(hint, Kit.wide(c, 11));
        tailored = Look.text(c, "", 12.5f, 500, Look.TEXT);
        tailored.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
        tp.gravity = Gravity.CENTER_HORIZONTAL;
        tp.topMargin = Look.px(c, 12);
        tailored.setCompoundDrawablePadding(Look.px(c, 6));
        tailored.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { go(2); }
        });
        tailored.setClickable(false);
        home.addView(tailored, tp);
        compare = Look.text(c, "按住听原声", 14.5f, 600, Look.TEXT);
        compare.setGravity(Gravity.CENTER);
        compare.setMinHeight(Look.px(c, 46));
        compare.setMinWidth(Look.px(c, 168));
        compare.setPadding(Look.px(c, 22), 0, Look.px(c, 22), 0);
        compare.setBackground(new Look.Glass(c, 23));
        compare.setFocusable(true);
        compare.setClickable(true);
        holdToCompare();
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
        cp.gravity = Gravity.CENTER_HORIZONTAL;
        cp.topMargin = Look.px(c, 18);
        home.addView(compare, cp);
        home.addView(new Space(c), new LinearLayout.LayoutParams(1, 0, 4));
        LinearLayout over = Kit.line(c);
        over.addView(Look.text(c, "预设", 15, 600, Look.TEXT));
        over.addView(new Space(c), Kit.rest());
        all = Look.text(c, "全部", 13, 500, Look.SOFT);
        all.setCompoundDrawables(null, null, Look.icon(c, R.drawable.i_right, Look.SOFT, 13), null);
        all.setCompoundDrawablePadding(Look.px(c, 3));
        all.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        all.setMinHeight(Look.px(c, 44));
        all.setMinWidth(Look.px(c, 64));
        all.setContentDescription("全部预设");
        all.setFocusable(true);
        all.setOnClickListener(click("presets"));
        over.addView(all);
        home.addView(over, Kit.wide(c, 6));
        strip = new HorizontalScrollView(c);
        strip.setHorizontalScrollBarEnabled(false);
        strip.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        strip.setClipToPadding(false);
        strip.setClipChildren(false);
        int side = Look.px(c, 20);
        strip.setPadding(side, Look.px(c, 8), side, Look.px(c, 4));
        cards = Kit.line(c);
        cards.setClipChildren(false);
        cards.setClipToPadding(false);
        strip.addView(cards);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.leftMargin = sp.rightMargin = -side;
        home.addView(strip, sp);

        // ---- Tuning page ----
        LinearLayout tune = page(c, 1);
        LinearLayout top = Kit.line(c);
        LinearLayout names = Kit.column(c);
        names.addView(Kit.title(c, "调音"));
        tuneName = Look.text(c, preset, 14, 500, Look.SOFT);
        tuneName.setPadding(0, Look.px(c, 7), 0, 0);
        names.addView(tuneName);
        top.addView(names, Kit.rest());
        undo = Kit.round(c, R.drawable.i_undo, "回到这个预设原来的样子", new OnClickListener() {
            @Override public void onClick(View v) { restore(); }
        });
        top.addView(undo);
        ImageView keep = Kit.round(c, R.drawable.i_bookmark, "保存成我的预设", click("save"));
        ((LinearLayout.LayoutParams) keep.getLayoutParams()).leftMargin = Look.px(c, 10);
        top.addView(keep);
        tune.addView(top, Kit.wide(c, 14));

        LinearLayout board = Kit.pane(c, 28, 14);
        curve = new CurveView(c, new CurveView.Pull() {
            @Override public void selected(int band) { select(band); }
            @Override public void pulled(int band, float db, boolean done) { pull(band, db, done); }
        });
        board.addView(curve, new LinearLayout.LayoutParams(-1, Look.px(c, 262)));
        legend = Look.text(c, "", 12, 400, Look.FAINT);
        legend.setLineSpacing(Look.px(c, 3), 1);
        legend.setPadding(Look.px(c, 4), Look.px(c, 8), Look.px(c, 4), 0);
        board.addView(legend);
        LinearLayout fine = Kit.line(c);
        fine.addView(Kit.round(c, R.drawable.i_left, "上一个频段", band(-1)));
        LinearLayout where = Kit.column(c);
        freq = Look.text(c, "", 16, 600, Look.TEXT);
        range = Look.text(c, "", 12, 400, Look.FAINT);
        freq.setGravity(Gravity.CENTER);
        range.setGravity(Gravity.CENTER);
        range.setPadding(0, Look.px(c, 4), 0, 0);
        where.addView(freq);
        where.addView(range);
        where.setGravity(Gravity.CENTER);
        fine.addView(where, Kit.rest());
        fine.addView(Kit.round(c, R.drawable.i_right, "下一个频段", band(1)));
        Space gap = new Space(c);
        fine.addView(gap, new LinearLayout.LayoutParams(Look.px(c, 12), 1));
        fine.addView(Kit.round(c, R.drawable.i_minus, "降低 0.5 分贝", nudge(-.5f)));
        value = Look.text(c, "0.0", 16, 600, Look.TEXT);
        value.setGravity(Gravity.CENTER);
        value.setMinWidth(Look.px(c, 54));
        fine.addView(value);
        fine.addView(Kit.round(c, R.drawable.i_plus, "增加 0.5 分贝", nudge(.5f)));
        board.addView(fine, Kit.wide(c, 14));
        tune.addView(board, Kit.wide(c, 18));

        LinearLayout tubes = Kit.pane(c, 28, 16);
        tubes.setClipChildren(false);
        tubes.setClipToPadding(false);
        String[] title = {"强度", "声场", "细节"}, does = {"100% 是调好的量，再往上更明显", "让高频向两侧散开，人声不动", "抬起小声的部分，看剧听播客更清楚"};
        TextView remember = null;
        for (int i = 0; i < 3; i++) {
            final int which = i;
            LinearLayout l = Kit.line(c);
            l.addView(Look.text(c, title[i], 15.5f, 600, Look.TEXT), Kit.rest());
            amount[i] = Look.text(c, "", 15, 600, Look.TEXT);
            l.addView(amount[i]);
            tubes.addView(l, Kit.wide(c, i == 0 ? 0 : 14));
            slide[i] = new SlideView(c, title[i], i == 0 ? SoundService.MAX_STRENGTH : 100, i == 0 ? 100 : 0, new SlideView.Slid() {
                @Override public void slid(int v, boolean done) { Deck.this.slid(which, v, done); }
            });
            LinearLayout.LayoutParams lp = Kit.wide(c, 0);
            lp.leftMargin = lp.rightMargin = -Look.px(c, 4);
            tubes.addView(slide[i], lp);
            TextView n = Look.text(c, does[i], 12.5f, 400, Look.FAINT);
            n.setLineSpacing(Look.px(c, 3), 1);
            tubes.addView(n);
            if (i == 1) remember = n;
        }
        stageNote = remember;
        tune.addView(tubes, Kit.wide(c, 14));

        // ---- Connection page ----
        LinearLayout link = page(c, 2);
        LinearLayout first = Kit.line(c);
        first.addView(Kit.title(c, "连接"), Kit.rest());
        first.addView(Kit.round(c, R.drawable.i_sync, "重新连接", new OnClickListener() {
            @Override public void onClick(View v) {
                if (!Deck.this.s.global) {
                    say("先开启全局音效");
                    return;
                }
                if (!still()) v.animate().rotationBy(360).setDuration(700).setInterpolator(Look.EASE);
                Deck.this.host.send("retry", true);
                say("正在重新连接");
            }
        }));
        link.addView(first, Kit.wide(c, 14));
        LinearLayout way = Kit.pane(c, 28, 18);
        flow = new FlowView(c);
        way.addView(flow);
        mode = Look.text(c, "", 19, 600, Look.TEXT);
        way.addView(mode, Kit.wide(c, 14));
        info = Kit.note(c, "");
        way.addView(info, Kit.wide(c, 7));
        probeFill = new Kit.Fill(c, 25);
        probe = Kit.button(c, "自检：让音乐变成电话音", true, new OnClickListener() {
            @Override public void onClick(View v) { probe(); }
        });
        probe.setBackground(probeFill);
        way.addView(probe, Kit.wide(c, 16));
        TextView how = Look.text(c, "先放一首歌再点。约 3 秒内声音变得又窄又尖，就说明这个应用经过声澜。", 12.5f, 400, Look.FAINT);
        how.setLineSpacing(Look.px(c, 3), 1);
        way.addView(how, Kit.wide(c, 10));
        facts = Kit.column(c);
        way.addView(facts, Kit.wide(c, 12));
        link.addView(way, Kit.wide(c, 18));

        link.addView(Kit.heading(c, "按设备调音"));
        LinearLayout fits = Kit.pane(c, 24, 2);
        fitRow = new Kit.Row(c, R.drawable.i_ear, "专属校准", "", false, click("devices"));
        fits.addView(fitRow);
        Kit.rule(fits);
        contourRow = toggle(R.drawable.i_moon, "小音量补偿", "音量调低时补一点低音和高音", "contour");
        fits.addView(contourRow);
        Kit.rule(fits);
        profilesRow = toggle(R.drawable.i_devices, "按设备记住音效", "外放、蓝牙、有线和 USB 各记一套", "profiles");
        fits.addView(profilesRow);
        link.addView(fits);

        link.addView(Kit.heading(c, "接不上或破音时"));
        LinearLayout odd = Kit.pane(c, 24, 2);
        compatRow = toggle(R.drawable.i_link, "播放器兼容模式", "自检没变化时再试，部分蓝牙耳机可能有杂音", "compat");
        odd.addView(compatRow);
        Kit.rule(odd);
        headroomRow = toggle(R.drawable.i_shield, "防破音余量", "整体降低 3 dB，大音量破音时再开", "headroom");
        odd.addView(headroomRow);
        Kit.rule(odd);
        odd.addView(new Kit.Row(c, R.drawable.i_help, "听不出变化？", "几步找到原因", false, click("guide")));
        link.addView(odd);

        link.addView(Kit.heading(c, "手机"));
        LinearLayout phone = Kit.pane(c, 24, 2);
        phone.addView(new Kit.Row(c, R.drawable.i_space, "杜比全景声", "三星自带的空间音效，想要更大的声场可以试", false, click("atmos")));
        Kit.rule(phone);
        phone.addView(new Kit.Row(c, R.drawable.i_grid, "添加到快捷面板", "下拉就能开关", false, system("tile")));
        Kit.rule(phone);
        bellRow = new Kit.Row(c, R.drawable.i_bell, "后台通知", "", false, system("notify"));
        phone.addView(bellRow);
        Kit.rule(phone);
        phone.addView(new Kit.Row(c, R.drawable.i_waves, "关于声澜", "", false, click("about")));
        link.addView(phone);

        // Pages dissolve under the clock and under the navigation.
        above = new View(c);
        above.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xf0070a12, 0xc0070a12, 0x00070a12}));
        above.setAlpha(0);
        addView(above, new LayoutParams(-1, 0, Gravity.TOP));
        below = new View(c);
        below.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xff070a12, 0xd0070a12, 0x00070a12}));
        below.setAlpha(0);
        addView(below, new LayoutParams(-1, 0, Gravity.BOTTOM));
        for (final ScrollView p : pages) p.setOnScrollChangeListener(new OnScrollChangeListener() {
            @Override public void onScrollChange(View v, int x, int y, int ox, int oy) { edges(); }
        });
        nav = new NavView(c, new NavView.Go() {
            @Override public void go(int p) { Deck.this.go(p); }
        });
        LayoutParams np = new LayoutParams(Look.px(c, 292), -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        addView(nav, np);
        toast = Look.text(c, "", 14, 500, Look.TEXT);
        toast.setBackground(new Look.Glass(c, 22).solid());
        toast.setPadding(Look.px(c, 18), Look.px(c, 12), Look.px(c, 18), Look.px(c, 12));
        toast.setGravity(Gravity.CENTER);
        toast.setMaxWidth(Look.px(c, 320));
        toast.setAlpha(0);
        toast.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        sheet = new Sheet(c, body, nav);
        addView(sheet, new LayoutParams(-1, -1));
        addView(toast, new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        insets(0, 0, 0, 0, 0);

        select(6);
        fillCards();
        render(false);
        for (int i = 1; i < 3; i++) pages[i].setVisibility(INVISIBLE);
        orb.getViewTreeObserver().addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
            private final Rect r = new Rect();
            @Override public void onGlobalLayout() {
                if (orb.getWidth() == 0) return;
                r.set(0, 0, orb.getWidth(), orb.getHeight());
                offsetDescendantRectToMyCoords(orb, r);
                sea.heart(r.exactCenterX(), r.exactCenterY());
            }
        });
    }

    private LinearLayout page(Context c, int i) {
        ScrollView v = new ScrollView(c);
        v.setFillViewport(true);
        v.setVerticalScrollBarEnabled(false);
        v.setClipToPadding(false);
        v.setClipChildren(false);
        v.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        LinearLayout l = Kit.column(c);
        l.setClipChildren(false);
        l.setClipToPadding(false);
        l.setPadding(Look.px(c, 20), 0, Look.px(c, 20), 0);
        v.addView(l, new ScrollView.LayoutParams(-1, -2));
        body.addView(v, new LayoutParams(-1, -1));
        pages[i] = v;
        return l;
    }

    void insets(int left, int top, int right, int bottom, int keyboard) {
        int air = Look.px(getContext(), 12), bar = Look.px(getContext(), 60);
        body.setPadding(left, 0, right, 0);
        for (ScrollView p : pages) p.setPadding(0, top, 0, bottom + air * 2 + bar);
        LayoutParams n = (LayoutParams) nav.getLayoutParams();
        n.height = bar;
        n.bottomMargin = bottom + air;
        nav.setLayoutParams(n);
        above.getLayoutParams().height = top + air * 2;
        above.requestLayout();
        below.getLayoutParams().height = bottom + air * 4 + bar;
        below.requestLayout();
        LayoutParams t = (LayoutParams) toast.getLayoutParams();
        t.topMargin = top + air;
        t.bottomMargin = Math.max(keyboard, bottom + air * 2 + bar) + air;
        toast.setLayoutParams(t);
        sheet.insets(top, Math.max(bottom, keyboard));
    }

    /** The drop gives way where the screen is short or the text large. */
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        float d = Look.dp(this, 1), big = Math.max(0, getResources().getConfiguration().fontScale - 1);
        int n = Math.round(Math.max(196, Math.min(262, 262 - .6f * Math.max(0, 780 - h / d) - 110 * big)) * d);
        if (orb.getLayoutParams().width == n) return;
        orb.getLayoutParams().width = orb.getLayoutParams().height = n;
        post(new Runnable() {
            @Override public void run() { orb.requestLayout(); }
        });
    }

    private void edges() {
        ScrollView p = pages[page];
        above.setAlpha(Math.min(1, p.getScrollY() / Look.dp(this, 24)));
        View all = p.getChildAt(0);
        int left = all.getHeight() + p.getPaddingTop() + p.getPaddingBottom() - p.getHeight() - p.getScrollY();
        below.setAlpha(page == 0 ? 0 : Math.max(0, Math.min(1, left / Look.dp(this, 24))));
    }

    private boolean still() { return !isLaidOut() || Look.calm(getContext()); }

    /** The screen is in front. Nothing moves while it is not. */
    void live(boolean yes) {
        alive = yes;
        sea.live(yes);
        orb.live(yes && page == 0);
        flow.live(yes && page == 2);
        if (!yes) hold(false);
    }

    /** The page comes up piece by piece, once. */
    void enter() {
        if (Look.calm(getContext())) return;
        View[] v = {orb, name, hint, tailored, compare, strip};
        for (int i = 0; i < v.length; i++) {
            v[i].setAlpha(0);
            v[i].setTranslationY(Look.dp(this, 22));
            v[i].animate().alpha(1).translationY(0).setStartDelay(60 + 55 * i).setDuration(520).setInterpolator(Look.EASE);
        }
    }

    // ---- State ----

    void receive(State now) {
        boolean was = s.global, first = !received;
        String before = preset;
        received = true;
        s = now;
        if (!pending && !dragging()) {
            gains = now.gains.clone();
            preset = now.preset;
            stage = now.stage;
            detail = now.detail;
            strength = now.strength;
        }
        fillCards();
        render(false);
        if (first || !before.equals(preset)) center(!first);
        if (!now.notice.isEmpty()) say(now.notice);
        else if (!first && !was && now.global && now.waiting()) say("请重新打开播放器，或看看连接页");
    }

    private boolean dragging() { return slide[0].busy() || slide[1].busy() || slide[2].busy(); }

    private static float[] shape(String name, boolean speaker, Shelf shelf) {
        Presets.Sound p = Presets.find(name);
        if (p != null) return p.gains(speaker);
        Shelf.Item i = shelf.find(name);
        return i == null ? null : i.gains;
    }

    private String hint(String name) {
        Presets.Sound p = Presets.find(name);
        if (p != null) return p.hint;
        return shelf.find(name) != null ? "你保存的声音" : "你自己调的声音，可以在调音页保存";
    }

    /** @param hand the change comes from a finger on the curve, so follow at once */
    private void render(boolean hand) {
        int[] t = Look.tint(preset);
        int a = t[0], b = t[1];
        Fit fit = Fit.byId(s.fit);
        boolean effective = s.global && !Presets.FLAT.equals(preset) && strength > 0;
        sea.sound(preset, gains, hand);
        sea.power(s.global && !comparing && !s.waiting(), false);
        orb.set(s.global && !comparing, s.waiting(), comparing ? "原声" : s.word(), preset);
        String heard = s.device();
        if (!TextUtils.equals(device.getText(), heard) || device.getCompoundDrawables()[0] == null) {
            device.setText(heard);
            device.setCompoundDrawables(Look.icon(getContext(), s.icon(), Look.TEXT, 17), null, null, null);
            device.setContentDescription("输出到" + heard);
        }
        if (!TextUtils.equals(name.getText(), preset)) swap(name, preset);
        String says = hint(preset);
        if (!TextUtils.equals(hint.getText(), says)) swap(hint, says);
        boolean stuck = s.waiting(), made = fit != Fit.NONE && fit != Fit.PHONE && !Presets.FLAT.equals(preset);
        tailored.setVisibility(made || stuck ? VISIBLE : INVISIBLE);
        tailored.setClickable(stuck);
        if (stuck) {
            tailored.setText("还没接上，重新打开播放器再放一首");
            tailored.setTextColor(Look.AMBER);
            tailored.setCompoundDrawables(null, null, Look.icon(getContext(), R.drawable.i_right, Look.AMBER, 13), null);
        } else if (made) {
            tailored.setText("已按 " + spaced(fit.name) + "单独校准");
            tailored.setTextColor(Look.mix(a, 0xffffffff, .35f));
            tailored.setCompoundDrawables(Look.icon(getContext(), R.drawable.i_tick, Look.mix(a, 0xffffffff, .35f), 14), null, null, null);
        }
        compare.setAlpha(effective ? 1 : .45f);
        for (int i = 0; i < cards.getChildCount(); i++) {
            PresetCard card = (PresetCard) cards.getChildAt(i);
            card.show(card.name.equals(preset) ? gains : shape(card.name, s.speaker(), shelf), card.name.equals(preset));
        }
        nav.show(page, a, b);

        tuneName.setText(preset + "  ·  " + heard);
        curve.show(preset, gains, fit, strength / 100f);
        boolean based = fit != Fit.NONE;
        legend.setVisibility(based ? VISIBLE : GONE);
        if (based) legend.setText("虚线是" + (fit == Fit.PHONE ? "手机扬声器" : " " + spaced(fit.name)) + "的校准，已经加在声音里");
        fine();
        int[] v = {strength, stage, detail};
        for (int i = 0; i < 3; i++) {
            slide[i].show(v[i], a, b);
            amount[i].setText(i > 0 && v[i] == 0 ? "关闭" : v[i] + "%");
        }
        stageNote.setText(s.speaker() ? "外放时不起作用：两只喇叭离得太近，硬拉开只会伤人声" : "让高频向两侧散开，人声不动");
        Shelf.Item mine = shelf.find(preset);
        undo.setEnabled(true);
        undo.setContentDescription(Presets.CUSTOM.equals(preset) || mine != null ? "归零" : "回到这个预设原来的样子");

        flow.show(s);
        String[] m = words();
        mode.setText(m[0]);
        mode.setTextColor(s.waiting() ? Look.AMBER : Look.TEXT);
        info.setText(m[1]);
        probeFill.tint(a, b);
        probeFill.quiet(!s.global);
        probe.setTextColor(s.global ? 0xff06121a : Look.FAINT);
        probe.setText(s.probing ? "自检中，听听声音有没有变窄" : "自检：让音乐变成电话音");
        facts();
        fitRow.sign(s.speaker() ? R.drawable.i_speaker : R.drawable.i_ear);
        fitRow.sub(fitWords(fit));
        contourRow.sub(s.ownContour ? "Buds4 Pro 自己会随音量调整，这里不再叠加" : "音量调低时补一点低音和高音");
        contourRow.show(s.contour && !s.ownContour, a, b);
        contourRow.setAlpha(s.ownContour ? .55f : 1);
        profilesRow.show(s.profiles, a, b);
        compatRow.show(s.compat, a, b);
        headroomRow.show(s.headroom, a, b);
        bellRow.sub(s.notifications ? "已允许" : "允许后可以在通知栏关闭音效");
    }

    /** Latin letters keep a gap before Chinese ones. */
    private static String spaced(String name) { return name.charAt(name.length() - 1) < 128 ? name + " " : name; }

    private String fitWords(Fit fit) {
        if ("none".equals(s.fitChoice)) return "已关闭，只用预设本身";
        if (fit == Fit.PHONE) return "通用扬声器：按 S26 Ultra 的方向减半";
        if (fit != Fit.NONE) return fit.name + "，按公开实测单独写的";
        return "bluetooth".equals(s.kind) ? "没有认出 Buds4 Pro，改过名字可以手动选" : "这个设备还没有专属校准";
    }

    private String[] words() {
        switch (s.global ? s.mode : "off") {
            case "neutral": return new String[]{"系统原声", "现在是平直，音效引擎已经放开。选一个预设就会接上。"};
            case "mix": return new String[]{"总输出已接通", "安卓已接受音效。个别应用可能绕开，用自检确认。"};
            case "session": return new String[]{s.count + " 个播放器已接入", s.reason.isEmpty() ? "其他应用不受影响。" : s.reason};
            case "basic": return new String[]{"只有基础均衡", s.reason};
            case "waiting": return new String[]{"等待播放器", s.reason.isEmpty() ? "请重新打开播放器并开始播放。" : s.reason};
            case "unavailable": return new String[]{"暂时没接上", s.reason.isEmpty() ? "请关掉其他音效应用，再点右上角重新连接。" : s.reason};
            default: return new String[]{"全局音效已关闭", "开启后，手机里大多数应用的声音都会经过声澜。"};
        }
    }

    private void facts() {
        List<String[]> l = new ArrayList<>();
        l.add(new String[]{"当前声音", preset + "  ·  强度 " + strength + "%"});
        if (s.bands > 0) {
            l.add(new String[]{"引擎", (s.engine.isEmpty() ? "未命名" : s.engine) + "  ·  " + s.bands + " 段"});
            l.add(new String[]{"参数回读", s.confirmed ? "一致" : "不一致，效果可能不准"});
        }
        if (!s.packages.isEmpty()) l.add(new String[]{"接入的应用", TextUtils.join("\n", s.packages)});
        StringBuilder key = new StringBuilder();
        for (String[] p : l) key.append(p[0]).append(p[1]).append('|');
        if (shownFacts.equals(key.toString())) return;
        shownFacts = key.toString();
        facts.removeAllViews();
        for (String[] p : l) facts.addView(Kit.pair(getContext(), p[0], p[1]));
    }

    /** Old words leave upwards, new ones follow. */
    private void swap(final TextView v, final String text) {
        if (still() || !alive || page != 0) {
            v.setText(text);
            return;
        }
        v.animate().cancel();
        v.setText(text);
        v.setAlpha(0);
        v.setTranslationY(Look.dp(this, 14));
        v.animate().alpha(1).translationY(0).setStartDelay(0).setDuration(360).setInterpolator(Look.EASE);
    }

    // ---- Presets ----

    private void fillCards() {
        List<String> names = new ArrayList<>();
        for (Shelf.Item i : shelf.items) names.add(i.name);
        for (Presets.Sound p : Presets.ALL) names.add(p.name);
        if (!names.contains(preset)) names.add(0, preset);
        String key = TextUtils.join("|", names);
        if (key.equals(shownCards)) return;
        shownCards = key;
        cards.removeAllViews();
        for (final String n : names) {
            PresetCard card = new PresetCard(getContext(), n);
            card.setOnClickListener(new OnClickListener() {
                @Override public void onClick(View v) { choose(n); }
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.rightMargin = Look.px(getContext(), 10);
            cards.addView(card, p);
        }
        post(new Runnable() {
            @Override public void run() { center(false); }
        });
    }

    private void center(boolean smooth) {
        for (int i = 0; i < cards.getChildCount(); i++) {
            View v = cards.getChildAt(i);
            if (!((PresetCard) v).name.equals(preset)) continue;
            int x = v.getLeft() + strip.getPaddingLeft() - (strip.getWidth() - v.getWidth()) / 2;
            if (smooth && !still()) strip.smoothScrollTo(x, 0);
            else strip.scrollTo(x, 0);
        }
    }

    private void choose(String n) {
        if (Presets.CUSTOM.equals(n) && Presets.find(n) == null) return;
        settle();
        Look.bump(this, true);
        Presets.Sound p = Presets.find(n);
        Shelf.Item i = p == null ? shelf.find(n) : null;
        if (p != null) {
            preset = p.name;
            gains = p.gains(s.speaker()).clone();
            stage = p.stage;
            detail = p.detail;
            render(false);
            host.send("choose", n);
        } else if (i != null) {
            preset = i.name;
            gains = i.gains.clone();
            stage = i.stage;
            detail = i.detail;
            render(false);
            host.sound(preset, gains, stage, detail);
        } else return;
        center(true);
        if (!s.global && !Presets.FLAT.equals(n)) say("已选「" + n + "」，点亮圆球就能听到");
        else if (strength == 0 && !Presets.FLAT.equals(n)) say("强度是 0%，在调音页往右滑");
    }

    /** One step back from hand-made changes. */
    private void restore() {
        settle();
        if (Presets.find(preset) != null) {
            say("现在就是「" + preset + "」原来的样子");
            return;
        }
        choose(Presets.FLAT);
        say("已归零，现在是系统原声");
    }

    // ---- Tuning ----

    private OnClickListener band(final int step) {
        return new OnClickListener() {
            @Override public void onClick(View v) { select(Math.max(0, Math.min(9, selected + step))); }
        };
    }
    private OnClickListener nudge(final float step) {
        return new OnClickListener() {
            @Override public void onClick(View v) {
                float db = Math.max(-12, Math.min(12, Math.round((gains[selected] + step) * 2) / 2f));
                if (db == gains[selected]) return;
                Look.tick(v);
                pull(selected, db, false);
                curve.show(preset, gains, Fit.byId(s.fit), strength / 100f);
            }
        };
    }
    private void select(int band) {
        selected = band;
        curve.select(band);
        fine();
    }
    private void fine() {
        freq.setText(HZ[selected]);
        range.setText(RANGE[selected]);
        value.setText(CurveView.text(gains[selected]));
        value.setContentDescription(HZ[selected] + "，" + CurveView.text(gains[selected]) + " 分贝");
    }
    private void pull(int band, float db, boolean done) {
        gains = gains.clone();
        gains[band] = db;
        own();
        sea.lean(done ? 0 : 1);
        fine();
        sea.sound(preset, gains, true);
        later(done);
        if (!done) main.postDelayed(new Runnable() {
            @Override public void run() { sea.lean(0); }
        }, 900);
    }
    private void own() {
        if (Presets.CUSTOM.equals(preset)) return;
        preset = Presets.CUSTOM;
        fillCards();
        render(true);
    }
    private void slid(int which, int v, boolean done) {
        if (which == 0) {
            strength = v;
        } else {
            boolean same = which == 1 ? stage == v : detail == v;
            if (which == 1) stage = v;
            else detail = v;
            if (!same) own();
        }
        amount[which].setText(which > 0 && v == 0 ? "关闭" : v + "%");
        if (which == 0) {
            host.send("strength", v);
            curve.show(preset, gains, Fit.byId(s.fit), strength / 100f);
        } else later(done);
    }

    /** Bands arrive faster than an engine should be told. */
    private void later(boolean now) {
        if (now) {
            pending = true;
            settle();
        } else if (!pending) {
            pending = true;
            main.postDelayed(flush, FLUSH);
        }
    }
    private void settle() { if (pending) flush(); }
    private void flush() {
        main.removeCallbacks(flush);
        pending = false;
        host.sound(preset, gains, stage, detail);
    }

    // ---- Main page ----

    private void power() {
        settle();
        boolean on = !s.global;
        Look.bump(orb, on);
        if (on) sea.splash();
        host.send("global", on);
    }

    private void holdToCompare() {
        final Spring squeeze = new Spring(1, .28f, .6f, new Spring.Moved() {
            @Override public void at(float x) { compare.setScaleX(x); compare.setScaleY(x); }
        });
        compare.setOnTouchListener(new OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    squeeze.to(.95f, still());
                    hold(true);
                } else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    squeeze.to(1, still());
                    hold(false);
                }
                return true;
            }
        });
        // Without a finger to hold, a click switches it over and back.
        compare.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { hold(!comparing); }
        });
    }
    private void hold(boolean on) {
        if (on == comparing) return;
        if (on && (!s.global || Presets.FLAT.equals(preset))) {
            say(s.global ? "平直就是原声" : "先点亮圆球，再对比");
            return;
        }
        comparing = on;
        Look.bump(compare, on);
        compare.setText(on ? "正在听原声" : "按住听原声");
        host.send("compare", on);
        render(false);
    }

    private void probe() {
        if (!s.global) {
            say("先开启全局音效");
            return;
        }
        if (s.probing) return;
        host.send("probe", true);
        if (still()) return;
        android.animation.ValueAnimator run = android.animation.ValueAnimator.ofFloat(0, 1);
        run.setDuration(3500);
        run.setInterpolator(null);
        run.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(android.animation.ValueAnimator v) { probeFill.level((Float) v.getAnimatedValue()); }
        });
        run.start();
    }

    // ---- Moving about ----

    void go(int next) {
        if (next == page) {
            pages[page].smoothScrollTo(0, 0);
            return;
        }
        settle();
        hold(false);
        Look.tick(nav);
        final View out = pages[page], in = pages[next];
        float way = Look.dp(this, 34) * (next > page ? 1 : -1);
        page = next;
        out.animate().cancel();
        in.animate().cancel();
        in.setVisibility(VISIBLE);
        in.scrollTo(0, 0);
        if (still()) {
            out.setVisibility(INVISIBLE);
            out.setAlpha(1);
            out.setTranslationX(0);
            in.setAlpha(1);
            in.setTranslationX(0);
        } else {
            out.animate().alpha(0).translationX(-way).setStartDelay(0).setDuration(150).setInterpolator(Look.EASE).withEndAction(new Runnable() {
                @Override public void run() { if (pages[page] != out) out.setVisibility(INVISIBLE); }
            });
            in.setAlpha(0);
            in.setTranslationX(way);
            in.animate().alpha(1).translationX(0).setStartDelay(100).setDuration(360).setInterpolator(Look.EASE);
        }
        sea.hush(page == 0 ? 0 : 1);
        post(new Runnable() {
            @Override public void run() { edges(); }
        });
        orb.live(alive && page == 0);
        flow.live(alive && page == 2);
        int[] t = Look.tint(preset);
        nav.show(page, t[0], t[1]);
    }

    /** True when there was something to close or a page to leave. */
    boolean back() {
        if (sheet.isOpen()) {
            sheet.close();
            return true;
        }
        if (page != 0) {
            go(0);
            return true;
        }
        return false;
    }

    void say(String text) {
        toast.setText(text);
        // Over a pane it comes from the top, clear of the pane's buttons and the keyboard.
        LayoutParams at = (LayoutParams) toast.getLayoutParams();
        at.gravity = (sheet.isOpen() ? Gravity.TOP : Gravity.BOTTOM) | Gravity.CENTER_HORIZONTAL;
        toast.setLayoutParams(at);
        main.removeCallbacks(hideToast);
        toast.animate().cancel();
        if (still()) {
            toast.setAlpha(1);
            toast.setTranslationY(0);
        } else {
            toast.setTranslationY(Look.dp(this, 18));
            toast.animate().alpha(1).translationY(0).setDuration(320).setInterpolator(Look.EASE);
        }
        main.postDelayed(hideToast, 2600);
    }

    // ---- Panes ----

    private OnClickListener click(final String what) {
        return new OnClickListener() {
            @Override public void onClick(View v) { open(what); }
        };
    }
    private OnClickListener system(final String what) {
        return new OnClickListener() {
            @Override public void onClick(View v) { host.system(what); }
        };
    }
    private Kit.Row toggle(int icon, String title, String sub, final String key) {
        return new Kit.Row(getContext(), icon, title, sub, true, new OnClickListener() {
            @Override public void onClick(View v) {
                boolean on;
                switch (key) {
                    case "contour":
                        if (s.ownContour) {
                            say("Buds4 Pro 自己会随音量调整");
                            return;
                        }
                        on = s.contour;
                        break;
                    case "profiles": on = s.profiles; break;
                    case "compat": on = s.compat; break;
                    default: on = s.headroom;
                }
                Look.bump(v, !on);
                host.send(key, !on);
            }
        });
    }

    void open(String what) {
        settle();
        final Context c = getContext();
        LinearLayout l = Kit.column(c);
        int tint = Look.tint(preset)[0];
        String title;
        switch (what) {
            case "presets":
                title = "全部预设";
                if (!shelf.items.isEmpty()) {
                    l.addView(Kit.heading(c, "我的预设"));
                    LinearLayout mine = Kit.pane(c, 22, 2);
                    for (final Shelf.Item i : shelf.items) {
                        if (mine.getChildCount() > 0) Kit.rule(mine);
                        LinearLayout line = Kit.line(c);
                        line.addView(pick(i.name, "声场 " + i.stage + "%  ·  细节 " + i.detail + "%", R.drawable.i_bookmark), Kit.rest());
                        ImageView bin = Kit.round(c, R.drawable.i_delete, "删除" + i.name, new OnClickListener() {
                            @Override public void onClick(View v) { askDelete(i); }
                        });
                        bin.setBackground(null);
                        line.addView(bin);
                        mine.addView(line);
                    }
                    l.addView(mine);
                    l.addView(Kit.heading(c, "自带"));
                }
                LinearLayout ours = Kit.pane(c, 22, 2);
                for (Presets.Sound p : Presets.ALL) {
                    if (ours.getChildCount() > 0) Kit.rule(ours);
                    ours.addView(pick(p.name, p.hint, PresetCard.sign(p.name)));
                }
                l.addView(ours);
                break;
            case "save":
                title = "保存预设";
                l.addView(Kit.note(c, "记下现在的曲线、声场和细节，外放和耳机都能选。"));
                final EditText field = new EditText(c);
                field.setHint("给它取个名字");
                field.setHintTextColor(Look.FAINT);
                field.setTextColor(Look.TEXT);
                field.setTextSize(17);
                field.setSingleLine();
                field.setInputType(InputType.TYPE_CLASS_TEXT);
                field.setImeOptions(EditorInfo.IME_ACTION_DONE);
                field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(14)});
                field.setBackground(new Look.Glass(c, 18));
                field.setPadding(Look.px(c, 16), Look.px(c, 15), Look.px(c, 16), Look.px(c, 15));
                field.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                    @Override public boolean onEditorAction(TextView v, int id, KeyEvent e) {
                        if (id != EditorInfo.IME_ACTION_DONE && (e == null || e.getAction() != KeyEvent.ACTION_DOWN)) return false;
                        save(field);
                        return true;
                    }
                });
                l.addView(field, Kit.wide(c, 16));
                TextView ok = Kit.button(c, "保存", true, new OnClickListener() {
                    @Override public void onClick(View v) { save(field); }
                });
                ((Kit.Fill) ok.getBackground()).tint(tint, Look.tint(preset)[1]);
                l.addView(ok, Kit.wide(c, 14));
                main.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (!field.isAttachedToWindow()) return;
                        field.requestFocus();
                        c.getSystemService(InputMethodManager.class).showSoftInput(field, 0);
                    }
                }, 260);
                break;
            case "devices":
                title = "输出设备";
                l.addView(Kit.pair(c, "正在输出到", s.product.isEmpty() ? s.route : s.product));
                l.addView(Kit.pair(c, "手机", android.os.Build.MODEL + "  ·  安卓 " + android.os.Build.VERSION.RELEASE));
                if (s.speaker() || "bluetooth".equals(s.kind)) {
                    l.addView(Kit.heading(c, "专属校准"));
                    LinearLayout fits = Kit.pane(c, 22, 2);
                    Fit known = s.speaker() ? Fit.speaker(android.os.Build.MODEL) : Fit.earphones(s.product);
                    fits.addView(choice("auto", known == Fit.NONE ? "自动识别" : known.name,
                        known == Fit.NONE ? "这副耳机没有专属校准，只用预设" : known == Fit.PHONE ? "通用扬声器校准" : "已自动认出", tint));
                    if (!s.speaker() && known != Fit.BUDS4_PRO) {
                        Kit.rule(fits);
                        fits.addView(choice(Fit.BUDS4_PRO.id, "按 Galaxy Buds4 Pro", "耳机改过名字、认不出来时选这个", tint));
                    }
                    Kit.rule(fits);
                    fits.addView(choice("none", "不用", "只听预设本身", tint));
                    l.addView(fits);
                    TextView why = Look.text(c, s.speaker() ? known == Fit.PHONE
                        ? "这台手机没有单独的校准，按常见手机扬声器补厚一点人声，力度只有一半。接近最大音量时会自动收回来。"
                        : "校准按公开实测写成：这台扬声器 630 Hz 以下偏弱，人声会显薄，所以补厚一点，2 到 5 kHz 稍退。接近最大音量时会自动收回来。"
                        : "校准按公开实测写成：Buds4 Pro 低音比多数人喜欢的多一些，人声中段少一点，所以各拉回来一点。换别的耳机时自动不用。", 12.5f, 400, Look.FAINT);
                    why.setLineSpacing(Look.px(c, 4), 1);
                    why.setPadding(Look.px(c, 6), Look.px(c, 12), Look.px(c, 6), 0);
                    l.addView(why);
                }
                LinearLayout more = Kit.pane(c, 22, 2);
                more.addView(new Kit.Row(c, R.drawable.i_bluetooth, "蓝牙设置", "", false, system("btSettings")));
                Kit.rule(more);
                more.addView(new Kit.Row(c, R.drawable.i_speaker, "系统声音设置", "", false, system("soundSettings")));
                l.addView(more, Kit.wide(c, 20));
                break;
            case "atmos":
                title = "杜比全景声";
                l.addView(Kit.note(c, "这是三星自带的空间音效，开关在系统里，声澜不能代你操作。声澜在全局只能让高频散开一点，再多就会伤到人声，想要更大的声场可以试试它。\n\n两个可以一起开，也可能互相影响，建议开和关各听一遍。\n\n位置：设置，声音和振动，音质和音效，杜比全景声。"));
                l.addView(Kit.button(c, "打开系统声音设置", false, system("soundSettings")), Kit.wide(c, 18));
                break;
            case "guide":
                title = "听不出变化？";
                step(l, "1  先自检", "放一首歌，在连接页点自检。声音约 3 秒变成电话音，说明这个应用经过声澜。没变化就退出播放器，重新打开再试。");
                step(l, "2  还是没变化", "关掉播放器自带的均衡器，关掉别的音效应用。再不行就打开播放器兼容模式，然后重开播放器。通话、部分游戏和 USB 独占播放会绕开系统音效，声澜处理不了。");
                step(l, "3  有变化，但不如原声", "先把强度调到 100%，用「通透」，按住「按住听原声」来回比。如果按住时也不对劲，关掉声澜却正常，说明是手机的音效引擎一接入就改了声音，记下连接页里的引擎名称告诉开发者。");
                step(l, "4  用 Buds4 Pro 时", "在 Galaxy Wearable 里把均衡器放回默认，免得调两遍。360 音频会改变声场，和声澜对比时先关掉。");
                step(l, "5  锁屏后失效", "在应用信息的电池里允许声澜后台运行，并把它移出休眠应用。");
                l.addView(Kit.button(c, "打开应用信息", false, system("appSettings")), Kit.wide(c, 18));
                break;
            default:
                title = "关于声澜";
                l.addView(Kit.pair(c, "版本", host.version()));
                l.addView(Kit.note(c, "只做全局音效。声澜不联网，不录音，也不读取你的文件。\n\n主页的波纹跟着预设和开关变化，不是音乐的实时频谱。系统关掉动画或省电时，画面会自动静止。"), Kit.wide(c, 12));
                l.addView(Kit.heading(c, "调音参考"));
                l.addView(Kit.note(c, "Buds4 Pro 的频响取自 SoundGuys 的实测，S26 Ultra 扬声器取自 Notebookcheck 的实测。耳机的目标曲线参考了 Harman 的听感研究和 AutoEq 收集的公开曲线。数值由声澜自己写成。"));
        }
        sheetName = what;
        sheet.open(title, l, new Runnable() {
            @Override public void run() {
                sheetName = "";
                c.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getWindowToken(), 0);
            }
        });
    }

    private void step(LinearLayout l, String head, String text) {
        TextView h = Look.text(getContext(), head, 15.5f, 600, Look.TEXT);
        l.addView(h, Kit.wide(getContext(), l.getChildCount() == 0 ? 2 : 20));
        l.addView(Kit.note(getContext(), text), Kit.wide(getContext(), 7));
    }
    private Kit.Row pick(final String n, String sub, int icon) {
        return new Kit.Row(getContext(), icon, n, sub, false, new OnClickListener() {
            @Override public void onClick(View v) {
                sheet.close();
                choose(n);
            }
        }).pick(n.equals(preset), Look.tint(n)[0]);
    }
    private Kit.Row choice(final String id, String title, String sub, int tint) {
        return new Kit.Row(getContext(), "none".equals(id) ? R.drawable.i_x : s.speaker() ? R.drawable.i_speaker : R.drawable.i_ear, title, sub, false, new OnClickListener() {
            @Override public void onClick(View v) {
                host.send("fit", id);
                sheet.close();
            }
        }).pick(id.equals(s.fitChoice), tint);
    }
    private void save(EditText field) {
        String n = field.getText().toString().trim();
        if (n.isEmpty()) say("先取个名字");
        else if (Presets.CUSTOM.equals(n) || Presets.find(n) != null || shelf.find(n) != null) say("这个名字用过了，换一个");
        else if (shelf.items.size() >= Shelf.FULL) say("预设太多了，先删掉几个");
        else if (!shelf.add(new Shelf.Item(n, gains.clone(), stage, detail))) say("没存上，看看手机空间");
        else {
            sheet.close();
            preset = n;
            fillCards();
            render(false);
            host.sound(n, gains, stage, detail);
            say("已存到我的预设");
        }
    }
    private void askDelete(final Shelf.Item i) {
        final Context c = getContext();
        LinearLayout l = Kit.column(c);
        l.addView(Kit.note(c, "删掉「" + i.name + "」后不能恢复。正在听的声音不变。"));
        l.addView(Kit.button(c, "删除", true, new OnClickListener() {
            @Override public void onClick(View v) {
                boolean mine = preset.equals(i.name);
                shelf.remove(i);
                if (mine) {
                    preset = Presets.CUSTOM;
                    host.sound(preset, gains, stage, detail);
                }
                fillCards();
                render(false);
                open("presets");
            }
        }), Kit.wide(c, 18));
        l.addView(Kit.button(c, "留着", false, click("presets")), Kit.wide(c, 10));
        sheet.open("删除预设？", l, null);
    }

    /** Sounds from an earlier version have arrived. */
    void shelfChanged(int count) {
        fillCards();
        render(false);
        if (count > 0) say("已搬来 " + count + " 个你保存的预设");
    }
}
