package dev.farkle.client;

import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Two hands that pick dice from the board. They glide to a die, draw it aside and only then go on to the next; a new
 * wish changes the way they are on without a jolt. In the table space of their owner, times in milliseconds.
 */
final class QuietHands {
    /** The hand draws a picked die towards its owner for this long. */
    static final int DRAW = 400;
    /** Dice are taken up for their row, carried there, and the hands let them go. */
    static final int TAKE = 580, CARRY = 760, LEAVE = 260;
    private static final float HEIGHT = .192f, ASIDE = .119f;
    /** The right arm stays on the inner side of the cup in its corner: from here on its hand goes aside less and less. */
    private static final float INNER = .25f, ROOM = .12f;
    private final Hand left, right;
    private Hand last;

    /** Those of another person, at rest in front of them. */
    QuietHands() {
        this(PlayerReach.rest(true), PlayerReach.rest(false));
    }

    /** Between two dice they go back to where their owner has them at rest. */
    void sit(Sitting way) {
        left.home.set(way.ready(true));
        right.home.set(way.ready(false));
    }

    QuietHands(Vector3f restLeft, Vector3f restRight) {
        left = new Hand(-1, restLeft);
        right = last = new Hand(1, restRight);
    }

    // The nearer hand; for dice in the middle the one that has nothing else to do.
    private Hand choose(float x, long now) {
        Hand near = Math.abs(x) < .12f ? last : x < 0 ? left : right, other = near == left ? right : left;
        if (Math.abs(x) < .34f && near.free > now && other.free <= now) near = other;
        return last = near;
    }

    boolean busy(boolean useLeft, long now) {
        return (useLeft ? left : right).busy(now);
    }

    /**
     * Reaches for a die and moves it a little, after what the hand is just doing.
     *
     * @param pace below 1 when the owner is already further than this
     * @return how long it takes until the hand is there
     */
    int touch(Vector3f at, float shift, float pace, long now) {
        Hand hand = choose(at.x, now);
        long start = Math.max(now, hand.free);
        Vector3f there = hand.over(at), from = hand.at(start);
        float way = from.distance(there);
        // It hurries a little when more is waiting for it.
        int reach = Math.round((440 + 340 * way) * pace * (start > now ? .8f : 1)), draw = Math.round(DRAW * pace);
        hand.go(start, there, reach, .03f + .11f * way);
        hand.go(start + reach, new Vector3f(there).add(0, 0, shift), draw, 0);
        hand.goHome(start + reach + draw, pace);
        hand.free = start + reach + draw * 3 / 5;
        return (int) (start - now) + reach;
    }

    /** Carries a die to its row, over the others if need be. */
    void carry(Vector3f from, Vector3f to, boolean over, boolean useLeft, float pace, long now) {
        Hand hand = useLeft ? left : right;
        move(hand, hand.over(from), hand.over(to), over, pace, now);
    }

    /** The same for the hand itself, from one place to another. */
    void move(Vector3f from, Vector3f to, boolean over, boolean useLeft, float pace, long now) {
        move(useLeft ? left : right, new Vector3f(from), new Vector3f(to), over, pace, now);
    }

    private static void move(Hand hand, Vector3f from, Vector3f to, boolean over, float pace, long now) {
        int take = Math.round(TAKE * pace), carry = Math.round(CARRY * pace);
        hand.go(now, from, take, .05f);
        hand.legs.add(new Leg(now + take, carry, from, new Vector3f(), new Vector3f(), to, over ? -2 : -1));
        hand.goHome(now + take + carry, pace);
        hand.free = now + take + carry;
    }

    /** The end of the wrist. A hand at rest moves a little towards the die that is looked at. */
    Vector3f point(boolean useLeft, Vector3f hover, long now) {
        Hand hand = useLeft ? left : right;
        Vector3f p = hand.at(now);
        if (hover != null && hand == (hover.x < 0 ? left : right) && !hand.busy(now)) {
            p.add((hover.x - p.x) * .2f, .05f, -.085f);
        }
        return useLeft ? p : beside(p);
    }

    /** The same place for the right hand, but not beyond the cup. */
    static Vector3f beside(Vector3f right) {
        if (right.x > INNER) right.x = INNER + ROOM * (float) Math.tanh((right.x - INNER) / ROOM);
        return right;
    }

    /** One smooth stretch of the way. It starts with the speed the hand has and ends at rest. */
    private record Leg(long start, int time, Vector3f from, Vector3f speed, Vector3f push, Vector3f to, float lift) {
        Vector3f at(long now) {
            float u = Math.clamp((now - start) / (float) time, 0, 1), t = time / 1000f;
            float u3 = u * u * u, s = u3 * (10 + u * (6 * u - 15));
            Vector3f p = new Vector3f(from).lerp(to, s)
                    .fma(t * (u - u3 * (6 + u * (3 * u - 8))), speed)
                    .fma(t * t * .5f * (u * u - u3 * (3 + u * (u - 3))), push);
            if (lift < 0) return p.add(0, RowMove.height(s, lift < -1), 0);
            float bump = u * (1 - u);
            return p.add(0, lift * 64 * bump * bump * bump, 0);
        }
    }

    private static final class Hand {
        final int side;
        final Vector3f home;
        final List<Leg> legs = new ArrayList<>();
        /** From then on it can take on something new. */
        long free = Long.MIN_VALUE / 2;

        Hand(int side, Vector3f home) {
            this.side = side;
            this.home = new Vector3f(home);
        }

        Vector3f over(Vector3f die) {
            float x = die.x + side * ASIDE;
            // Beside the cup it lies on the die and not next to it.
            return new Vector3f(x, HEIGHT + Math.clamp(.5f * (x - INNER), 0, .035f), die.z + .038f);
        }

        boolean busy(long now) {
            return !legs.isEmpty() && now < legs.getLast().start + legs.getLast().time;
        }

        Vector3f at(long now) {
            Leg leg = null;
            for (Leg next : legs) if (leg == null || next.start <= now) leg = next;
            return leg == null ? new Vector3f(home) : leg.at(now);
        }

        /** Drops what was planned from then on and goes there instead. */
        void go(long start, Vector3f to, int time, float lift) {
            // Speed and its change are taken from the way itself, just before.
            Vector3f p = at(start), a = at(start - 4), b = at(start - 8);
            Vector3f speed = new Vector3f(p).sub(a).div(.004f),
                    push = new Vector3f(p).sub(a).sub(a).add(b).div(.004f * .004f);
            if (push.length() > 30) push.normalize(30);
            legs.removeIf(leg -> leg.start >= start || leg.start + leg.time < start - 2000);
            legs.add(new Leg(start, time, p, speed, push, new Vector3f(to), lift));
        }

        /** Rises off the board first and takes its time to lie down again. */
        void goHome(long start, float pace) {
            float way = at(start).distance(home);
            go(start, home, Math.round((620 + 420 * way) * pace), .05f + .09f * way);
        }
    }
}
