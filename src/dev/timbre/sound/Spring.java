package dev.timbre.sound;

import android.view.Choreographer;

/** One value on a spring, stepped by the display. A new goal keeps the speed it had. */
final class Spring implements Choreographer.FrameCallback {
    interface Moved { void at(float value); }

    float x, goal;
    private float v;
    private final float stiff, damp;
    private final Moved moved;
    private long last;
    private boolean running;

    /** @param response seconds for one swing, @param damping 1 never overshoots */
    Spring(float start, float response, float damping, Moved moved) {
        x = goal = start;
        float w = (float) (2 * Math.PI / response);
        stiff = w * w;
        damp = 2 * damping * w;
        this.moved = moved;
    }

    void to(float target, boolean still) {
        if (still) {
            snap(target);
            return;
        }
        goal = target;
        if (!running && (x != goal || v != 0)) {
            running = true;
            last = 0;
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    void snap(float target) {
        x = goal = target;
        v = 0;
        moved.at(x);
    }

    void kick(float speed) { v += speed; to(goal, false); }

    @Override public void doFrame(long now) {
        if (!running) return;
        float dt = last == 0 ? .008f : Math.min(.1f, (now - last) / 1e9f);
        last = now;
        for (int n = Math.max(1, Math.round(dt / .004f)), i = 0; i < n; i++) {
            float h = dt / n;
            v += (stiff * (goal - x) - damp * v) * h;
            x += v * h;
        }
        if (Math.abs(goal - x) < .0008f && Math.abs(v) < .01f) {
            x = goal;
            v = 0;
            running = false;
        } else {
            Choreographer.getInstance().postFrameCallback(this);
        }
        moved.at(x);
    }
}
