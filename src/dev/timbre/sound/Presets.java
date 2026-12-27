package dev.timbre.sound;

import java.util.Arrays;

/**
 * Built-in sounds, as small broad moves around the original.
 *
 * What the numbers lean on:
 *  - Olive, Acoustics Today 2022: bass level is what divides listeners most. 64 % like
 *    a well-tuned headphone as it is, 15 % want 4 to 6 dB more bass, 21 % want 2 dB less.
 *    So most sounds leave the bass near the original and one gives the 4 to 6 dB.
 *  - The same work: ratings drop as a response strays from the target, unevenly most of
 *    all. So no sound but the one for speech moves more than about 5 dB anywhere.
 *  - ISO 226 for the loudness contour, see Voicing.
 * The exact values are the author's choice, checked on Android's own effect code.
 */
final class Presets {
    static final class Sound {
        final String name, hint;
        final int stage, detail;
        private final float[] ears, speaker;
        Sound(String name, String hint, int stage, int detail, float[] ears, float[] speaker) {
            this.name = name;
            this.hint = hint;
            this.stage = stage;
            this.detail = detail;
            this.ears = ears;
            this.speaker = speaker;
        }
        /** The ten gains for earphones, or those for a phone's own speakers. */
        float[] gains(boolean onSpeaker) { return onSpeaker ? speaker : ears; }
    }

    /** Raise this when the table changes, so that untouched sounds follow it. */
    static final int TABLE = 3;
    static final String FLAT = "平直", CUSTOM = "自定义";
    // Per sound: earphones, then speaker. Below 150 Hz a phone speaker stays silent, so
    // there the weight sits an octave or two higher.
    static final Sound[] ALL = {
        new Sound("通透", "人声留在原位，去掉一点浑，歌词和高音更清楚", 0, 0,
            db(.5, 1, 0, -1, 0, 0, 1, 1.5, 1, 2), db(0, 0, 0, 0, 0, 0, 0, .5, 1, 1.5)),
        new Sound("人声", "歌手往前站，嗓音更厚更近，伴奏稍稍退后", 0, 0,
            db(-2, -1.5, -.5, .5, 1, 1.5, 2.5, 1.5, -.5, -1), db(0, 0, -1, 1, 1.5, 1.5, 1, 0, -1, -1)),
        new Sound("宽阔", "低音铺底，高音散开，歌手留在中间", 100, 0,
            db(3, 3, 1.5, -.5, -1, -1, -1, 0, 2.5, 4), db(0, 0, 2, 1.5, -.5, -1, -1, 0, 2, 3)),
        new Sound("低音", "鼓和贝斯更有分量，人声不让位", 0, 0,
            db(5.5, 6, 4.5, .5, -.5, 0, 0, .5, .8, .8), db(0, 0, 4, 3.5, 1.5, 0, 0, 0, 0, 0)),
        new Sound("空气感", "镲片、弦乐和气声更亮更开", 40, 0,
            db(0, 0, -.5, -1, -.5, 0, 0, 1, 3.2, 4.5), db(0, 0, 0, -.5, -1, -.5, 0, 1.5, 3.5, 5)),
        new Sound("温暖", "厚实柔和不刺耳，适合久听", 0, 0,
            db(1.5, 2.2, 2.2, 1.8, .8, 0, -.5, -1.5, -2.5, -3), db(0, 0, 1.5, 2, 1.5, .5, -1, -2.5, -3, -3)),
        new Sound("对白", "压住轰鸣，抬起小声说话，适合视频和播客", 0, 60,
            db(-9, -7, -3.5, -.5, .5, 1.5, 2.5, 2, -.5, -3), db(-6, -6, -4, 0, 1, 2, 2, 1, -1.5, -2.5)),
        new Sound(FLAT, "释放音效引擎，听系统原本的声音", 0, 0, new float[10], new float[10])
    };

    private static float[] db(double... v) {
        float[] r = new float[v.length];
        for (int i = 0; i < v.length; i++) r[i] = (float) v[i];
        return r;
    }

    private Presets() {}

    static Sound find(String name) {
        for (Sound s : ALL) if (s.name.equals(name)) return s;
        return null;
    }

    /** The replacement for an untouched built-in of an earlier version. Null leaves the user's own sound alone. */
    static Sound successor(String label, float[] db, int stage, int detail) {
        float[] old = v2(label);
        if (old != null && old[10] == stage && old[11] == detail && Arrays.equals(Arrays.copyOf(old, 10), db)) return find(label);
        return stage == 0 && detail == 0 ? v1(label, db) : null;
    }

    /** Version 2.0: ten gains, stage, detail. */
    private static float[] v2(String label) {
        switch (label) {
            case "通透": return db(-1, -.5, -1.5, -4, -3, .5, 3, 4, 2.5, 1.5, 60, 15);
            case "人声": return db(-6, -4.5, -1.5, 1.5, .5, 2.5, 4, 1.5, -2, -3, 10, 55);
            case "宽阔": return db(3.5, 3.5, 1.5, -1.5, -2, -.5, 0, 1, 3, 4.5, 90, 10);
            case "低音": return db(6, 7, 4, -1, -2, 0, 1.5, 1.5, 1, .5, 30, 0);
            case "空气感": return db(-2, -2, -2, -1.5, -.5, 0, -1, .5, 4.5, 6.5, 65, 10);
            case "温暖": return db(2, 3, 3.5, 2.5, 1, 0, -1, -2, -2.5, -2.5, 35, 25);
            case "对白": return db(-11, -9, -5, -1, 1, 3, 4.5, 3.5, -1.5, -5, 0, 100);
            default: return null;
        }
    }

    private static Sound v1(String label, float[] db) {
        float[] old;
        String now;
        switch (label) {
            case "通透外放": old = new float[]{0, 0, -.5f, -1.5f, -1, .5f, 1.5f, 1.5f, 1, .5f}; now = "通透"; break;
            case "自然": old = new float[]{0, 0, 0, -.5f, -.5f, 0, .5f, .5f, .5f, 0}; now = "通透"; break;
            case "空气感": old = new float[]{0, 0, 0, -1, -.5f, 0, .5f, 1.5f, 2, 1.5f}; now = "空气感"; break;
            case "弹性低音": old = new float[]{1, 1.5f, 1, -.5f, -1, 0, 1, 1, .5f, .5f}; now = "低音"; break;
            case "对白": old = new float[]{-1, -1.5f, -1, -1, 0, 1, 2, 2, 1, 0}; now = "对白"; break;
            case "清晰外放": old = new float[]{-4, -2, 1.5f, 2.5f, 0, -1, 1, 2.5f, 1.5f, 0}; now = "通透"; break;
            case "清澈": old = new float[]{3, 3, 1.5f, -.5f, -1.5f, 0, 2, 3, 1.5f, 2.5f}; now = "通透"; break;
            case "重低音": old = new float[]{4, 5, 4, 1, 0, -1, 0, 1, 1, 0}; now = "低音"; break;
            case "影院": old = new float[]{2, 3, 2, 0, -2, 0, 2, 3, 2, 1}; now = "宽阔"; break;
            case "柔和": old = new float[]{0, 1.5f, 2, 1, 0, .5f, -1, -2, -3, -2}; now = "温暖"; break;
            case "人声":
                if (Arrays.equals(db, new float[]{-2.5f, -1, -.5f, -1, 1, 2, 3, 2, 0, -.5f})) return find("人声");
                old = new float[]{0, 0, -.5f, -1, -.5f, 1.5f, 2, 1, .5f, 0}; now = "人声"; break;
            default: return null;
        }
        return Arrays.equals(old, db) ? find(now) : null;
    }
}
