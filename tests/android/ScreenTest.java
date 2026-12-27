package dev.timbre.sound;

import static org.junit.Assert.*;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.media.AudioDeviceInfo;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.TextView;
import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowWebView;

/** The real screen on top of the real service: every control has to arrive in the sound. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 37, qualifiers = "w384dp-h832dp-xhdpi",
    shadows = {ServiceTest.Fx.class, ServiceTest.Dp.class, ServiceTest.Eq.class, ServiceTest.Volume.class})
public class ScreenTest {
    private final ServiceTest phone = new ServiceTest();
    private ActivityController<MainActivity> controller;
    private Deck deck;

    @Before public void setUp() throws Exception {
        // One frame every 16 ms, or the endless background would take all the time there is.
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        phone.setUp();
        ServiceTest.product = "Galaxy Buds4 Pro";
        phone.route(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP);
        phone.start();
        Shadows.shadowOf(RuntimeEnvironment.getApplication())
            .setComponentNameAndServiceForBindService(new ComponentName(app(), SoundService.class), phone.service.onBind(null));
    }
    @After public void tearDown() {
        if (controller != null) controller.pause().stop().destroy();
        phone.tearDown();
    }
    private static Context app() { return RuntimeEnvironment.getApplication(); }

    private void open() {
        controller = Robolectric.buildActivity(MainActivity.class).setup();
        deck = (Deck) ((ViewGroup) controller.get().findViewById(android.R.id.content)).getChildAt(0);
        wait(1500);
    }
    private static void wait(int ms) { ServiceTest.idle(ms); }

    // ---- Finding and touching ----

    private static void all(View v, List<View> into) {
        if (v.getVisibility() != View.VISIBLE) return;
        into.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) all(((ViewGroup) v).getChildAt(i), into);
    }
    private List<View> shown() {
        List<View> l = new ArrayList<>();
        all(deck, l);
        return l;
    }
    private <T extends View> T first(Class<T> c) {
        for (View v : shown()) if (c.isInstance(v)) return c.cast(v);
        throw new AssertionError("no " + c.getSimpleName());
    }
    private static String says(View v) {
        if (v.getContentDescription() != null) return v.getContentDescription().toString();
        if (v instanceof Kit.Row) return ((Kit.Row) v).name.getText().toString();
        return v instanceof TextView ? ((TextView) v).getText().toString() : "";
    }
    private View find(String words) {
        View hit = null;
        for (View v : shown()) if (v.isClickable() && says(v).equals(words)) hit = v;
        assertNotNull("nothing to press called " + words, hit);
        return hit;
    }
    private void press(String words) {
        assertTrue(words, find(words).performClick());
        wait(900);
    }
    private boolean reads(String words) {
        for (View v : shown()) if (v instanceof TextView && ((TextView) v).getText().toString().contains(words)) return true;
        return false;
    }
    private static void touch(View v, long down, int act, float x, float y) {
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), act, x, y, 0);
        v.dispatchTouchEvent(e);
        e.recycle();
    }
    private static void drag(View v, float x0, float y0, float x1, float y1) {
        long t = SystemClock.uptimeMillis();
        touch(v, t, MotionEvent.ACTION_DOWN, x0, y0);
        for (int i = 1; i <= 20; i++) {
            wait(8);
            touch(v, t, MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 20, y0 + (y1 - y0) * i / 20);
        }
        touch(v, t, MotionEvent.ACTION_UP, x1, y1);
        wait(300);
    }
    private String sound() throws Exception { return phone.service.snapshot().getString("preset"); }
    private int number(String key) throws Exception { return phone.service.snapshot().getInt(key); }
    private double gain(int band) throws Exception { return phone.service.snapshot().getJSONArray("gains").getDouble(band); }

    // ---- Tests ----

    @Test public void switchAndPresetsArriveInTheSound() throws Exception {
        open();
        assertTrue(reads("Galaxy Buds4 Pro"));
        assertFalse(SoundService.isOn());
        Orb orb = first(Orb.class);
        assertTrue(orb.performClick());
        wait(900);
        assertTrue(SoundService.isOn());
        assertEquals("全局音效，已开启", says(orb));
        assertEquals("mix", phone.mode());
        assertTrue(reads("已按 Galaxy Buds4 Pro 单独校准"));
        for (Presets.Sound p : Presets.ALL) {
            press(p.name);
            assertEquals(p.name, sound());
            assertTrue(p.name, reads(p.hint));
            if (!p.name.equals(Presets.FLAT)) ServiceTest.matches(phone.engine(), ServiceTest.plan(p.name, 100, ServiceTest.BUDS));
        }
        assertEquals("neutral", phone.mode());
        orb.performClick();
        wait(900);
        assertFalse(SoundService.isOn());
        assertEquals("全局音效，已关闭", says(orb));
    }

    @Test public void holdingComparesAndLettingGoReturns() throws Exception {
        open();
        first(Orb.class).performClick();
        wait(900);
        View b = find("按住听原声");
        long t = SystemClock.uptimeMillis();
        touch(b, t, MotionEvent.ACTION_DOWN, 20, 20);
        wait(300);
        assertTrue(phone.service.snapshot().getBoolean("comparing"));
        assertTrue(reads("正在听原声"));
        touch(b, t, MotionEvent.ACTION_UP, 20, 20);
        wait(300);
        assertFalse(phone.service.snapshot().getBoolean("comparing"));
        touch(b, t, MotionEvent.ACTION_DOWN, 20, 20);
        wait(300);
        controller.pause().stop();
        assertFalse("leaving the app ends it", phone.service.snapshot().getBoolean("comparing"));
        controller.start().resume();
        wait(900);
        assertTrue(reads("按住听原声"));
    }

    @Test public void curveSlidersAndSavedSounds() throws Exception {
        open();
        first(Orb.class).performClick();
        press("调音");
        CurveView c = first(CurveView.class);
        double before = gain(3);
        float x = c.getWidth() * .37f;
        drag(c, x, c.getHeight() * .5f, x, c.getHeight() * .25f);
        assertEquals("自定义", sound());
        int moved = -1;
        for (int b = 0; b < 10; b++) if (Math.abs(gain(b) - Presets.ALL[0].gains(false)[b]) > .4) {
            assertEquals("one finger moves one band", -1, moved);
            moved = b;
        }
        assertTrue("band " + moved, moved >= 0 && gain(moved) > before);
        double now = gain(moved);
        press("增加 0.5 分贝");
        assertEquals(now + .5, gain(moved), .01);
        press("降低 0.5 分贝");
        assertEquals(now, gain(moved), .01);

        List<SlideView> s = new ArrayList<>();
        for (View v : shown()) if (v instanceof SlideView) s.add((SlideView) v);
        assertEquals(3, s.size());
        float y = s.get(0).getHeight() / 2f, w = s.get(0).getWidth();
        drag(s.get(0), w * 2 / 3, y, w * .4f, y);
        assertTrue("strength " + number("strength"), number("strength") > 40 && number("strength") < 80);
        drag(s.get(1), w * .05f, y, w * .5f, y);
        assertTrue("stage " + number("stage"), number("stage") > 35 && number("stage") < 65);
        drag(s.get(2), w * .05f, y, w * .98f, y);
        assertEquals(100, number("detail"));

        press("保存成我的预设");
        first(EditText.class).setText("通透");
        press("保存");
        assertTrue("a name can be used once", reads("这个名字用过了"));
        first(EditText.class).setText("我的耳朵");
        press("保存");
        assertEquals("我的耳朵", sound());
        assertEquals(1, new Shelf(app()).items.size());
        double kept = gain(moved);
        press("声音");
        press("人声");
        press("我的耳朵");
        assertEquals("我的耳朵", sound());
        assertEquals(kept, gain(moved), .01);
        assertEquals(100, number("detail"));

        press("全部预设");
        press("删除我的耳朵");
        press("删除");
        assertEquals("自定义", sound());
        assertEquals("what plays stays", kept, gain(moved), .01);
        assertTrue(new Shelf(app()).items.isEmpty());
        controller.get().onBackPressed();
        wait(900);
        press("调音");
        press("归零");
        assertEquals("平直", sound());
    }

    @Test public void theConnectionPageReachesTheService() throws Exception {
        open();
        first(Orb.class).performClick();
        press("连接");
        assertTrue(reads("总输出已接通") && reads("34 段"));
        String[][] rows = {{"按设备记住音效", "profiles"}, {"防破音余量", "headroom"}, {"播放器兼容模式", "compat"}};
        for (String[] r : rows) {
            boolean was = phone.service.snapshot().getBoolean(r[1]);
            press(r[0]);
            assertEquals(r[0], !was, phone.service.snapshot().getBoolean(r[1]));
            press(r[0]);
            assertEquals(r[0], was, phone.service.snapshot().getBoolean(r[1]));
        }
        press("小音量补偿");
        assertTrue("these earphones do it themselves", reads("自己会随音量调整"));
        press("自检：让音乐变成电话音");
        assertTrue(phone.service.snapshot().getBoolean("probing"));
        wait(4000);
        assertFalse(phone.service.snapshot().getBoolean("probing"));
        press("专属校准");
        press("不用");
        assertEquals("none", phone.service.snapshot().getString("fit"));
        assertTrue(reads("已关闭，只用预设本身"));
        press("专属校准");
        press("Galaxy Buds4 Pro");
        assertEquals("buds4pro", phone.service.snapshot().getString("fit"));
    }

    @Test public void backClosesOneThingAtATime() {
        open();
        Activity a = controller.get();
        press("连接");
        press("听不出变化？");
        assertTrue(reads("先自检"));
        a.onBackPressed();
        wait(900);
        assertFalse(reads("先自检"));
        assertTrue(reads("按设备调音"));
        a.onBackPressed();
        wait(900);
        assertTrue(reads("按住听原声"));
        assertFalse(a.isFinishing());
    }

    @Test public void everythingToPressIsNamedAndLargeEnough() {
        open();
        String[] places = {"声音", "调音", "连接"}, panes = {"presets", "save", "devices", "atmos", "guide", "about"};
        float d = app().getResources().getDisplayMetrics().density;
        for (int i = 0; i < places.length + panes.length; i++) {
            if (i < places.length) press(places[i]);
            else {
                deck.open(panes[i - places.length]);
                wait(900);
            }
            for (View v : shown()) {
                if (!v.isClickable() || !v.isShown() || v instanceof Sheet) continue;
                AccessibilityNodeInfo n = v.createAccessibilityNodeInfo();
                boolean spoken = !says(v).trim().isEmpty() || v instanceof SlideView || v instanceof CurveView || n.getHintText() != null;
                assertTrue("no words for " + v, spoken);
                assertTrue(says(v) + " is " + v.getHeight() / d + " dp tall", v.getHeight() / d >= 40);
                assertTrue(says(v) + " is " + v.getWidth() / d + " dp wide", v.getWidth() / d >= 40);
                assertTrue(v.getWidth() <= deck.getWidth());
            }
        }
    }

    @Test public void soundsSavedIn20MoveOver() throws Exception {
        assertTrue(new File(app().getDataDir(), "app_webview").mkdirs());
        open();
        WebView web = Shelf.carrier;
        assertNotNull(web);
        assertNull("it is never shown", web.getParent());
        ShadowWebView s = Shadows.shadowOf(web);
        assertEquals("the address whose storage 2.0 used", "https://appassets.androidplatform.net/index.html", s.getLastLoadedUrl());
        final android.net.Uri u = android.net.Uri.parse(s.getLastLoadedUrl());
        java.io.InputStream in = s.getWebViewClient().shouldInterceptRequest(web, new WebResourceRequest() {
            @Override public android.net.Uri getUrl() { return u; }
            @Override public boolean isForMainFrame() { return true; }
            @Override public boolean isRedirect() { return false; }
            @Override public boolean hasGesture() { return false; }
            @Override public String getMethod() { return "GET"; }
            @Override public Map<String, String> getRequestHeaders() { return null; }
        }).getData();
        assertTrue(new String(in.readAllBytes(), "UTF-8").contains("localStorage.getItem('timbre.v1')"));
        Object bridge = s.getJavascriptInterface("Timbre");
        java.lang.reflect.Method m = bridge.getClass().getMethod("saved", String.class);
        m.setAccessible(true);
        m.invoke(bridge, "[[\"夜里听\",\"bookmark\",[1,2,3,0,0,0,0,-1,-2,-30],\"\",35,20],[\"坏的\",\"bookmark\",[1],\"\",0,0]]");
        wait(900);
        assertNull("closed again", Shelf.carrier);
        Shelf shelf = new Shelf(app());
        assertEquals(1, shelf.items.size());
        assertEquals("[1.0, 2.0, 3.0, 0.0, 0.0, 0.0, 0.0, -1.0, -2.0, -12.0]", Arrays.toString(shelf.items.get(0).gains));
        assertEquals(35, shelf.items.get(0).stage);
        press("夜里听");
        assertEquals("夜里听", sound());
        assertEquals("only once", 0, shelf.merge("[[\"夜里听\",\"bookmark\",[0,0,0,0,0,0,0,0,0,0],\"\",0,0]]"));
    }
    @Test public void nothingMovesWhenTheSystemAsksForCalm() throws Exception {
        android.animation.ValueAnimator.setDurationScale(0);
        try {
            open();
            first(Orb.class).performClick();
            ServiceTest.idle(20);
            assertTrue(SoundService.isOn());
            press("调音");
            assertEquals(0, first(CurveView.class).getTranslationX(), 0);
        } finally { android.animation.ValueAnimator.setDurationScale(1); }
    }
}
