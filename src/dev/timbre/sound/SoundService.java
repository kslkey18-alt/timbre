package dev.timbre.sound;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.audiofx.AudioEffect;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.Arrays;
import java.util.List;

/** Keeps the system-wide effect alive and remembers a sound for each kind of output. */
public final class SoundService extends Service {
    private static SoundService current;

    static boolean isOn() { return current != null && current.global; }

    /** Returns false when there is no running service to switch off. */
    static boolean switchOff() {
        if (current == null) return false;
        current.setGlobal(false);
        return true;
    }

    static void forward(int id, String pkg, boolean open) {
        if (current == null) return;
        current.fx.session(id, pkg, open);
        current.kick();
    }

    final class Link extends Binder {
        SoundService service() { return SoundService.this; }
    }

    private static final int NID = 44, N = Voicing.HZ.length;
    private static final String CHANNEL = "equalizer";
    private static final long HEARTBEAT = 3000, ROUTE_POLL = 2800, PROBE_MS = 3500, COMPARE_MS = 60000;
    /** Unmistakable: the music shrinks to a telephone line. */
    private static final float[] TELEPHONE = {-40, -40, -30, -15, 0, 3, 0, -20, -40, -40};

    private final Link link = new Link();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final float[] gains = new float[N];
    private int strength = 100, stage, detail;
    private static final String VOLUME = "android.media.VOLUME_CHANGED_ACTION";
    private String preset, product = "", route = "手机扬声器", kind = "speaker", notice = "", lastNote = "";
    private int deviceType = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER;
    private Voicing.Output output = Voicing.Output.FULL;
    private float loudness;
    private boolean global, compat, headroom, contour, profiles, foreground, routeReported;
    private boolean flat = true, probing, comparing;
    private long routeCheck;
    private SystemFx fx;
    private SharedPreferences pref;
    private AudioManager audio;
    private NotificationManager nm;
    private boolean receiverRegistered, deviceRegistered;
    private final SessionReceiver sessions = new SessionReceiver();

    private final Runnable reroute = new Runnable() {
        @Override public void run() {
            findRoute();
            if (global) fx.retry();
            kick();
        }
    };
    private final Runnable endProbe = new Runnable() {
        @Override public void run() { probing = false; process(); }
    };
    private final Runnable endCompare = new Runnable() {
        @Override public void run() { comparing = false; process(); }
    };
    private final Runnable volumeMoved = new Runnable() {
        @Override public void run() {
            Voicing.Output now = readOutput();
            if (Math.abs(now.room - output.room) < .3f && Math.abs(now.quiet - output.quiet) < .3f) return;
            process();
        }
    };
    /** The volume slider changes what the engine receives, see Voicing.Output. */
    private final BroadcastReceiver volume = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!global) return;
            main.removeCallbacks(volumeMoved);
            main.postDelayed(volumeMoved, 90);
        }
    };
    private final AudioDeviceCallback devices = new AudioDeviceCallback() {
        private void updated() {
            main.removeCallbacks(reroute);
            main.postDelayed(reroute, 550);
        }
        @Override public void onAudioDevicesAdded(AudioDeviceInfo[] d) { updated(); }
        @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] d) { updated(); }
    };

    @Override public void onCreate() {
        super.onCreate();
        pref = getSharedPreferences("sound", 0);
        // A new engine must never switch itself on after an update.
        if (!pref.getBoolean("tuning3", false)) {
            pref.edit().putBoolean("tuning3", true).putBoolean("global", false).apply();
        }
        profiles = pref.getBoolean("profiles", true);
        compat = pref.getBoolean("compat", false);
        headroom = pref.getBoolean("headroom", false);
        contour = pref.getBoolean("contour", true);
        audio = getSystemService(AudioManager.class);
        nm = getSystemService(NotificationManager.class);
        NotificationChannel nc = new NotificationChannel(CHANNEL, "全局音效", NotificationManager.IMPORTANCE_LOW);
        nc.setShowBadge(false);
        nc.setSound(null, null);
        nm.createNotificationChannel(nc);
        fx = new SystemFx(this);
        fx.setSessionOnly(compat);
        current = this;
        IntentFilter filter = new IntentFilter(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION);
        filter.addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(sessions, filter, RECEIVER_EXPORTED);
        else registerReceiver(sessions, filter);
        // Sent by the system only. Where a vendor leaves it out, the heartbeat catches up.
        IntentFilter slider = new IntentFilter(VOLUME);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(volume, slider, RECEIVER_EXPORTED);
        else registerReceiver(volume, slider);
        receiverRegistered = true;
        try {
            audio.registerAudioDeviceCallback(devices, main);
            deviceRegistered = true;
        } catch (RuntimeException ignored) {}
        findRoute();
        load();
        if (pref.getBoolean("global", false)) setGlobal(true);
    }

    @Override public IBinder onBind(Intent intent) { return link; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if ("enable".equals(action)) setGlobal(true);
        else if ("disable".equals(action)) setGlobal(false);
        maintain();     // startForegroundService() allows only a few seconds
        kick();
        return global ? START_STICKY : START_NOT_STICKY;
    }

    // ---- Settings ----

    private String key(String name) { return (profiles ? kind : "all") + "." + name; }

    private boolean onSpeaker() { return "speaker".equals(kind); }

    private void load() {
        Presets.Sound start = Presets.ALL[0];
        strength = bounded(pref.getInt(key("strength"), 100), MAX_STRENGTH);
        if (!pref.contains(key("preset"))) {
            use(start);
        } else {
            preset = pref.getString(key("preset"), start.name);
            for (int i = 0; i < N; i++) gains[i] = pref.getFloat(key("b" + i), 0);
            stage = bounded(pref.getInt(key("stage"), 0), 100);
            detail = bounded(pref.getInt(key("detail"), 0), 100);
            if (pref.getInt(key("table"), 0) < Presets.TABLE) {
                // Untouched built-ins of an earlier version follow the new table, own curves stay.
                Presets.Sound next = Presets.successor(preset, gains, stage, detail);
                if (next != null) use(next);
                save();
            }
            refit();
        }
        process();
    }

    private void use(Presets.Sound s) {
        preset = s.name;
        stage = s.stage;
        detail = s.detail;
        System.arraycopy(s.gains(onSpeaker()), 0, gains, 0, N);
    }

    /** One slot can serve earphones and speaker. An untouched built-in then changes shape with the output. */
    private void refit() {
        Presets.Sound s = Presets.find(preset);
        if (s != null && s.stage == stage && s.detail == detail && Arrays.equals(gains, s.gains(!onSpeaker()))) use(s);
    }

    private void save() {
        SharedPreferences.Editor e = pref.edit().putString(key("preset"), preset)
            .putInt(key("strength"), strength).putInt(key("stage"), stage).putInt(key("detail"), detail).putInt(key("table"), Presets.TABLE);
        for (int i = 0; i < N; i++) e.putFloat(key("b" + i), gains[i]);
        e.apply();
    }

    /** The correction for what is playing now, or none. */
    private Fit fit() {
        String choice = pref.getString("fit." + kind, "auto");
        if ("none".equals(choice)) return Fit.NONE;
        if (onSpeaker()) return Fit.speaker(Build.MODEL);
        if (!"bluetooth".equals(kind)) return Fit.NONE;
        // Buds that were renamed can't be recognised, so the choice can be made by hand.
        return Fit.BUDS4_PRO.id.equals(choice) ? Fit.BUDS4_PRO : Fit.earphones(product);
    }

    private Voicing.Output readOutput() {
        float down = 0;
        try {
            int now = audio.getStreamVolume(AudioManager.STREAM_MUSIC), max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            if (!audio.isVolumeFixed() && now < max) {
                down = now <= 0 ? 60 : audio.getStreamVolumeDb(AudioManager.STREAM_MUSIC, max, deviceType)
                    - audio.getStreamVolumeDb(AudioManager.STREAM_MUSIC, now, deviceType);
                if (Float.isNaN(down)) down = 0;
            }
        } catch (RuntimeException ignored) {}
        // Android turns these down in software before the engine. A Bluetooth headset
        // turns itself down, so the engine still gets full scale there.
        boolean software = onSpeaker() || "headphone".equals(kind)
            || deviceType == AudioDeviceInfo.TYPE_USB_HEADSET || deviceType == AudioDeviceInfo.TYPE_USB_DEVICE;
        return new Voicing.Output(fit(), onSpeaker(), software ? down : 0, contour ? down : 0);
    }

    /** Recalculate and hand over. A flat result releases the engine altogether. */
    private void process() {
        float[] curve = new float[N];
        output = readOutput();
        Voicing.Plan plan = Voicing.plan(gains, strength, stage, detail, output);
        for (int i = 0; i < N; i++) curve[i] = plan.flat ? 0 : gains[i] * strength / 100 + output.fit.at(Voicing.HZ[i]) * Math.min(1, strength / 100f);
        flat = plan.flat;
        loudness = plan.loudness;
        if (probing) {
            curve = TELEPHONE;
            plan = Voicing.plan(TELEPHONE, 100, 0, 0, Voicing.Output.FULL);
            plan.input = Math.min(0, plan.input);
        } else if (comparing) {
            Arrays.fill(curve, 0);
            // Same loudness as the preset, as far as there is room for it.
            plan = Voicing.neutral(Math.min(loudness, output.room));
        }
        if (headroom) plan.input -= 3;
        fx.apply(plan, curve);
        fx.setEnabled(global && (probing || !flat));
    }

    private void setGlobal(boolean on) {
        global = on;
        if (!on) {
            main.removeCallbacks(endProbe);
            main.removeCallbacks(endCompare);
            probing = comparing = false;
        }
        pref.edit().putBoolean("global", on).apply();
        process();
        kick();
    }

    void command(String action, JSONObject data) {
        switch (action) {
            case "global": setGlobal(data.optBoolean("value")); break;
            case "settings": settings(data); break;
            case "choose":
                Presets.Sound chosen = Presets.find(data.optString("value"));
                if (chosen == null) break;
                use(chosen);
                save();
                process();
                kick();
                break;
            case "strength": strength = bounded(data.optInt("value", strength), MAX_STRENGTH); save(); process(); kick(); break;
            case "stage": stage = bounded(data.optInt("value", stage), 100); save(); process(); kick(); break;
            case "detail": detail = bounded(data.optInt("value", detail), 100); save(); process(); kick(); break;
            case "headroom":
                headroom = data.optBoolean("value");
                pref.edit().putBoolean("headroom", headroom).apply();
                process();
                break;
            case "contour":
                contour = data.optBoolean("value");
                pref.edit().putBoolean("contour", contour).apply();
                process();
                break;
            case "fit":
                String choice = data.optString("value");
                if (!"auto".equals(choice) && !"none".equals(choice) && !Fit.BUDS4_PRO.id.equals(choice)) break;
                pref.edit().putString("fit." + kind, choice).apply();
                process();
                break;
            case "profiles":
                profiles = data.optBoolean("value");
                pref.edit().putBoolean("profiles", profiles).apply();
                // Keep what is playing now when the new slot is still empty.
                if (!pref.contains(key("preset"))) save();
                load();
                kick();
                break;
            case "compat":
                compat = data.optBoolean("value");
                pref.edit().putBoolean("compat", compat).apply();
                fx.setSessionOnly(compat);
                kick();
                break;
            case "retry": findRoute(); fx.retry(); kick(); break;
            case "compare":
                main.removeCallbacks(endCompare);
                comparing = global && data.optBoolean("value");
                if (comparing) main.postDelayed(endCompare, COMPARE_MS);
                process();
                break;
            case "probe":
                if (!global) break;
                main.removeCallbacks(endProbe);
                probing = true;
                process();
                main.postDelayed(endProbe, PROBE_MS);
                break;
            default: break;
        }
    }

    private void settings(JSONObject data) {
        JSONArray values = data.optJSONArray("gains");
        if (values == null || values.length() != N) return;
        for (int i = 0; i < N; i++) {
            double v = values.optDouble(i, 0);
            gains[i] = Double.isNaN(v) || Double.isInfinite(v) ? 0 : (float) Math.max(-12, Math.min(12, v));
        }
        stage = bounded(data.optInt("stage", stage), 100);
        detail = bounded(data.optInt("detail", detail), 100);
        preset = data.optString("preset", Presets.CUSTOM).trim();
        if (preset.length() > 20) preset = preset.substring(0, 20);
        save();
        process();
        kick();
    }

    static final int MAX_STRENGTH = 150;
    private static int bounded(int percent, int max) { return Math.max(0, Math.min(max, percent)); }

    // ---- Output device ----

    private void findRoute() {
        String old = kind, oldProduct = product;
        int oldType = deviceType;
        route = "手机扬声器";
        kind = "speaker";
        product = "";
        deviceType = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER;
        int rank = 0;
        routeReported = false;
        try {
            // Where media really goes. A connected headset may not be the one in use.
            List<AudioDeviceInfo> candidates = null;
            if (Build.VERSION.SDK_INT >= 33) try {
                candidates = audio.getAudioDevicesForAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
                routeReported = candidates != null && !candidates.isEmpty();
            } catch (RuntimeException | LinkageError ignored) {}
            if (!routeReported) candidates = Arrays.asList(audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS));
            for (AudioDeviceInfo d : candidates) {
                int p = 0;
                String name = "", icon = "headphone";
                switch (d.getType()) {
                    case AudioDeviceInfo.TYPE_USB_DEVICE:
                    case AudioDeviceInfo.TYPE_USB_HEADSET:
                    case AudioDeviceInfo.TYPE_USB_ACCESSORY: p = 6; name = "USB 音频"; icon = "usb"; break;
                    case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
                    case AudioDeviceInfo.TYPE_WIRED_HEADSET: p = 5; name = "有线耳机"; break;
                    case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
                    case AudioDeviceInfo.TYPE_BLE_HEADSET:
                    case AudioDeviceInfo.TYPE_BLE_SPEAKER:
                    case AudioDeviceInfo.TYPE_BLE_BROADCAST:
                    case AudioDeviceInfo.TYPE_HEARING_AID: p = 4; name = "蓝牙音频"; icon = "bluetooth"; break;
                    case AudioDeviceInfo.TYPE_HDMI:
                    case AudioDeviceInfo.TYPE_HDMI_ARC:
                    case AudioDeviceInfo.TYPE_HDMI_EARC: p = 3; name = "HDMI"; icon = "usb"; break;
                    case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER:
                    case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE: p = 1; name = route; icon = "speaker"; break;
                    default: if (routeReported) { p = 2; name = "其他输出"; icon = "usb"; }
                }
                if (p > rank) {
                    rank = p;
                    route = name;
                    kind = icon;
                    deviceType = d.getType();
                    CharSequence label = d.getProductName();
                    product = "bluetooth".equals(icon) && label != null ? label.toString().trim() : "";
                }
            }
        } catch (RuntimeException ignored) {}
        if (!old.equals(kind)) {
            if (profiles) {
                load();
            } else {
                refit();
                process();
            }
        } else if (oldType != deviceType || !oldProduct.equals(product)) {
            process();      // other earphones on the same slot
        }
    }

    private void checkRoute() {
        long now = SystemClock.elapsedRealtime();
        if (Build.VERSION.SDK_INT < 33 || now - routeCheck < ROUTE_POLL) return;
        routeCheck = now;
        String old = kind;
        findRoute();
        if (!old.equals(kind) && global) fx.retry();
    }

    // ---- Foreground state ----

    private void kick() {
        main.removeCallbacks(heart);
        main.post(heart);
    }

    private final Runnable heart = new Runnable() {
        @Override public void run() {
            maintain();
            if (foreground) main.postDelayed(this, HEARTBEAT);
        }
    };

    private void maintain() {
        if (!global) {
            if (foreground) {
                stopForeground(STOP_FOREGROUND_REMOVE);
                foreground = false;
                lastNote = "";
            }
            stopSelf();
            return;
        }
        checkRoute();
        volumeMoved.run();
        fx.tick();
        String line = describe(fx.status().optString("mode")) + "  ·  " + preset;
        if (foreground && line.equals(lastNote)) return;
        try {
            Notification n = notification(line);
            if (foreground) {
                nm.notify(NID, n);
            } else {
                startService(new Intent(this, SoundService.class).setAction("keep"));
                if (Build.VERSION.SDK_INT >= 34) startForeground(NID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
                else startForeground(NID, n);
                foreground = true;
            }
            lastNote = line;
        } catch (RuntimeException denied) {
            if (foreground) return;
            // Keep the user's choice stored, so opening the app switches it on again.
            global = false;
            process();
            notice = "系统暂时不让声澜在后台运行，请重新打开全局音效";
            stopSelf();
        }
    }

    private String describe(String mode) {
        if (flat) return "系统原声";
        switch (mode) {
            case "mix": return "总输出已连接";
            case "session": return "播放器已接入";
            case "basic": return "基础均衡";
            case "waiting": return "等待播放器";
            default: return "暂未连接";
        }
    }

    private Notification notification(String line) {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent open = PendingIntent.getActivity(this, 0,
            new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), flags);
        PendingIntent off = PendingIntent.getService(this, 2,
            new Intent(this, SoundService.class).setAction("disable"), flags);
        return new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.wave)
            .setContentTitle("声澜 · 全局音效").setContentText(line).setColor(0xff92d244)
            .setOngoing(true).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_SERVICE).setContentIntent(open)
            .addAction(new Notification.Action.Builder(null, "关闭全局音效", off).build())
            .build();
    }

    JSONObject snapshot() {
        checkRoute();
        JSONObject o = new JSONObject();
        try {
            JSONObject status = fx.status();
            if (global && flat && !probing) status.put("mode", "neutral");
            JSONArray curve = new JSONArray();
            for (float g : gains) curve.put(g);
            o.put("fx", status).put("global", global).put("compat", compat).put("headroom", headroom)
                .put("contour", contour).put("profiles", profiles).put("routeReported", routeReported)
                .put("probing", probing).put("comparing", comparing)
                .put("strength", strength).put("stage", stage).put("detail", detail)
                .put("fit", output.fit.id).put("fitName", output.fit.name).put("fitChoice", pref.getString("fit." + kind, "auto"))
                .put("ownContour", output.fit.ownContour).put("flat", flat).put("product", product)
                .put("gains", curve).put("preset", preset).put("route", route).put("kind", kind)
                .put("notifications", nm.areNotificationsEnabled()).put("version", Build.VERSION.SDK_INT);
            if (!notice.isEmpty()) {
                o.put("notice", notice);
                notice = "";
            }
        } catch (JSONException ignored) {}
        return o;
    }

    @Override public void onDestroy() {
        current = null;
        main.removeCallbacksAndMessages(null);
        if (receiverRegistered) {
            unregisterReceiver(sessions);
            unregisterReceiver(volume);
        }
        if (deviceRegistered) audio.unregisterAudioDeviceCallback(devices);
        fx.release();
        super.onDestroy();
    }
}
