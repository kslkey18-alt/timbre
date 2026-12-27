package dev.timbre.sound;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;

/** The sounds a listener saved. Earlier versions kept them inside a web page, see bringOver(). */
final class Shelf {
    static final int FULL = 60;
    static final class Item {
        final String name;
        final float[] gains;
        final int stage, detail;
        Item(String name, float[] gains, int stage, int detail) {
            this.name = name;
            this.gains = gains;
            this.stage = stage;
            this.detail = detail;
        }
    }

    final List<Item> items = new ArrayList<>();
    private final SharedPreferences pref;

    Shelf(Context c) {
        pref = c.getSharedPreferences("shelf", 0);
        items.addAll(parse(pref.getString("saved", "[]")));
    }

    Item find(String name) {
        for (Item i : items) if (i.name.equals(name)) return i;
        return null;
    }

    boolean add(Item item) {
        items.add(0, item);
        if (store()) return true;
        items.remove(0);
        return false;
    }
    void remove(Item item) {
        items.remove(item);
        store();
    }

    private boolean store() {
        JSONArray all = new JSONArray();
        try {
            for (Item i : items) {
                JSONArray g = new JSONArray();
                for (float v : i.gains) g.put(v);
                all.put(new JSONArray().put(i.name).put("bookmark").put(g).put("").put(i.stage).put(i.detail));
            }
        } catch (JSONException impossible) { return false; }
        return pref.edit().putString("saved", all.toString()).commit();
    }

    /** name, icon, ten gains, note, stage, detail: the form that 1.x and 2.0 wrote. */
    static List<Item> parse(String text) {
        List<Item> r = new ArrayList<>();
        try {
            JSONArray all = new JSONArray(text == null || text.isEmpty() ? "[]" : text);
            for (int i = 0; i < all.length() && r.size() < FULL; i++) {
                JSONArray one = all.optJSONArray(i), g = one == null ? null : one.optJSONArray(2);
                String name = one == null ? "" : one.optString(0).trim();
                if (g == null || g.length() != 10 || name.isEmpty()) continue;
                if (name.length() > 20) name = name.substring(0, 20);
                float[] gains = new float[10];
                for (int b = 0; b < 10; b++) {
                    double v = g.optDouble(b, 0);
                    gains[b] = Double.isNaN(v) ? 0 : (float) Math.max(-12, Math.min(12, v));
                }
                r.add(new Item(name, gains, Math.max(0, Math.min(100, one.optInt(4))), Math.max(0, Math.min(100, one.optInt(5)))));
            }
        } catch (JSONException damaged) { return r; }
        return r;
    }

    /** Take in what an earlier version saved, once. Returns how many were new. */
    int merge(String text) {
        int added = 0;
        for (Item i : parse(text)) {
            if (items.size() >= FULL || find(i.name) != null || Presets.find(i.name) != null) continue;
            items.add(i);
            added++;
        }
        if (added > 0 && !store()) return 0;
        pref.edit().putBoolean("moved", true).apply();
        return added;
    }

    interface Moved { void moved(int count); }
    /** The page while it is open, so that it is neither collected early nor kept. */
    static WebView carrier;

    /**
     * Until 2.0 the screen was a web page, and saved sounds sat in its own storage. A web
     * view that is never shown opens that storage once under the same address. Nothing is
     * deleted there, and without an answer this simply runs again next time.
     */
    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    void bringOver(final Context c, final Moved done) {
        if (pref.getBoolean("moved", false)) return;
        if (!new File(c.getDataDir(), "app_webview").exists()) {
            pref.edit().putBoolean("moved", true).apply();
            return;
        }
        final WebView web;
        try {
            web = new WebView(c.getApplicationContext());
        } catch (RuntimeException unavailable) { return; }
        carrier = web;
        // The view never joins a window, so its own post() would wait for ever.
        final Handler main = new Handler(Looper.getMainLooper());
        final Runnable end = new Runnable() {
            @Override public void run() {
                if (carrier != web) return;
                carrier = null;
                web.removeJavascriptInterface("Timbre");
                web.destroy();
            }
        };
        main.postDelayed(end, 15000);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.addJavascriptInterface(new Object() {
            @JavascriptInterface public void saved(final String text) {
                main.post(new Runnable() {
                    @Override public void run() {
                        if (carrier != web) return;
                        int n = merge(text);
                        end.run();
                        done.moved(n);
                    }
                });
            }
        }, "Timbre");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                String page = "/index.html".equals(u.getPath()) ? "<script>Timbre.saved(localStorage.getItem('timbre.v1')||'[]')</script>" : "";
                return new WebResourceResponse("text/html", "UTF-8", new ByteArrayInputStream(page.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            }
        });
        web.loadUrl("https://appassets.androidplatform.net/index.html");
    }
}
