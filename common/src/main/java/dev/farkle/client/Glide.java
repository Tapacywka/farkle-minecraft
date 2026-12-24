package dev.farkle.client;

/** Something between 0 and 1 on its way to one of the ends. Sent back half way, it turns around without a jolt. */
final class Glide {
    private float from, speed, to;
    private long start = Long.MIN_VALUE / 2;
    private int time = 1;

    Glide(float at) {
        from = to = at;
    }

    /** Sets out for there and arrives after this many milliseconds. Does nothing if it is on that way already. */
    void go(float end, int ms, long now) {
        if (end == to) return;
        float at = at(now);
        speed = (at(now) - at(now - 4)) / 4;
        from = at;
        to = end;
        start = now;
        time = ms;
    }

    /** The end it goes to. */
    float end() {
        return to;
    }

    float at(long now) {
        float u = Math.clamp((now - start) / (float) time, 0, 1), rest = u * u * u;
        float way = rest * (10 + u * (6 * u - 15)), drift = u - rest * (6 + u * (3 * u - 8));
        return Math.clamp(from + (to - from) * way + speed * time * drift, 0, 1);
    }
}
