package dev.farkle.client;

/** How things set out and arrive. Each turns a moment into how much of the way is done, 0..1. */
final class Ease {
    private Ease() {
    }

    /** Sets out and arrives gently. */
    static float smooth(float t) {
        float u = Math.clamp(t, 0, 1);
        return u * u * (3 - 2 * u);
    }

    static float smooth(float t, float from, float to) {
        return smooth((t - from) / (to - from));
    }

    /** Gentler still: even the force behind the movement comes and goes without a jolt. */
    static float soft(float t, float from, float to) {
        float u = Math.clamp((t - from) / (to - from), 0, 1);
        return u * u * u * (10 + u * (6 * u - 15));
    }
}
