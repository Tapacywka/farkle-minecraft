package dev.farkle.client;

/** What a body does out of boredom. Everything depends on the time alone, so all who watch see the same. */
final class Idle {
    /** One looks at something for this long, and turns to it in this time. */
    private static final int GLANCE = 3700, TURN = 620;
    /** A bored foot or hand waits this long between two of its fits, and moves for the first part of that. */
    private static final int FIT = 9000;

    private Idle() {
    }

    // Some number between 0 and 1 that is the same every time.
    static float chance(long number, int kind) {
        long x = (number * 31 + kind) * 0x9E3779B97F4A7C15L;
        x = (x ^ x >>> 32) * 0xD6E8FEB86659FD93L;
        return (x >>> 40) / (float) (1 << 24);
    }

    /** Breathing, -1..1. */
    static float breath(float person, long now) {
        return (float) Math.sin(Tempo.now(now) * .0018 + person);
    }

    /** The weight goes slowly from one side to the other, -1..1. */
    static float sway(float person, long now) {
        now = Tempo.now(now);
        return (float) (.6 * Math.sin(now * .00047 + 2.1 * person) + .4 * Math.sin(now * .00081 + 5.3 * person));
    }

    /**
     * What the eyes are on: every few seconds something else, and most of the time the board.
     *
     * @return how far they are away from the board to one side and up, each -1..1
     */
    static float[] glance(float person, long now) {
        now = Tempo.now(now) + 1700 * (long) (person % 2);
        long number = Math.floorDiv(now, GLANCE);
        float way = Ease.soft(now - number * GLANCE, 0, TURN);
        float[] at = target((long) person * 97 + number), before = target((long) person * 97 + number - 1);
        return new float[]{before[0] + (at[0] - before[0]) * way, before[1] + (at[1] - before[1]) * way};
    }

    private static float[] target(long number) {
        float what = chance(number, 1), side = 2 * chance(number, 2) - 1;
        if (what < .5f) return new float[]{.35f * side, .1f * chance(number, 3)};
        // The one across, or something else in the room.
        return what < .85f ? new float[]{.12f * side, .85f} : new float[]{side < 0 ? side - .3f : side + .3f, .7f};
    }

    /** How far a bored foot is from its place, 0..1. */
    static float foot(float person, long now) {
        return fit(person, now + 2300 * (long) (person % 4), .25f, .0085f, 53);
    }

    /** How far a bored hand is lifted before it taps again, 0..1. */
    static float hand(float person, long now) {
        return fit(person, now + FIT / 2 + 1900 * (long) (person % 5), .45f, .0125f, 59);
    }

    private static float fit(float person, long now, float rare, float beat, int kind) {
        now = Tempo.now(now);
        long number = Math.floorDiv(now, FIT);
        float t = now - number * FIT, length = 1500 + 1800 * chance((long) person * kind + number, 4);
        if (chance((long) person * kind + number, 5) < rare || t > length) return 0;
        float wave = (float) Math.sin(t * beat);
        return Ease.smooth(t, 0, 500) * (1 - Ease.smooth(t, length - 600, length)) * wave * wave;
    }
}
