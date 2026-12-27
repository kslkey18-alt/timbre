package dev.timbre.sound;

/** Fits the ten-band curve to however many bands a phone's basic Equalizer has. */
final class EqProjection {
    private final short min, max;
    private final float[][] weights;

    EqProjection(int[] centers, short min, short max) {
        if (centers.length == 0 || min >= max) throw new IllegalArgumentException("Invalid equalizer layout");
        this.min = min;
        this.max = max;
        weights = project(centers);
    }

    /** Input dB, output millibels, shifted so that the highest band is at zero. */
    short[] targets(float[] curve) {
        if (curve.length != Voicing.HZ.length) throw new IllegalArgumentException("Unexpected band count");
        int[] levels = new int[weights.length];
        int top = Integer.MIN_VALUE;
        for (int i = 0; i < levels.length; i++) {
            float db = 0;
            for (int j = 0; j < curve.length; j++) db += curve[j] * weights[i][j];
            levels[i] = Math.round(db * 100);
            top = Math.max(top, levels[i]);
        }
        short[] result = new short[levels.length];
        for (int i = 0; i < levels.length; i++) result[i] = (short) Math.max(min, Math.min(max, levels[i] - top));
        return result;
    }

    /** Resample on a log-frequency axis. With fewer native bands than controls every
     * control still reaches a band; rows sum to one, so a constant stays constant. */
    private static float[][] project(int[] centers) {
        final int[] hz = Voicing.HZ;
        final int count = centers.length;
        float[][] weights = new float[count][hz.length];
        if (count <= hz.length) {
            for (int j = 0; j < hz.length; j++) {
                int k = 0;
                while (k < count && hz[j] > centers[k]) k++;
                if (k == 0) weights[0][j] = 1;
                else if (k == count) weights[count - 1][j] = 1;
                else {
                    float t = fraction(hz[j], centers[k - 1], centers[k]);
                    weights[k - 1][j] = 1 - t;
                    weights[k][j] = t;
                }
            }
        }
        for (int i = 0; i < count; i++) {
            float sum = 0;
            for (float w : weights[i]) sum += w;
            if (sum > 0) {
                for (int j = 0; j < hz.length; j++) weights[i][j] /= sum;
            } else {
                int k = 0;
                while (k < hz.length && centers[i] > hz[k]) k++;
                if (k == 0) weights[i][0] = 1;
                else if (k == hz.length) weights[i][k - 1] = 1;
                else {
                    float t = fraction(centers[i], hz[k - 1], hz[k]);
                    weights[i][k - 1] = 1 - t;
                    weights[i][k] = t;
                }
            }
        }
        return weights;
    }

    private static float fraction(int freq, int lo, int hi) {
        return (float) (Math.log((double) freq / lo) / Math.log((double) hi / lo));
    }
}
