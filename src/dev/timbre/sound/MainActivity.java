package dev.timbre.sound;

import android.app.Activity;
import android.app.StatusBarManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.graphics.drawable.Icon;
import android.media.AudioManager;
import android.media.audiofx.AudioEffect;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.window.OnBackInvokedCallback;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Ties the screen to the sound service and to the system's own pages. */
public final class MainActivity extends Activity implements Deck.Host {
    private static final String NOTIFY = "android.permission.POST_NOTIFICATIONS";
    private static final long LOOK = 850;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Deck deck;
    private SoundService service;
    private boolean visible, bound;
    private String last = "";

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (!visible) return;
            if (service != null) {
                JSONObject state = service.snapshot();
                String text = state.toString();
                if (!last.equals(text)) {
                    last = text;
                    deck.receive(State.read(state));
                }
            }
            handler.postDelayed(this, LOOK);
        }
    };

    private void sync() {
        handler.removeCallbacks(refresh);
        if (visible) handler.post(refresh);
    }

    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder instance) {
            service = ((SoundService.Link) instance).service();
            sessionIntent(getIntent());
            last = "";
            sync();
        }
        @Override public void onServiceDisconnected(ComponentName name) {
            service = null;
            last = "";
        }
    };

    /** A player's own "equalizer" button lands here with its session. */
    private void sessionIntent(Intent i) {
        if (service == null || i == null || !AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL.equals(i.getAction())) return;
        int session = i.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1);
        String pkg = getCallingPackage();
        if (pkg == null) pkg = i.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME);
        if (session > 0) SoundService.forward(session, pkg == null ? "" : pkg, true);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        sessionIntent(i);
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        final Shelf shelf = new Shelf(this);
        deck = new Deck(this, shelf, this);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        else deck.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        deck.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets i) {
                if (Build.VERSION.SDK_INT >= 30) {
                    Insets b = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    deck.insets(b.left, b.top, b.right, b.bottom, i.getInsets(WindowInsets.Type.ime()).bottom);
                    return WindowInsets.CONSUMED;
                }
                deck.insets(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(), i.getSystemWindowInsetRight(),
                    i.getStableInsetBottom(), i.getSystemWindowInsetBottom());
                return i.consumeSystemWindowInsets();
            }
        });
        setContentView(deck);
        if (saved == null) deck.enter();
        if (Build.VERSION.SDK_INT >= 33) Back.register(this);
        bound = bindService(new Intent(this, SoundService.class), connection, BIND_AUTO_CREATE);
        // Opening a web view takes a moment, so let the screen arrive first.
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                shelf.bringOver(MainActivity.this, new Shelf.Moved() {
                    @Override public void moved(int count) { if (!isDestroyed()) deck.shelfChanged(count); }
                });
            }
        }, 1000);
    }

    // Classes that newer Android versions brought stay out of MainActivity itself.
    private static final class Back {
        static void register(final MainActivity a) {
            a.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0, new OnBackInvokedCallback() {
                @Override public void onBackInvoked() { a.goBack(); }
            });
        }
    }

    private static final class TileRequest {
        static void send(final MainActivity a) {
            a.getSystemService(StatusBarManager.class).requestAddTileService(new ComponentName(a, SoundTile.class),
                "声澜音效", Icon.createWithResource(a, R.drawable.wave), a.getMainExecutor(), new Consumer<Integer>() {
                    @Override public void accept(Integer result) {
                        if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) a.deck.say("已添加到快捷面板");
                        else if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) a.deck.say("快捷面板里已经有了");
                        else a.deck.say("也可以在快捷面板里点编辑，手动添加");
                    }
                });
        }
    }

    private void goBack() { if (!deck.back()) moveTaskToBack(true); }
    @Override public void onBackPressed() { goBack(); }

    @Override protected void onStart() {
        super.onStart();
        visible = true;
        deck.live(true);
        last = "";
        sync();
    }

    @Override protected void onStop() {
        visible = false;
        handler.removeCallbacks(refresh);
        // A finger lifted outside the app must not leave the comparison on.
        deck.live(false);
        super.onStop();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (bound) unbindService(connection);
        super.onDestroy();
    }

    private void askNotifications() {
        if (Build.VERSION.SDK_INT < 33 || checkSelfPermission(NOTIFY) == PackageManager.PERMISSION_GRANTED) return;
        SharedPreferences ui = getSharedPreferences("ui", 0);
        if (ui.getBoolean("asked", false)) return;
        ui.edit().putBoolean("asked", true).apply();
        requestPermissions(new String[]{NOTIFY}, 5);
    }

    // ---- What the screen asks for ----

    @Override public void send(String action, Object value) {
        try {
            tell(action, new JSONObject().put("value", value));
        } catch (JSONException impossible) { return; }
        if ("global".equals(action) && Boolean.TRUE.equals(value)) askNotifications();
    }
    @Override public void sound(String name, float[] gains, int stage, int detail) {
        try {
            JSONArray g = new JSONArray();
            for (float v : gains) g.put(v);
            tell("settings", new JSONObject().put("gains", g).put("preset", name).put("stage", stage).put("detail", detail));
        } catch (JSONException impossible) { return; }
    }
    private void tell(String action, JSONObject data) {
        if (service == null) {
            if (visible) deck.say("音频服务正在启动，请稍候再试");
            return;
        }
        service.command(action, data);
        last = "";
        sync();
    }

    @Override public void system(String what) {
        try {
            switch (what) {
                case "tile":
                    if (Build.VERSION.SDK_INT >= 33) TileRequest.send(this);
                    else deck.say("下拉快捷面板，点编辑，把声澜音效拖进去");
                    return;
                case "soundSettings": startActivity(new Intent(Settings.ACTION_SOUND_SETTINGS)); return;
                case "btSettings": startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); return;
                case "appSettings":
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
                    return;
                default:
                    startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
            }
        } catch (ActivityNotFoundException e) {
            deck.say("请在系统设置里手动打开这一项");
        }
    }

    @Override public String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException impossible) { return ""; }
    }
}
