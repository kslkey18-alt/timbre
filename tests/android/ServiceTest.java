package dev.timbre.sound;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.DynamicsProcessing;
import android.media.audiofx.Equalizer;
import android.os.Looper;
import java.io.FileWriter;
import java.io.Writer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.AudioDeviceInfoBuilder;
import org.robolectric.shadows.ShadowAudioEffect;
import org.robolectric.shadows.ShadowLooper;

/** The real service and the real framework classes of Android 17, over a stand-in for the native effect. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 37, shadows = {ServiceTest.Fx.class, ServiceTest.Dp.class, ServiceTest.Eq.class, ServiceTest.Volume.class})
public class ServiceTest {
    static boolean mixDp, sessionDp, eqWorks, control, dead;
    static int writes;
    static final List<Integer> open = new ArrayList<>();
    static final List<AudioEffect> effects = new ArrayList<>();

    /** The native half of every effect. */
    @Implements(AudioEffect.class)
    public static class Fx extends ShadowAudioEffect {
        int session = -1;
        AudioEffect self;
        @Implementation protected int native_setup(Object ref, String type, String uuid, int priority, int session, int device, String address,
                int[] id, Object[] desc, android.os.Parcel a, boolean probe) {
            self = (AudioEffect) ((java.lang.ref.WeakReference<?>) ref).get();
            boolean dynamics = self instanceof DynamicsProcessing;
            if (dead || !(dynamics ? session == 0 ? mixDp : sessionDp : eqWorks)) return -3;
            this.session = session;
            open.add(session);
            if (dynamics) effects.add(self);
            return 0;
        }
        @Implementation protected boolean native_hasControl() { return control; }
        @Override @Implementation protected int native_setParameter(int ps, byte[] p, int vs, byte[] v) {
            writes++;
            return dead ? -7 : super.native_setParameter(ps, p, vs, v);
        }
        @Override @Implementation protected int native_getParameter(int ps, byte[] p, int vs, byte[] v) {
            return dead ? -7 : super.native_getParameter(ps, p, vs, v);
        }
        @Override @Implementation protected void native_release() {
            open.remove((Integer) session);
            effects.remove(self);
            super.native_release();
        }
        static ByteBuffer value(int bytes) { return ByteBuffer.allocate(bytes).order(ByteOrder.nativeOrder()); }
    }

    @Implements(DynamicsProcessing.class)
    public static class Dp extends Fx {
        @Override protected Optional<ByteBuffer> getDefaultParameter(ByteBuffer key) {
            int what = key.duplicate().order(ByteOrder.nativeOrder()).getInt(0);
            return what == 0x10 ? Optional.of((ByteBuffer) value(4).putInt(2).flip()) : Optional.<ByteBuffer>empty();
        }
    }

    @Implements(Equalizer.class)
    public static class Eq extends Fx {
        @Override protected Optional<ByteBuffer> getDefaultParameter(ByteBuffer key) {
            ByteBuffer k = key.duplicate().order(ByteOrder.nativeOrder()), v = value(4);
            int what = k.getInt(0), band = k.remaining() > 4 ? k.getInt(4) : 0;
            if (what == 0) v.putShort((short) 5);
            else if (what == 1) v.putShort((short) -1500).putShort((short) 1500);
            else if (what == 2 || what == 6 || what == 7) v.putShort((short) 0);
            else if (what == 3) v.putInt(new int[]{60000, 230000, 910000, 3600000, 14000000}[band]);
            else return Optional.empty();
            v.flip();
            return Optional.of(v);
        }
    }

    ServiceController<SoundService> controller;
    SoundService service;
    SharedPreferences pref;

    @Before public void setUp() {
        mixDp = sessionDp = eqWorks = control = true;
        dead = false;
        open.clear();
        effects.clear();
        product = "";
        volume(0);
        pref = RuntimeEnvironment.getApplication().getSharedPreferences("sound", Context.MODE_PRIVATE);
        route(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER);
    }
    @After public void tearDown() { if (controller != null) controller.destroy(); }

    static String product = "";
    void route(int type) {
        AudioDeviceInfo d = AudioDeviceInfoBuilder.newBuilder().setType(type).build();
        try {   // what Android reports as the name of a Bluetooth headset
            java.lang.reflect.Field port = AudioDeviceInfo.class.getDeclaredField("mPort");
            port.setAccessible(true);
            java.lang.reflect.Field name = Class.forName("android.media.AudioPort").getDeclaredField("mName");
            name.setAccessible(true);
            name.set(port.get(d), product);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        AudioManager am = RuntimeEnvironment.getApplication().getSystemService(AudioManager.class);
        List<AudioDeviceInfo> l = new ArrayList<>();
        l.add(d);
        Shadows.shadowOf(am).setOutputDevices(l);
        android.media.AudioAttributes attr = new android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build();
        Shadows.shadowOf(am).setAudioDevicesForAttributes(attr, com.google.common.collect.ImmutableList.copyOf(l));
    }
    void start() {
        controller = Robolectric.buildService(SoundService.class).create();
        service = controller.get();
        idle(0);
    }
    static void idle(long ms) { Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); }
    void send(String action, Object value) throws Exception {
        service.command(action, new JSONObject().put("value", value));
        idle(0);
    }
    void choose(String name) throws Exception {
        service.command("choose", new JSONObject().put("value", name));
        idle(0);
    }
    static Voicing.Plan plan(String name, int strength, Voicing.Output o) {
        Presets.Sound s = Presets.find(name);
        return Voicing.plan(s.gains(o.speaker), strength, s.stage, s.detail, o);
    }
    static final Voicing.Output SPEAKER = new Voicing.Output(Fit.PHONE, true, 0, 0), BUDS = new Voicing.Output(Fit.BUDS4_PRO, false, 0, 0);
    /** The volume slider, as dB below the top. */
    void volume(float below) {
        AudioManager am = RuntimeEnvironment.getApplication().getSystemService(AudioManager.class);
        am.setStreamVolume(AudioManager.STREAM_MUSIC, below == 0 ? am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) : 5, 0);
        Volume.below = below;
        RuntimeEnvironment.getApplication().sendBroadcast(new Intent("android.media.VOLUME_CHANGED_ACTION"));
        idle(200);
    }
    @Implements(AudioManager.class)
    public static class Volume extends org.robolectric.shadows.ShadowAudioManager {
        static float below;
        @Implementation protected float getStreamVolumeDb(int stream, int index, int device) { return index == 5 ? -below : 0; }
    }
    String mode() throws Exception { return service.snapshot().getJSONObject("fx").getString("mode"); }
    JSONObject fx() throws Exception { return service.snapshot().getJSONObject("fx"); }

    DynamicsProcessing engine() {
        assertEquals("one live engine", 1, effects.size());
        return (DynamicsProcessing) effects.get(0);
    }
    static void matches(DynamicsProcessing dp, Voicing.Plan p) {
        for (int ch = 0; ch < 2; ch++) {
            assertEquals(p.input, dp.getInputGainByChannelIndex(ch), .02);
            for (int b = 0; b < Voicing.BANDS; b++) {
                DynamicsProcessing.EqBand e = dp.getPreEqBandByChannelIndex(ch, b);
                assertTrue(e.isEnabled());
                assertEquals(Voicing.EDGES[b], e.getCutoffFrequency(), .01);
                assertEquals("ch " + ch + " band " + b, p.eq[ch][b], e.getGain(), .02);
            }
            for (int b = 0; b < Voicing.COMP_BANDS; b++) {
                DynamicsProcessing.MbcBand m = dp.getMbcBandByChannelIndex(ch, b);
                assertEquals(Voicing.COMP_EDGES[b], m.getCutoffFrequency(), .01);
                assertEquals(p.ratio[b], m.getRatio(), .02);
                assertEquals(p.threshold[b], m.getThreshold(), .02);
                assertEquals(p.makeup[b], m.getPostGain(), .02);
                assertEquals(1, m.getExpanderRatio(), 0);
            }
            DynamicsProcessing.Limiter l = dp.getLimiterByChannelIndex(ch);
            assertTrue(l.isEnabled() && l.isInUse());
            assertEquals(0, l.getLinkGroup());
            assertEquals(Voicing.LIMIT_AT, l.getThreshold(), 0);
        }
    }
    /** What the framework classes hold, in the format of the AOSP bench. */
    static void dump(DynamicsProcessing dp, String file) throws Exception {
        String dir = System.getProperty("timbre.dump");
        if (dir == null) return;
        DynamicsProcessing.Config c = dp.getConfig();
        StringBuilder s = new StringBuilder("arch " + c.getPreferredFrameDuration() + " " + c.getPreEqBandCount() + " " + c.getMbcBandCount() + " 0 1\n");
        for (int ch = 0; ch < 2; ch++) {
            s.append("in " + ch + " " + dp.getInputGainByChannelIndex(ch) + "\n");
            for (int b = 0; b < c.getPreEqBandCount(); b++) {
                DynamicsProcessing.EqBand e = dp.getPreEqBandByChannelIndex(ch, b);
                s.append("pre " + ch + " " + b + " 1 " + e.getCutoffFrequency() + " " + e.getGain() + "\n");
            }
            for (int b = 0; b < c.getMbcBandCount(); b++) {
                DynamicsProcessing.MbcBand m = dp.getMbcBandByChannelIndex(ch, b);
                s.append("mbc " + ch + " " + b + " 1 " + m.getCutoffFrequency() + " " + m.getAttackTime() + " " + m.getReleaseTime() + " " + m.getRatio() + " " + m.getThreshold()
                    + " " + m.getKneeWidth() + " " + m.getNoiseGateThreshold() + " " + m.getExpanderRatio() + " " + m.getPreGain() + " " + m.getPostGain() + "\n");
            }
            DynamicsProcessing.Limiter l = dp.getLimiterByChannelIndex(ch);
            s.append("lim " + ch + " 1 " + l.getLinkGroup() + " " + l.getAttackTime() + " " + l.getReleaseTime() + " " + l.getRatio() + " " + l.getThreshold() + " " + l.getPostGain() + "\n");
        }
        try (Writer w = new FileWriter(dir + "/" + file + ".cfg", java.nio.charset.StandardCharsets.UTF_8)) { w.write(s.toString()); }
    }

    @Test public void everyPresetReachesTheEngineAsPlanned() throws Exception {
        product = "Galaxy Buds4 Pro (3A7C)";
        route(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP);
        start();
        assertEquals("off", mode());
        assertTrue(effects.isEmpty());
        send("global", true);
        assertEquals("mix", mode());
        assertEquals("[0]", open.toString());
        assertEquals("buds4pro", service.snapshot().getString("fit"));
        for (Presets.Sound s : Presets.ALL) {
            choose(s.name);
            if (s.name.equals(Presets.FLAT)) {
                assertEquals("neutral", mode());
                assertTrue("flat releases the engine", effects.isEmpty() && open.isEmpty());
                continue;
            }
            DynamicsProcessing dp = engine();
            assertTrue(dp.getEnabled());
            matches(dp, plan(s.name, 100, BUDS));
            dump(dp, s.name);
            assertTrue(fx().getBoolean("confirmed"));
        }
        choose("人声");
        int before = writes;
        choose("人声");
        assertEquals("an unchanged sound writes nothing", before, writes);
        send("strength", 50);
        matches(engine(), plan("人声", 50, BUDS));
        send("strength", 900);
        matches(engine(), plan("人声", 150, BUDS));
        send("strength", 0);
        assertTrue(effects.isEmpty());
        send("strength", 100);
        send("headroom", true);
        assertEquals(plan("人声", 100, BUDS).input - 3, engine().getInputGainByChannelIndex(0), .02);
    }

    @Test public void tuningFollowsTheDevice() throws Exception {
        product = "Galaxy Buds4 Pro";
        route(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP);
        start();
        send("global", true);
        matches(engine(), plan("通透", 100, BUDS));
        volume(24);     // the buds turn themselves down and keep their own tone
        matches(engine(), plan("通透", 100, BUDS));
        send("fit", "none");
        Voicing.Output quiet = new Voicing.Output(Fit.NONE, false, 0, 24);
        matches(engine(), plan("通透", 100, quiet));
        send("fit", "nonsense");
        assertEquals("none", service.snapshot().getString("fitChoice"));
        send("fit", "auto");
        product = "Other Buds";
        route(AudioDeviceInfo.TYPE_BLE_HEADSET);
        ShadowLooper.idleMainLooper(4, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals("none", service.snapshot().getString("fit"));
        matches(engine(), plan("通透", 100, quiet));
        send("fit", "buds4pro");    // renamed buds, set by hand
        matches(engine(), plan("通透", 100, BUDS));
        assertEquals(Fit.S26_ULTRA, Fit.speaker("SM-S948N"));
        assertEquals(Fit.PHONE, Fit.speaker("SM-S942N"));
        assertEquals(Fit.PHONE, Fit.speaker(null));
    }

    @Test public void theVolumeSliderReachesTheTuning() throws Exception {
        start();
        send("global", true);
        matches(engine(), plan("通透", 100, SPEAKER));
        volume(20);
        matches(engine(), plan("通透", 100, new Voicing.Output(Fit.PHONE, true, 20, 20)));
        send("contour", false);
        matches(engine(), plan("通透", 100, new Voicing.Output(Fit.PHONE, true, 20, 0)));
        volume(0);
        matches(engine(), plan("通透", 100, SPEAKER));
        choose("对白");
        volume(30);
        matches(engine(), plan("对白", 100, new Voicing.Output(Fit.PHONE, true, 30, 0)));
    }

    @Test public void compareAndProbeReturnToTheSound() throws Exception {
        start();
        send("global", true);
        Voicing.Plan mine = plan("通透", 100, SPEAKER);
        matches(engine(), mine);
        send("compare", true);
        matches(engine(), Voicing.neutral(Math.min(0, mine.loudness)));
        send("compare", false);
        matches(engine(), mine);
        send("compare", true);
        idle(61000);
        matches(engine(), mine);
        choose("平直");
        assertTrue(effects.isEmpty());
        send("probe", true);
        assertTrue("the check works on flat too", engine().getPreEqBandByChannelIndex(0, 0).getGain() < -30);
        idle(4000);
        assertTrue(effects.isEmpty());
        send("global", false);
        send("probe", true);
        send("compare", true);
        assertTrue("nothing attaches while off", effects.isEmpty());
    }

    @Test public void eachOutputKeepsItsOwnSound() throws Exception {
        start();
        send("global", true);
        choose("低音");
        product = "Galaxy Buds4 Pro";
        route(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP);
        ShadowLooper.idleMainLooper(4, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals("bluetooth", service.snapshot().getString("kind"));
        assertEquals("通透", service.snapshot().getString("preset"));
        choose("宽阔");
        route(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER);
        ShadowLooper.idleMainLooper(4, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals("低音", service.snapshot().getString("preset"));
        matches(engine(), plan("低音", 100, SPEAKER));
        assertEquals("[0]", open.toString());
        // One slot for all: an untouched preset still takes the shape made for the output.
        send("profiles", false);
        matches(engine(), plan("低音", 100, SPEAKER));
        route(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP);
        ShadowLooper.idleMainLooper(4, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals("低音", service.snapshot().getString("preset"));
        matches(engine(), plan("低音", 100, BUDS));
    }

    @Test public void untouchedSoundsOf20MoveOnAndOwnOnesStay() throws Exception {
        float[] old = {-1, -.5f, -1.5f, -4, -3, .5f, 3, 4, 2.5f, 1.5f};
        SharedPreferences.Editor e = pref.edit().putBoolean("tuning3", true).putBoolean("global", true);
        for (String slot : new String[]{"speaker", "bluetooth"}) {
            e.putString(slot + ".preset", "通透").putInt(slot + ".strength", 90).putInt(slot + ".detail", 15)
                .putInt(slot + ".stage", slot.equals("speaker") ? 60 : 45);
            for (int i = 0; i < 10; i++) e.putFloat(slot + ".b" + i, old[i]);
        }
        e.commit();
        start();
        assertTrue("2.0 users keep the switch", service.snapshot().getBoolean("global"));
        matches(engine(), plan("通透", 90, SPEAKER));
        product = "Galaxy Buds4 Pro";
        route(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP);
        ShadowLooper.idleMainLooper(4, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals("a changed stage makes it their own", 45, service.snapshot().getInt("stage"));
        matches(engine(), Voicing.plan(old, 90, 45, 15, BUDS));
    }

    @Test public void oldSettingsMoveOver() throws Exception {
        SharedPreferences.Editor e = pref.edit().putBoolean("tuning2", true).putBoolean("global", true)
            .putString("speaker.preset", "弹性低音").putInt("speaker.strength", 80).putInt("speaker.width", 12)
            .putString("bluetooth.preset", "我的声音").putInt("bluetooth.strength", 60);
        float[] bass = {1, 1.5f, 1, -.5f, -1, 0, 1, 1, .5f, .5f}, own = {2, 1, 0, -2, 0, 0, 3, 0, 0, 1};
        for (int i = 0; i < 10; i++) e.putFloat("speaker.b" + i, bass[i]).putFloat("bluetooth.b" + i, own[i]);
        e.commit();
        start();
        JSONObject s = service.snapshot();
        assertFalse("never on by itself after an update", s.getBoolean("global"));
        assertEquals("低音", s.getString("preset"));
        assertEquals(80, s.getInt("strength"));
        route(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP);
        ShadowLooper.idleMainLooper(4, java.util.concurrent.TimeUnit.SECONDS);
        s = service.snapshot();
        assertEquals("我的声音", s.getString("preset"));
        assertEquals(3, s.getJSONArray("gains").getDouble(6), 0);
        assertEquals(0, s.getInt("stage"));
        controller.destroy();
        start();
        assertEquals("我的声音", service.snapshot().getString("preset"));
    }

    @Test public void fallsBackAndSaysSo() throws Exception {
        mixDp = sessionDp = false;
        start();
        send("global", true);
        assertEquals("basic", mode());
        assertEquals("[0]", open.toString());
        assertEquals(5, fx().getInt("bands"));
        assertTrue(fx().getString("reason").contains("声场"));
        sessionDp = true;
        SoundService.forward(1234, "com.example.player", true);
        idle(0);
        assertEquals("session", mode());
        assertEquals("[1234]", open.toString());
        assertEquals("com.example.player", fx().getJSONArray("packages").getString(0));
        SoundService.forward(1234, "com.example.player", false);
        idle(0);
        assertEquals("basic", mode());
        eqWorks = false;
        send("retry", true);
        assertEquals("waiting", mode());
        assertTrue(open.isEmpty());
    }

    @Test public void compatibilityModeUsesAnnouncedSessionsOnly() throws Exception {
        start();
        send("global", true);
        send("compat", true);
        assertEquals("waiting", mode());
        for (int i = 1; i <= 14; i++) SoundService.forward(i * 8, "p" + i, true);
        idle(0);
        assertEquals("session", mode());
        assertEquals(12, open.size());
        assertFalse(open.contains(0));
        send("compat", false);
        assertEquals("[0]", open.toString());
    }

    @Test public void reconnectsAfterLosingTheEngine() throws Exception {
        start();
        send("global", true);
        control = false;
        idle(4000);
        assertEquals("waiting", mode());
        assertTrue(fx().getString("reason").contains("其他音效应用"));
        idle(200000);
        assertTrue("no handle leaks while retrying", open.isEmpty());
        control = true;
        idle(31000);
        assertEquals("mix", mode());
        assertEquals("[0]", open.toString());
        dead = true;                        // the audio server restarted
        idle(9500);
        assertNotEquals("mix", mode());
        dead = false;
        idle(31000);
        assertEquals("mix", mode());
        matches(engine(), plan("通透", 100, SPEAKER));
    }

    @Test public void foregroundStateFollowsTheSwitch() throws Exception {
        start();
        controller.withIntent(new Intent().setAction("enable")).startCommand(0, 1);
        idle(0);
        assertTrue(SoundService.isOn());
        assertNotNull(Shadows.shadowOf(service).getLastForegroundNotification());
        assertFalse(Shadows.shadowOf(service).isForegroundStopped());
        assertTrue(SoundService.switchOff());
        idle(0);
        assertTrue(Shadows.shadowOf(service).isForegroundStopped());
        assertTrue(Shadows.shadowOf(service).isStoppedBySelf());
        assertTrue(open.isEmpty());
        assertFalse(pref.getBoolean("global", true));
    }

    @Test public void playersAnnounceThemselves() throws Exception {
        start();
        send("global", true);
        Context app = RuntimeEnvironment.getApplication();
        app.sendBroadcast(new Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, 41).putExtra(AudioEffect.EXTRA_PACKAGE_NAME, "com.example.music"));
        app.sendBroadcast(new Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, 42).putExtra(AudioEffect.EXTRA_PACKAGE_NAME, "<script>"));
        idle(0);
        assertEquals(1, fx().getInt("detected"));
        assertEquals("the mix already covers them", "[0]", open.toString());
    }
}
