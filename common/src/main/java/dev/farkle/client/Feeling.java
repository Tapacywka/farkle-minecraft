package dev.farkle.client;

import org.jetbrains.annotations.Nullable;

/** Somebody shows what they feel, from some moment on and until it is over or their hands are needed. */
final class Feeling {
    /** What is left of it then is gone after so many milliseconds. */
    static final int FADE = 1000;
    final Act act;
    final long start;
    final @Nullable ElbowPath path;
    private long stopped = Long.MAX_VALUE;

    Feeling(Act act, @Nullable ElbowPath path, long start) {
        this.act = act;
        this.path = path;
        this.start = start;
    }

    /** Seconds of the act at its own pace. */
    float time(long now) {
        return (now - start) / 1000f * Tempo.SPEED;
    }

    /** When this moment of the act is seen. */
    long at(float time) {
        return start + Tempo.ms(1000 * time);
    }

    /** They have something else to do from now on. */
    void stop(long now) {
        stopped = Math.min(stopped, now);
    }

    boolean goesOn(long now) {
        return now < stopped && now < at(act.length);
    }

    /** Milliseconds until nothing is left of it, once it has been stopped. */
    long leaves(long now) {
        return Math.min(stopped + FADE, at(act.length)) - now;
    }

    boolean over(long now) {
        return now >= at(act.length) || now >= stopped && (now < start || share(now) <= 0);
    }

    /** How much of it is left, 1..0. */
    float share(long now) {
        return now <= stopped ? 1 : 1 - Ease.soft((now - stopped) / (float) FADE, 0, 1);
    }
}
