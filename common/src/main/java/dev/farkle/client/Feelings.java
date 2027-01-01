package dev.farkle.client;

import org.jetbrains.annotations.Nullable;

/** What both sides of a match feel. All who watch see the same. */
final class Feelings {
    /** How much something means to somebody: hardly anything, quite a lot or everything. */
    static final int LITTLE = 0, MUCH = 1, ALL = 2;
    /** This part of the goal is a lot, at least and at most so many points. */
    private static final float PART = .2f;
    private static final int LEAST = 500, MOST = 1000;
    /** Half as much still counts. */
    private static final float HALF = .5f;
    /** Whoever lacks no more than this part of the goal may win with the next throw, again at least and at most so many points. */
    private static final float LAST = .1f;
    private static final int FEW = 150, MANY = 500;

    interface Listener {
        void hear(int side, Act.Sound sound, long time);
    }

    private final Sitting[] ways = new Sitting[2];
    private final Feeling[] shown = new Feeling[2], next = new Feeling[2];
    private long heard = Long.MIN_VALUE / 2;

    /** @param temper above 1 for somebody who shows more of what they feel */
    static int size(int points, int target, float temper) {
        float all = Math.clamp(PART * target, LEAST, MOST), felt = points * temper;
        return felt >= all ? ALL : felt >= HALF * all ? MUCH : LITTLE;
    }

    /**
     * Whether everything hangs on a throw: the goal is near, and a lot is lost if nothing scores.
     *
     * @param turn what has been set aside in this turn
     * @param left what is missing then
     */
    static boolean decides(int turn, int left, int target) {
        return left > 0 && left <= Math.clamp(LAST * target, FEW, MANY) && size(turn, target, 1) > LITTLE;
    }

    /** Tells how the one of this side sits. Nobody who is not seen feels anything. */
    void sit(int side, Sitting way) {
        if (ways[side] == null || ways[side].idle() != way.idle()) ElbowPath.prepare(way);
        ways[side] = way;
    }

    @Nullable Sitting way(int side) {
        return ways[side];
    }

    /**
     * Begins to show it, after what is still shown has gone.
     *
     * @return when that begins, or -1 if it cannot be shown
     */
    long feel(int side, @Nullable Act act, long when, long now) {
        if (act == null || ways[side] == null) return -1;
        ElbowPath path = act.handy() ? ElbowPath.of(ways[side], act) : null;
        if (act.handy() && path == null) return -1; // nobody has found out yet how that is done
        Feeling before = of(side, now);
        if (before != null) {
            before.stop(now);
            when = Math.max(when, now + Feeling.FADE);
        }
        next[side] = new Feeling(act, path, when);
        return when;
    }

    /** What is to be seen of this side, or null. */
    @Nullable Feeling of(int side, long now) {
        if (next[side] != null && now >= next[side].start) {
            shown[side] = next[side];
            next[side] = null;
        }
        if (shown[side] != null && shown[side].over(now)) shown[side] = null;
        return shown[side];
    }

    /** The hands of this side are needed for something else. */
    void stop(int side, long now) {
        Feeling feeling = of(side, now);
        if (feeling != null && feeling.act.handy()) feeling.stop(now);
    }

    /** So long before nothing is left of a feeling the hands may set out for something else: they need longer to get there. */
    static final int EARLY = 450;
    /** From this part of it on nothing new is shown. */
    private static final float SEEN = .62f;

    /** Whether all that matters of what this side feels has been seen. */
    boolean seen(int side, long now) {
        Feeling feeling = of(side, now);
        return feeling == null || !feeling.act.handy() || !feeling.goesOn(now) || now >= feeling.at(SEEN * feeling.act.length);
    }

    /**
     * Whether the hands of this side are free for the game. If not, they will be soon: they go from what they show straight to
     * the dice, without lying down in between.
     */
    boolean frees(int side, long now) {
        Feeling feeling = of(side, now);
        if (feeling == null || !feeling.act.handy()) return true;
        feeling.stop(now);
        return feeling.leaves(now) <= EARLY;
    }

    /** Whether the hands of this side have nothing to do with the game. */
    boolean takes(int side, long now) {
        Feeling feeling = of(side, now);
        return feeling != null && feeling.act.handy() && feeling.goesOn(now);
    }

    /** Whether this side still moves its hands for that, also on their way back. */
    boolean shows(int side, long now) {
        Feeling feeling = of(side, now);
        return feeling != null && feeling.act.handy();
    }

    /** Tells what is heard until this moment and has not been told before. */
    void listen(long until, Listener listener) {
        for (int side = 0; side < 2; side++) {
            Feeling feeling = shown[side];
            if (feeling == null || !feeling.goesOn(until)) continue;
            for (Act.Sound sound : feeling.act.sounds) {
                long time = feeling.at(sound.time());
                if (time > heard && time <= until) listener.hear(side, sound, time);
            }
        }
        heard = until;
    }
}
