package dev.timbre.sound;

import android.content.Context;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.DynamicsProcessing;
import android.media.audiofx.Equalizer;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;

/**
 * Main-thread owner of the audio effect handles.
 *
 * First choice is DynamicsProcessing on the output mix (session 0). Android
 * keeps that effect running when a player switches on an effect of its own,
 * while it silently suspends an Equalizer on the mix, and it can treat the two
 * channels differently, which an Equalizer cannot. Next come the sessions that
 * players announce, and last the plain Equalizer.
 *
 * An enabled handle shows that Android accepted the effect. It can't show which
 * apps play through it, and nothing here may claim so.
 */
public final class SystemFx {
    private static final int MAX_SESSIONS = 12;
    private static final int PRIORITY = 100;
    private static final long STABLE_MS = 20000, VERIFY_MS = 6000;
    private static final String OCCUPIED = "其他音效应用正在控制系统引擎，请先关闭它。";
    private static final String LOST = "音效连接中断了，正在自动重连。";

    private final String self;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<Integer, String> players = new LinkedHashMap<>();
    private final Map<Integer, Engine> live = new LinkedHashMap<>();
    private Voicing.Plan plan = Voicing.neutral(0);
    private float[] curve = new float[Voicing.HZ.length];
    private boolean enabled, sessionOnly, recoveryScheduled;
    private String mixError = "", playerError = "";
    private long lastCheck, lastVerify, connectedAt;
    private int recoveryAttempts;

    public SystemFx(Context context) {
        self = context.getPackageName();
    }

    public void setEnabled(boolean on) {
        if (enabled == on) return;
        enabled = on;
        retry();
    }

    /** For players that leave the shared mix but announce their session. */
    public void setSessionOnly(boolean only) {
        if (sessionOnly == only) return;
        sessionOnly = only;
        retry();
    }

    /** Fresh handles. Also needed after a change of output device: the engine keeps
     * the sample rate it was created with, and a new rate would shift every band. */
    public void retry() {
        main.removeCallbacks(recover);
        recoveryScheduled = false;
        recoveryAttempts = 0;
        clear();
        mixError = playerError = "";
        if (enabled) connectOrRetry();
    }

    public void release() {
        enabled = false;
        retry();
        players.clear();
    }

    /** @param curve the tone in dB for the ten bands, used only by the basic equalizer */
    public void apply(Voicing.Plan plan, float[] curve) {
        this.plan = plan;
        this.curve = curve;
        for (Engine e : live.values().toArray(new Engine[0])) {
            try {
                if (!e.fx.hasControl()) disconnected(e, OCCUPIED);
                else e.write(plan, curve);
            } catch (RuntimeException | LinkageError failure) {
                disconnected(e, LOST);
            }
        }
    }

    public void session(int id, String pkg, boolean open) {
        if (id <= 0 || self.equals(pkg)) return;
        // Any app can send these broadcasts. Bound what is kept and never show raw text.
        if (pkg == null || pkg.length() > 255 || !pkg.matches("[A-Za-z0-9_.]+")) pkg = "";
        String previous = players.get(id);
        if (!open) {
            if (previous == null || (!pkg.isEmpty() && !previous.isEmpty() && !pkg.equals(previous))) return;
            players.remove(id);
            boolean had = live.containsKey(id);
            detach(id);
            if (players.isEmpty()) playerError = "";
            if (had && enabled && live.isEmpty()) connectOrRetry();
            return;
        }
        if (previous == null && players.size() >= MAX_SESSIONS) {
            int oldest = players.keySet().iterator().next();
            players.remove(oldest);
            detach(oldest);
        }
        if (!pkg.isEmpty() || previous == null) players.put(id, pkg);
        if (!enabled || live.containsKey(id)) return;
        Engine mix = live.get(0);
        if (mix != null && mix.full) return;
        if (attach(id, true)) detach(0);
        else if (mix == null) attach(id, false);
    }

    /** Another app may hold the engine now and let go of it later. */
    private void connectOrRetry() {
        connect();
        if (live.isEmpty() && (!sessionOnly || !players.isEmpty())) scheduleRecovery();
    }

    private void connect() {
        if (!sessionOnly && attach(0, true)) return;
        attachPlayers(true);
        if (live.isEmpty() && !sessionOnly) attach(0, false);
        if (live.isEmpty()) attachPlayers(false);
    }

    private void attachPlayers(boolean full) {
        for (Integer id : players.keySet().toArray(new Integer[0])) {
            if (!live.containsKey(id)) attach(id, full);
        }
    }

    private boolean attach(int id, boolean full) {
        Engine e = null;
        String failure = id == 0 ? "系统没有开放总输出音效。" : "播放器不支持接入音效，或已停止播放。";
        try {
            e = full ? new Dynamics(id, plan) : new Basic(id);
            if (!e.fx.hasControl()) {
                failure = OCCUPIED;
            } else {
                if (!full) e.write(plan, curve);
                if (e.fx.setEnabled(true) == AudioEffect.SUCCESS && e.fx.hasControl() && e.fx.getEnabled()) {
                    e.confirm();
                    observe(e);
                    live.put(id, e);
                    connectedAt = lastVerify = SystemClock.elapsedRealtime();
                    if (id == 0) mixError = "";
                    else playerError = "";
                    return true;
                }
            }
        } catch (SecurityException denied) {
            failure = id == 0 ? "系统不允许总输出音效。" : "系统不允许接入这个播放器。";
        } catch (RuntimeException | LinkageError unsupported) {
            // Vendors may lack the effect, or reject a parameter after creating it.
        }
        if (e != null) e.close();
        if (id == 0) mixError = failure;
        else playerError = failure;
        return false;
    }

    private void observe(final Engine e) {
        try {
            e.fx.setControlStatusListener(new AudioEffect.OnControlStatusChangeListener() {
                @Override public void onControlStatusChange(AudioEffect effect, boolean granted) {
                    if (!granted) checkSoon(e);
                }
            });
            e.fx.setEnableStatusListener(new AudioEffect.OnEnableStatusChangeListener() {
                @Override public void onEnableStatusChange(AudioEffect effect, boolean on) {
                    if (!on) checkSoon(e);
                }
            });
        } catch (RuntimeException | LinkageError ignored) {
            // tick() polls the handles as well.
        }
    }

    private void checkSoon(final Engine e) {
        main.post(new Runnable() {
            @Override public void run() { check(e, false); }
        });
    }

    private void check(Engine e, boolean verify) {
        if (!enabled || live.get(e.id) != e) return;
        try {
            if (!e.fx.hasControl()) disconnected(e, OCCUPIED);
            else if (!e.fx.getEnabled()) disconnected(e, LOST);
            else if (verify) e.confirm();
        } catch (RuntimeException | LinkageError dead) {
            // Reading a value back is what notices a restarted audio server.
            disconnected(e, LOST);
        }
    }

    /** Call now and then while the service runs. */
    public void tick() {
        long now = SystemClock.elapsedRealtime();
        if (!enabled || now - lastCheck < 900) return;
        lastCheck = now;
        boolean verify = now - lastVerify >= VERIFY_MS;
        if (verify) lastVerify = now;
        for (Engine e : live.values().toArray(new Engine[0])) check(e, verify);
        if (!live.isEmpty() && now - connectedAt > STABLE_MS) recoveryAttempts = 0;
    }

    private void disconnected(Engine e, String why) {
        if (live.get(e.id) != e) return;
        detach(e.id);
        if (e.id == 0) mixError = why;
        else playerError = why;
        scheduleRecovery();
    }

    private void scheduleRecovery() {
        if (!enabled || recoveryScheduled) return;
        recoveryScheduled = true;
        main.postDelayed(recover, Math.min(30000L, 850L << Math.min(6, recoveryAttempts++)));
    }

    private final Runnable recover = new Runnable() {
        @Override public void run() {
            recoveryScheduled = false;
            if (!enabled || (live.containsKey(0) && live.get(0).full)) return;
            clear();
            connectOrRetry();
        }
    };

    private void detach(int id) {
        Engine e = live.remove(id);
        if (e != null) e.close();
    }

    private void clear() {
        for (Engine e : live.values()) e.close();
        live.clear();
    }

    public JSONObject status() {
        tick();
        Engine first = live.isEmpty() ? null : live.values().iterator().next();
        String mode, reason = "";
        if (!enabled) mode = "off";
        else if (first != null && !first.full) {
            mode = "basic";
            reason = "这台设备只给了基础均衡器：音色有效，声场和细节不起作用，整体会偏小声。";
        } else if (live.containsKey(0)) mode = "mix";
        else if (first != null) {
            mode = "session";
            if (live.size() < players.size()) reason = "有播放器没能接入音效。";
        } else if (players.isEmpty()) {
            mode = "waiting";
            reason = mixError + "请重新打开播放器并开始播放。";
        } else {
            mode = "unavailable";
            reason = playerError.isEmpty() ? LOST : playerError;
        }
        LinkedHashSet<String> names = new LinkedHashSet<>();
        for (int id : live.keySet()) {
            String label = players.get(id);
            if (label != null && !label.isEmpty()) names.add(label);
        }
        JSONObject result = new JSONObject();
        try {
            result.put("mode", mode);
            result.put("count", live.size());
            result.put("bands", first == null ? 0 : first.bands);
            result.put("name", first == null ? "" : first.name);
            result.put("confirmed", first != null && first.confirmed);
            result.put("packages", new JSONArray(names));
            result.put("detected", players.size());
            result.put("reason", reason);
            result.put("sessionOnly", sessionOnly);
        } catch (JSONException ignored) {}
        return result;
    }

    /** One effect handle. */
    private abstract static class Engine {
        final int id;
        final boolean full;
        final AudioEffect fx;
        String name = "";
        int bands;
        boolean confirmed;

        Engine(int id, boolean full, AudioEffect fx) {
            this.id = id;
            this.full = full;
            this.fx = fx;
            try {
                AudioEffect.Descriptor info = fx.getDescriptor();
                if (info != null && info.name != null) name = info.name;
            } catch (RuntimeException | LinkageError ignored) {}
        }

        abstract void write(Voicing.Plan plan, float[] curve);
        /** Read something back. Throws when the handle is dead. */
        abstract void confirm();

        void close() {
            try { fx.setControlStatusListener(null); } catch (RuntimeException | LinkageError ignored) {}
            try { fx.setEnableStatusListener(null); } catch (RuntimeException | LinkageError ignored) {}
            try { if (fx.hasControl()) fx.setEnabled(false); } catch (RuntimeException | LinkageError ignored) {}
            try { fx.release(); } catch (RuntimeException | LinkageError ignored) {}
        }
    }

    private static final class Dynamics extends Engine {
        private static final int PROBE = Voicing.BANDS / 2;
        final DynamicsProcessing dp;
        final int channels;
        final float[][] eq;
        final float[][] comp = new float[Voicing.COMP_BANDS][];
        float input;

        Dynamics(int id, Voicing.Plan plan) {
            this(id, new DynamicsProcessing(PRIORITY, id, layout()));
            try {
                if (!fx.hasControl()) return;   // attach() reports it and closes the handle
                write(plan, null);
            } catch (RuntimeException | LinkageError failure) {
                close();
                throw failure;
            }
        }

        private Dynamics(int id, DynamicsProcessing dp) {
            super(id, true, dp);
            this.dp = dp;
            int n = 0;
            try { n = dp.getChannelCount(); } catch (RuntimeException | LinkageError ignored) {}
            channels = n;
            eq = new float[Math.max(0, n)][];
            bands = Voicing.BANDS;
            input = Float.NaN;
            if (n < 1 || n > 32) {
                close();
                throw new UnsupportedOperationException("Channel count " + n);
            }
        }

        /** Every stage starts out silent on the signal: unity gains, ratio 1. */
        private static DynamicsProcessing.Config layout() {
            DynamicsProcessing.Eq eq = new DynamicsProcessing.Eq(true, true, Voicing.BANDS);
            for (int b = 0; b < Voicing.BANDS; b++) eq.setBand(b, new DynamicsProcessing.EqBand(true, Voicing.EDGES[b], 0));
            DynamicsProcessing.Mbc mbc = new DynamicsProcessing.Mbc(true, true, Voicing.COMP_BANDS);
            for (int b = 0; b < Voicing.COMP_BANDS; b++) mbc.setBand(b, compressor(b, 12, 160, 1, 0, 10, 0));
            return new DynamicsProcessing.Config.Builder(DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    Voicing.CHANNELS, true, Voicing.BANDS, true, Voicing.COMP_BANDS, false, 0, true)
                .setPreferredFrameDuration(Voicing.FRAME_MS)
                .setPreEqAllChannelsTo(eq)
                .setMbcAllChannelsTo(mbc)
                .setLimiterAllChannelsTo(limiter())
                .build();
        }

        private static DynamicsProcessing.Limiter limiter() {
            return new DynamicsProcessing.Limiter(true, true, 0, Voicing.LIMIT_ATTACK, Voicing.LIMIT_RELEASE,
                    Voicing.LIMIT_RATIO, Voicing.LIMIT_AT, 0);
        }

        private static DynamicsProcessing.MbcBand compressor(int b, float attack, float release, float ratio,
                float threshold, float knee, float makeup) {
            return new DynamicsProcessing.MbcBand(true, Voicing.COMP_EDGES[b], attack, release, ratio, threshold, knee,
                    -120, 1, 0, makeup);
        }

        @Override void write(Voicing.Plan p, float[] unused) {
            boolean first = Float.isNaN(input);
            // Level goes down before boosts arrive, and up only after cuts have.
            boolean early = first || p.input <= input;
            if (early) level(p.input);
            for (int ch = 0; ch < channels; ch++) {
                float[] want = ch < Voicing.CHANNELS && channels > 1 ? p.eq[ch] : p.tone;
                for (int b = 0; b < Voicing.BANDS; b++) {
                    if (eq[ch] != null && Math.abs(eq[ch][b] - want[b]) < .01f) continue;
                    dp.setPreEqBandByChannelIndex(ch, b, new DynamicsProcessing.EqBand(true, Voicing.EDGES[b], want[b]));
                }
                eq[ch] = want.clone();
            }
            for (int b = 0; b < Voicing.COMP_BANDS; b++) {
                float[] want = {p.ratio[b], p.threshold[b], p.makeup[b]};
                float[] had = comp[b];
                if (had != null && near(had, want)) continue;
                for (int ch = 0; ch < channels; ch++) {
                    dp.setMbcBandByChannelIndex(ch, b, compressor(b, p.attack, p.release, want[0], want[1], p.knee, want[2]));
                }
                comp[b] = want;
            }
            if (first) for (int ch = Voicing.CHANNELS; ch < channels; ch++) {
                dp.setLimiterByChannelIndex(ch, limiter());
            }
            if (!early) level(p.input);
        }

        private void level(float db) {
            if (Math.abs(input - db) < .01f) return;
            for (int ch = 0; ch < channels; ch++) dp.setInputGainbyChannel(ch, db);
            input = db;
        }

        private static boolean near(float[] a, float[] b) {
            for (int i = 0; i < a.length; i++) if (Math.abs(a[i] - b[i]) >= .01f) return false;
            return true;
        }

        @Override void confirm() {
            confirmed = Math.abs(dp.getInputGainByChannelIndex(0) - input) < .1f
                && Math.abs(dp.getPreEqBandByChannelIndex(0, PROBE).getGain() - eq[0][PROBE]) < .1f;
        }
    }

    /** Fallback. Android's own equalizer lowers the whole output as soon as one band
     * is raised, so the curve is sent as cuts only: same shape, no hidden extra drop. */
    private static final class Basic extends Engine {
        final Equalizer equalizer;
        final EqProjection projection;
        final short[] sent;

        Basic(int id) { this(id, new Equalizer(PRIORITY, id)); }

        private Basic(int id, Equalizer equalizer) {
            super(id, false, equalizer);
            this.equalizer = equalizer;
            try {
                int n = equalizer.getNumberOfBands();
                short[] range = equalizer.getBandLevelRange();
                if (n < 1 || n > 128 || range == null || range.length < 2 || range[0] >= range[1]) {
                    throw new UnsupportedOperationException();
                }
                int[] centers = new int[n];
                for (short i = 0; i < n; i++) {
                    centers[i] = Math.round(equalizer.getCenterFreq(i) / 1000f);   // millihertz
                    if (centers[i] < 1 || (i > 0 && centers[i] <= centers[i - 1])) throw new UnsupportedOperationException();
                }
                bands = n;
                sent = new short[n];
                java.util.Arrays.fill(sent, Short.MIN_VALUE);
                projection = new EqProjection(centers, range[0], range[1]);
            } catch (RuntimeException | LinkageError failure) {
                close();
                throw failure;
            }
        }

        @Override void write(Voicing.Plan plan, float[] curve) {
            short[] targets = projection.targets(curve);
            for (short i = 0; i < targets.length; i++) {
                if (sent[i] == targets[i]) continue;
                equalizer.setBandLevel(i, targets[i]);
                sent[i] = targets[i];
            }
        }

        @Override void confirm() {
            confirmed = Math.abs(equalizer.getBandLevel((short) 0) - sent[0]) <= 100;
        }
    }
}
