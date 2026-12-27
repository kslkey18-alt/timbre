package dev.timbre.sound;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** One look at the service, in plain fields for the screens. */
final class State {
    boolean global, compat, headroom, contour = true, profiles = true, probing, comparing, notifications = true, ownContour, confirmed;
    int strength = 100, stage, detail, bands, count;
    float[] gains = new float[10];
    String preset = "通透", route = "手机扬声器", kind = "speaker", product = "", fit = "none", fitName = "", fitChoice = "auto",
        mode = "off", reason = "", engine = "", notice = "";
    final List<String> packages = new ArrayList<>();

    static State read(JSONObject o) {
        State s = new State();
        s.global = o.optBoolean("global");
        s.compat = o.optBoolean("compat");
        s.headroom = o.optBoolean("headroom");
        s.contour = o.optBoolean("contour", true);
        s.profiles = o.optBoolean("profiles", true);
        s.probing = o.optBoolean("probing");
        s.comparing = o.optBoolean("comparing");
        s.notifications = o.optBoolean("notifications", true);
        s.ownContour = o.optBoolean("ownContour");
        s.strength = o.optInt("strength", 100);
        s.stage = o.optInt("stage");
        s.detail = o.optInt("detail");
        s.preset = o.optString("preset", s.preset);
        s.route = o.optString("route", s.route);
        s.kind = o.optString("kind", s.kind);
        s.product = o.optString("product");
        s.fit = o.optString("fit", "none");
        s.fitName = o.optString("fitName");
        s.fitChoice = o.optString("fitChoice", "auto");
        s.notice = o.optString("notice");
        JSONArray g = o.optJSONArray("gains");
        for (int i = 0; g != null && i < 10; i++) s.gains[i] = (float) g.optDouble(i, 0);
        JSONObject fx = o.optJSONObject("fx");
        if (fx != null) {
            s.mode = fx.optString("mode", "off");
            s.reason = fx.optString("reason");
            s.engine = fx.optString("name");
            s.bands = fx.optInt("bands");
            s.count = fx.optInt("count");
            s.confirmed = fx.optBoolean("confirmed");
            JSONArray p = fx.optJSONArray("packages");
            for (int i = 0; p != null && i < p.length(); i++) s.packages.add(p.optString(i));
        }
        return s;
    }

    boolean speaker() { return "speaker".equals(kind); }
    boolean connected() { return "mix".equals(mode) || "session".equals(mode) || "basic".equals(mode); }
    boolean waiting() { return global && ("waiting".equals(mode) || "unavailable".equals(mode)); }
    /** What the listener would call the thing they hear through. */
    String device() { return "buds4pro".equals(fit) ? "Galaxy Buds4 Pro" : product.isEmpty() ? route : product; }

    /** Under the switch: short. */
    String word() {
        if (!global) return "已关闭";
        if (connected()) return "已开启";
        return "neutral".equals(mode) ? "系统原声" : "等待接入";
    }

    int icon() {
        switch (kind) {
            case "bluetooth": return R.drawable.i_bluetooth;
            case "headphone": return R.drawable.i_headphone;
            case "usb": return R.drawable.i_usb;
            default: return R.drawable.i_speaker;
        }
    }
}
