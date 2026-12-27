package dev.timbre.sound;

/**
 * What a particular earphone or speaker needs before any preset adds its own taste.
 * Each is a set of small broad corrections written for this app from published
 * measurements. No Android classes here.
 */
final class Fit {
    final String id, name;
    /** Correction at these frequencies in dB, eased in between. */
    private final float[] hz, db;
    /** How loud the device plays each frequency, dB, to judge loudness as it leaves it. */
    private final float[] heardHz, heardDb;
    /** Lifts below this strain a small driver, so they follow the room that the volume leaves. */
    final float strainBelow;
    /** The device evens out the tone at low volume by itself. */
    final boolean ownContour;

    private Fit(String id, String name, float strainBelow, boolean ownContour, float[] curve, float[] heard) {
        this.id = id;
        this.name = name;
        this.strainBelow = strainBelow;
        this.ownContour = ownContour;
        hz = every(curve, 0);
        db = every(curve, 1);
        heardHz = every(heard, 0);
        heardDb = every(heard, 1);
    }

    private static float[] every(float[] pairs, int from) {
        float[] r = new float[pairs.length / 2];
        for (int i = 0; i < r.length; i++) r[i] = pairs[i * 2 + from];
        return r;
    }

    static final Fit NONE = new Fit("none", "", 0, false, new float[]{1000, 0}, new float[]{1000, 0});

    /**
     * Galaxy Buds4 Pro.
     *
     * Measurement: SoundGuys, Bruel & Kjaer 5128, third octaves (product page, read 2026-12-27).
     * Compared with two published listening targets for that head: Harman's 2024 beta (diffuse
     * field, +6.4 dB below 105 Hz, -1.4 dB above 2.5 kHz) and JM-1 with Harman's filters, both
     * from or built on the AutoEq collection (MIT licence). The buds play 2 to 5 dB more below
     * 200 Hz, 1 to 2 dB less from 600 to 1000 Hz and around 2 kHz, a little more at 6 kHz.
     * This is about 60 % of the difference, smoothed, and next to nothing between 8 and 13 kHz,
     * where a measurement depends too much on how a bud sits.
     *
     * Samsung states that their Adaptive EQ keeps the tone steady when the volume changes.
     */
    static final Fit BUDS4_PRO = new Fit("buds4pro", "Galaxy Buds4 Pro", 0, true, new float[]{
        20, -3, 32, -2.8f, 50, -2, 80, -1.2f, 125, -1.3f, 200, -1, 315, -.5f, 500, .2f, 700, 1,
        1000, .6f, 1500, .8f, 2200, 1.3f, 3150, .6f, 4500, .2f, 6300, -.9f, 9000, 0, 12000, 0, 16000, 2.5f
    }, new float[]{1000, 0});

    // Notebookcheck, Galaxy S26 Ultra review, pink noise at full volume, third octaves, less the median of 77 dB.
    private static final float[] S26_ULTRA_HEARD = {
        100, -32.9f, 125, -28.5f, 160, -21.5f, 200, -19.3f, 250, -17.4f, 315, -16.4f, 400, -15.6f, 500, -7.7f,
        630, -3.3f, 800, 0, 1000, -1.2f, 1250, 2.3f, 1600, 3.9f, 2000, 5.7f, 2500, 5.3f, 3150, 3.2f, 4000, 4.9f,
        5000, 5, 6300, 2.7f, 8000, 1.4f, 10000, 1.3f, 12500, -9.1f, 16000, -15.6f
    };

    /**
     * The speakers of the Galaxy S26 Ultra, from the measurement above: even from 800 Hz to
     * 10 kHz, but 12 dB down at 500 Hz and 20 dB at 400 Hz against 2 to 5 kHz. That is where a
     * voice has its body. So the lower middle comes up, the top of the presence range steps
     * back a little, the last octave gets some air, and what the speakers cannot play at all
     * goes, because it only uses up their stroke.
     */
    static final Fit S26_ULTRA = new Fit("s26ultra", "Galaxy S26 Ultra 扬声器", 800, false, new float[]{
        40, -6, 63, -5, 80, -3, 110, 0, 160, 1, 200, 1.8f, 250, 2.6f, 400, 3.6f, 500, 3.4f, 630, 2.6f, 800, 1.4f,
        1000, 1, 1500, 0, 2200, -1.5f, 3000, -1, 4500, -1.5f, 6300, -.5f, 8000, 0, 10000, .5f, 12500, 2.5f, 16000, 3
    }, S26_ULTRA_HEARD);

    /** Other phones: the same direction, half as far, since their speakers were not measured. */
    static final Fit PHONE = new Fit("phone", "手机扬声器", 800, false, new float[]{
        40, -4, 63, -3, 80, -2, 110, 0, 200, 1, 400, 1.8f, 500, 1.7f, 800, .7f, 1500, 0, 2200, -.8f, 4500, -.8f,
        8000, 0, 12500, 1.2f, 16000, 1.5f
    }, S26_ULTRA_HEARD);

    /** The fit for a name reported by Android, or NONE. Spaces and case differ between versions. */
    static Fit earphones(CharSequence product) {
        String s = product == null ? "" : product.toString().replaceAll("[\\s_-]", "").toLowerCase(java.util.Locale.ROOT);
        return s.contains("buds4pro") ? BUDS4_PRO : NONE;
    }

    static Fit speaker(String model) {
        return model != null && model.startsWith("SM-S948") ? S26_ULTRA : PHONE;
    }

    static Fit byId(String id) {
        for (Fit f : new Fit[]{BUDS4_PRO, S26_ULTRA, PHONE}) if (f.id.equals(id)) return f;
        return NONE;
    }

    float at(float f) { return ease(hz, db, f); }
    float heard(float f) { return ease(heardHz, heardDb, f); }

    /** Eased steps on a log axis, flat beyond both ends. */
    static float ease(float[] hz, float[] db, float f) {
        int n = hz.length;
        if (f <= hz[0]) return db[0];
        if (f >= hz[n - 1]) return db[n - 1];
        int i = 1;
        while (f > hz[i]) i++;
        double t = Math.log(f / hz[i - 1]) / Math.log((double) hz[i] / hz[i - 1]);
        t = t * t * (3 - 2 * t);
        return (float) (db[i - 1] + (db[i] - db[i - 1]) * t);
    }
}
