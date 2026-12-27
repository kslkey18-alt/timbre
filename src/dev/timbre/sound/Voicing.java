package dev.timbre.sound;

/**
 * Turns what the user set (ten gains, strength, stage, detail) into the full
 * parameter set of Android's DynamicsProcessing engine. No Android classes, so
 * the desktop tests feed exactly these numbers to the AOSP engine code.
 *
 * What 2.0 got wrong, measured on that code, and the rules that follow from it:
 *  - Voice: matching the overall loudness of a curve that lifts lows and highs
 *    pushed the singer 2 to 3 dB below the original. Now neither the voice band
 *    nor the whole may end up quieter than the untouched music.
 *  - Centre: swapping narrow bands between left and right from 2 kHz up tore a
 *    centred voice apart and smeared attacks by up to 20 ms. The swap now starts
 *    at STAGE_FROM, above the voice, is shallower, and rests on phone speakers.
 *  - Dynamics: a limiter over the whole mix sat at -7 dB, so loud masters came
 *    out quieter and flatter. Now a strong bass only holds back the lowest band,
 *    and the limiter is a last net.
 *  - Volume: Android applies the volume slider before this effect, so a level
 *    here means nothing without knowing the slider. See Output.
 */
final class Voicing {
    /** The ten controls on screen. */
    static final int[] HZ = {31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    private static final float[] CENTERS = {31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    static final float FRAME_MS = 20;   // 1024 points at 44.1 and 48 kHz, 20 ms delay
    static final float TOP = 22000;     // last cutoff, legal for 44.1 kHz and up
    static final float STAGE_FROM = 6000, STAGE_DEPTH = .3f;
    static final int CHANNELS = 2;

    // Upper band edges. FFT bins are 47 Hz wide, so the low edges sit between
    // bins. Above 2 kHz each band is a sixth of an octave, about one critical
    // band: narrow enough that an ear hears the average, not a ripple.
    static final float[] EDGES = {
        70, 117, 164, 211, 258, 328, 398, 492, 609, 773, 961, 1195, 1500, 2000,
        2245, 2520, 2828, 3175, 3564, 4000, 4490, 5040, 5657, 6350, 7127, 8000,
        8980, 10079, 11314, 12699, 14254, 16000, 17959, TOP
    };
    static final int BANDS = EDGES.length;
    static final float[] COMP_EDGES = {164, 398, 1500, 4000, 8980, TOP};
    static final int COMP_BANDS = COMP_EDGES.length;

    // Long-term octave levels of mastered music, relative dB, and K weighting.
    private static final float[] MUSIC = {-9, 0, 0, -1, -3, -5, -7.5f, -11, -16, -24};
    private static final float[] K = {-8, -2.4f, -.6f, -.1f, 0, .7f, 2.9f, 4, 4, 4};
    // Level of such music at -14 LUFS, for one channel in the engine's RMS scale.
    private static final float PROGRAMME = -16.3f;
    // Where a singer's body and words are.
    private static final float VOICE_LO = 300, VOICE_HI = 3400;

    // Loudness contour: ISO 226 has the ear lose about .4 dB more at 62 Hz than at
    // 1 kHz for every dB the volume drops. A fifth of that is made up for.
    private static final float[] CONTOUR = {.08f, .08f, .055f, .02f, 0, 0, 0, 0, .015f, .03f};
    private static final float CONTOUR_FROM = 8, CONTOUR_MAX = 26;

    // Band level where a lifted bass starts to give way, and where all of the lift is
    // gone. A bass that loud needs no help, and a full scale signal has no room for it.
    static final float BASS_GUARD = -9, BASS_FULL = -5, KNEE = 6;
    static final float LIMIT_AT = -5, LIMIT_RATIO = 20, LIMIT_ATTACK = 1, LIMIT_RELEASE = 120;

    /** Where the sound goes, and how far the volume slider is down. */
    static final class Output {
        final Fit fit;
        /** The phone's own speakers: too close together for a stage. */
        final boolean speaker;
        /** dB between full scale and the loudest signal that can reach the engine.
         * 0 where the headset turns the volume down itself, as Bluetooth does. */
        final float room;
        /** dB the listener has turned down from the maximum, 0 to leave the contour out. */
        final float quiet;
        Output(Fit fit, boolean speaker, float room, float quiet) {
            this.fit = fit;
            this.speaker = speaker;
            this.room = clamp(room, 0, 60);
            this.quiet = clamp(quiet, 0, 60);
        }
        static final Output FULL = new Output(Fit.NONE, false, 0, 0);
    }

    /** Ready to send. Gains are dB, indexed [channel][band]. */
    static final class Plan {
        float input;
        final float[][] eq = new float[CHANNELS][BANDS];
        /** The same without the stage, for channels other than left and right. */
        final float[] tone = new float[BANDS];
        final float[] threshold = new float[COMP_BANDS], ratio = new float[COMP_BANDS], makeup = new float[COMP_BANDS];
        float attack = 12, release = 160;
        final float knee = KNEE;
        /** What the preset does to the loudness of typical music, after the level rule. */
        float loudness;
        boolean flat;
    }

    private Voicing() {}

    /**
     * @param curve    ten gains in dB
     * @param strength 0..150, scales everything, 100 is as designed
     * @param stage    0..100
     * @param detail   0..100, how much quiet detail is lifted
     */
    static Plan plan(float[] curve, int strength, int stage, int detail, Output out) {
        if (curve.length != HZ.length) throw new IllegalArgumentException("Unexpected band count");
        float k = clamp(strength, 0, 150) / 100f;
        float width = out.speaker ? 0 : Math.min(1.2f, clamp(stage, 0, 100) / 100f * k);
        float density = Math.min(1, clamp(detail, 0, 100) / 100f * k);
        float[] shaped = new float[curve.length];
        boolean flat = width == 0 && density == 0;
        for (int i = 0; i < shaped.length; i++) {
            shaped[i] = curve[i] * k;
            if (shaped[i] != 0) flat = false;
        }
        Plan p = new Plan();
        p.flat = flat;
        if (!flat && !out.fit.ownContour) {
            float q = clamp(out.quiet - CONTOUR_FROM, 0, CONTOUR_MAX);
            for (int i = 0; i < shaped.length; i++) shaped[i] += CONTOUR[i] * q;
        }
        // The device's own correction never goes past what was measured, whatever the strength.
        float base = flat ? 0 : Math.min(1, k), spare = clamp(.35f + out.room * .065f, 0, 1);

        double all = 0, allAfter = 0, voice = 0, voiceAfter = 0, raw = 0, rawAfter = 0;
        int side = 0;
        for (int b = 0; b < BANDS; b++) {
            float hz = center(b);
            float tone = at(shaped, hz) + out.fit.at(hz) * base;
            // Near full volume a small driver has no stroke left for a lift down there.
            if (tone > 0 && hz < out.fit.strainBelow) tone *= spare;
            float c = width * depth(hz);
            if (c > 0) side++;
            float left = (side & 1) == 0 ? 1 - c : 1 + c;
            p.tone[b] = tone;
            p.eq[0][b] = tone + db(left);
            p.eq[1][b] = tone + db(2 - left);
            double music = energy(at(MUSIC, hz)) * octaves(b), heard = music * energy(at(K, hz) + out.fit.heard(hz));
            double gain = energy(tone) * (1 + c * c);
            raw += music;
            rawAfter += music * gain;
            all += heard;
            allAfter += heard * gain;
            if (hz > VOICE_LO && hz < VOICE_HI) {
                double sung = music * energy(out.fit.heard(hz));
                voice += sung;
                voiceAfter += sung * gain;
            }
        }
        float whole = level(allAfter / all), singer = level(voiceAfter / voice);
        p.input = -Math.min(whole, singer);
        // Room for the extra peaks, as far as the volume slider has not freed it already.
        // The bass guard does most of the work, so this stays well below audible steps.
        float growth = .3f * (level(rawAfter / raw) + p.input);
        p.input -= clamp(growth - out.room, 0, .8f);
        p.loudness = whole + p.input;

        for (int b = 0; b < COMP_BANDS; b++) {
            p.ratio[b] = 1;
            p.threshold[b] = 0;
            if (b == 0) {
                // Bass that is loud already loses the lift, never more than the lift,
                // and the voice does not pay for it.
                float lift = (p.tone[0] + p.tone[2]) / 2 + p.input;
                if (lift > 0) {
                    p.ratio[b] = 1 + lift / (BASS_FULL - BASS_GUARD);
                    p.threshold[b] = BASS_GUARD;
                }
                continue;
            }
            if (density == 0) continue;
            float programme = programme(b, p.tone, raw) + p.input - out.room;
            // The voice gets the most density.
            p.ratio[b] = 1 + density * (b == 2 || b == 3 ? 1 : .6f);
            p.threshold[b] = programme - 6;
            p.makeup[b] = -reduction(programme + 3, p.threshold[b], p.ratio[b], p.knee);
        }
        return p;
    }

    /** The engine attached with the original at the given level: used to compare fairly. */
    static Plan neutral(float level) {
        Plan p = plan(new float[HZ.length], 100, 0, 0, Output.FULL);
        p.input = level;
        return p;
    }

    /** Amplitude of the left/right exchange, for the air only. */
    static float depth(float hz) {
        if (hz <= STAGE_FROM) return 0;
        return STAGE_DEPTH * clamp((float) (Math.log(hz / STAGE_FROM) / Math.log(1.5)), 0, 1);
    }

    static float reduction(float level, float threshold, float ratio, float knee) {
        float slope = 1 / ratio - 1, over = level - threshold;
        if (over > knee / 2) return slope * over;
        if (over > -knee / 2) return slope * (over + knee / 2) * (over + knee / 2) / (knee * 2);
        return 0;
    }

    private static float programme(int comp, float[] tone, double total) {
        float lo = COMP_EDGES[comp - 1];
        double sum = 0;
        for (int b = 0; b < BANDS; b++) {
            float hz = center(b);
            if (hz <= lo || hz > COMP_EDGES[comp]) continue;
            sum += energy(at(MUSIC, hz) + tone[b]) * octaves(b);
        }
        return level(sum / total) + PROGRAMME;
    }

    static float center(int b) {
        float lo = b == 0 ? 20 : EDGES[b - 1];
        return (float) Math.sqrt(lo * Math.min(EDGES[b], 20000));
    }
    private static double octaves(int b) {
        double lo = b == 0 ? 20 : EDGES[b - 1];
        return Math.log(Math.min(EDGES[b], 20000) / lo) / Math.log(2);
    }

    /** Ease between neighbouring controls, as the on-screen curve does. */
    static float at(float[] points, float hz) { return Fit.ease(CENTERS, points, hz); }

    private static double energy(float db) { return Math.pow(10, db / 10); }
    private static float level(double energy) { return (float) (10 * Math.log10(energy)); }
    private static float db(float gain) { return (float) (20 * Math.log10(gain)); }
    private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }
}
