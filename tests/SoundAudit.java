package dev.timbre.sound;

import java.util.Arrays;

/** Plain Java checks of the sound tables and the maths. */
public class SoundAudit {
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    static double lin(double db) { return Math.pow(10, db / 20); }

    static final Fit[] FITS = {Fit.NONE, Fit.BUDS4_PRO, Fit.S26_ULTRA, Fit.PHONE};
    static boolean speaker(Fit f) { return f == Fit.S26_ULTRA || f == Fit.PHONE; }

    /** Loudness of the voice band after a plan, dB against the original, as the device plays it. */
    static double voice(Voicing.Plan p, Fit fit) {
        double before = 0, after = 0;
        for (int b = 0; b < Voicing.BANDS; b++) {
            float hz = Voicing.center(b);
            if (hz <= 300 || hz >= 3400) continue;
            double lo = Voicing.EDGES[b - 1], hi = Voicing.EDGES[b];
            float music = Voicing.at(new float[]{-9, 0, 0, -1, -3, -5, -7.5f, -11, -16, -24}, hz);
            double e = Math.pow(10, (music + fit.heard(hz)) / 10) * Math.log(hi / lo);
            before += e;
            after += e * Math.pow(10, (p.tone[b] + p.input) / 10);
        }
        return 10 * Math.log10(after / before);
    }

    static void plans() {
        for (Fit fit : FITS) for (float room : new float[]{0, 10, 25}) for (Presets.Sound s : Presets.ALL) for (int strength : new int[]{0, 35, 100, 150}) {
            Voicing.Plan p = Voicing.plan(s.gains(speaker(fit)), strength, s.stage, s.detail, new Voicing.Output(fit, speaker(fit), room, room));
            String who = s.name + " " + strength + "% on " + fit.id + " room " + room;
            check(p.flat == (s.name.equals(Presets.FLAT) || strength == 0), "flat " + who);
            if (p.flat) {
                for (int b = 0; b < Voicing.BANDS; b++) check(p.eq[0][b] == 0 && p.eq[1][b] == 0, "flat is the original " + who);
                continue;
            }
            check(voice(p, fit) > -.85, "the singer is never pushed back: " + who + " " + voice(p, fit));
            check(p.loudness > -.85, "never quieter: " + who + " " + p.loudness);
            for (int b = 0; b < Voicing.BANDS; b++) {
                double l = lin(p.eq[0][b]), r = lin(p.eq[1][b]), t = lin(p.tone[b]);
                check(Math.abs(l + r - 2 * t) < 1e-4, "mono sum " + who);
                if (Voicing.EDGES[b] <= Voicing.STAGE_FROM || speaker(fit)) check(p.eq[0][b] == p.eq[1][b], "the centre stays whole " + who);
                check(Math.abs(p.eq[0][b]) < 24 && Math.abs(p.eq[1][b]) < 24, "gain range " + who);
            }
            float lift = (p.tone[0] + p.tone[2]) / 2 + p.input, most = -Voicing.reduction(0, p.threshold[0], p.ratio[0], p.knee);
            check(lift <= 0 ? p.ratio[0] == 1 : most < lift * 2.3f, "the bass guard gives back a lift, no more: " + who);
            for (int b = 1; b < Voicing.COMP_BANDS; b++) check(p.ratio[b] >= 1 && p.ratio[b] <= 2 && p.makeup[b] >= 0 && p.makeup[b] < 6, "density " + who);
        }
        for (int b = 1; b < Voicing.BANDS; b++) check(Voicing.EDGES[b] > Voicing.EDGES[b - 1], "edges");
        check(Voicing.TOP < 44100 / 2f && Voicing.BANDS <= 128, "engine limits");
        Voicing.Plan zero = Voicing.neutral(0);
        check(zero.flat && zero.input == 0, "comparison is unity gain");
        for (int b = 0; b < Voicing.COMP_BANDS; b++) check(zero.ratio[b] == 1 && zero.makeup[b] == 0, "comparison is transparent");
    }

    static void devices() {
        check(Fit.earphones("Galaxy Buds4 Pro (3A7C)") == Fit.BUDS4_PRO && Fit.earphones("GALAXY BUDS4PRO LE") == Fit.BUDS4_PRO, "the buds are known by name");
        for (String other : new String[]{"Galaxy Buds3 Pro", "Galaxy Buds4", "WH-1000XM6", "", null}) check(Fit.earphones(other) == Fit.NONE, "no fit for " + other);
        check(Fit.speaker("SM-S9480") == Fit.S26_ULTRA && Fit.speaker("SM-S948B") == Fit.S26_ULTRA && Fit.speaker("SM-S9420") == Fit.PHONE && Fit.speaker(null) == Fit.PHONE, "speakers");
        for (Fit f : FITS) for (float hz = 20; hz < 20000; hz *= 1.05f) check(Math.abs(f.at(hz)) <= 6, "small moves");
        // Full volume leaves a small speaker no stroke for a lift.
        float[] g = Presets.find("低音").gains(true);
        Voicing.Plan full = Voicing.plan(g, 100, 0, 0, new Voicing.Output(Fit.S26_ULTRA, true, 0, 0)), half = Voicing.plan(g, 100, 0, 0, new Voicing.Output(Fit.S26_ULTRA, true, 20, 20));
        check(full.tone[4] < half.tone[4] * .5f, "lifts follow the volume");
    }

    static void distances(boolean speaker) {
        double least = 99;
        String pair = "";
        Voicing.Output o = new Voicing.Output(speaker ? Fit.S26_ULTRA : Fit.BUDS4_PRO, speaker, 20, 0);
        for (Presets.Sound a : Presets.ALL) for (Presets.Sound b : Presets.ALL) {
            if (a.name.compareTo(b.name) >= 0) continue;
            Voicing.Plan x = Voicing.plan(a.gains(speaker), 100, 0, 0, o), y = Voicing.plan(b.gains(speaker), 100, 0, 0, o);
            double max = 0;
            for (int i = speaker ? 3 : 0; i < Voicing.BANDS; i++) max = Math.max(max, Math.abs(x.tone[i] + x.input - y.tone[i] - y.input));
            if (max < least) { least = max; pair = a.name + " / " + b.name; }
        }
        check(least >= 1.5, "too close: " + pair + " " + least);
        System.out.printf("%s: closest pair %s, %.1f dB apart where they differ most%n", o.fit.name, pair, least);
    }

    static void fallback() {
        EqProjection five = new EqProjection(new int[]{60, 230, 910, 3600, 14000}, (short) -1500, (short) 1500);
        for (Presets.Sound s : Presets.ALL) {
            short[] t = five.targets(s.gains(false));
            int top = -9999;
            for (short v : t) top = Math.max(top, v);
            check(top == 0, "cuts only " + s.name);
        }
        float[] same = new float[10];
        Arrays.fill(same, 4);
        for (short v : five.targets(same)) check(v == 0, "a constant is no curve");
    }

    static void migration() {
        check(Presets.successor("通透外放", new float[]{0, 0, -.5f, -1.5f, -1, .5f, 1.5f, 1.5f, 1, .5f}, 0, 0).name.equals("通透"), "1.1 default");
        check(Presets.successor("人声", new float[]{-2.5f, -1, -.5f, -1, 1, 2, 3, 2, 0, -.5f}, 0, 0).name.equals("人声"), "1.0 voice");
        check(Presets.successor("通透", new float[]{-1, -.5f, -1.5f, -4, -3, .5f, 3, 4, 2.5f, 1.5f}, 60, 15).name.equals("通透"), "2.0 default");
        check(Presets.successor("通透", new float[]{-1, -.5f, -1.5f, -4, -3, .5f, 3, 4, 2.5f, 1.5f}, 61, 15) == null, "an edited stage stays");
        check(Presets.successor("人声", new float[]{0, 0, -.5f, -1, -.5f, 1.5f, 2, 1, .5f, 1}, 0, 0) == null, "an edited curve stays");
        check(Presets.successor("平直", new float[10], 0, 0) == null && Presets.successor("我的", new float[10], 0, 0) == null, "own names stay");
    }

    public static void main(String[] a) {
        plans();
        devices();
        distances(false);
        distances(true);
        fallback();
        migration();
        System.out.println("PASS: voice and loudness against the original, centre, mono sum, bass guard, devices, fallback, migration");
    }
}
