package dev.farkle.client;

import org.joml.Vector3f;

import java.util.List;

/**
 * A way to sit at a table: where the hips, the feet and the hands are while there is nothing to do, and what stays of that
 * during a move. Bodies are measured in pixels of the model from the middle of the seat; y is up, z is towards the back.
 *
 * @param floor   on the floor itself, not on a stool or a chair
 * @param height  of the waist above the floor, 0 on a stool
 * @param back    how far the waist is behind the middle of the seat
 * @param turn    of the hips to the owner's left
 * @param lean    how far the back is bent
 * @param bow     how far the head is
 * @param up      how much higher the hips get on the way to something far away, in blocks
 * @param near    how much nearer to the table they get then; from a stool they do that last
 * @param work    both legs during a move, the right one first
 * @param rest    the same with nothing to do
 * @param ready   where the hands lie between two things to do during a move, the right one first
 * @param idle    where they lie with nothing to do
 * @param spot    where the bottom of the pouch is, on the side of the stool or beside them on the floor
 * @param lap     where they lay down and take up what they play for
 */
record Sitting(boolean floor, float height, float back, float turn, float lean, float bow, float up, float near, Leg[] work,
               Leg[] rest, Hand[] ready, Hand[] idle, Vector3f spot, Vector3f lap) {
    /** The heights the feet stand on: the rail of the stool and the floor under a board that lies on it. */
    static final float RAIL = -.7187f, FLOOR = -.125f;
    static final float UNIT = PlayerReach.SCALE / 16;

    /**
     * @param hip   the middle of the hip, from the waist
     * @param ankle from the seat, above what the feet stand on
     * @param knee  the way it points
     * @param play  how far the foot moves now and then out of boredom
     */
    record Leg(Vector3f hip, Vector3f ankle, Vector3f knee, Vector3f play) {
        Leg playing(double x, double y, double z) {
            return new Leg(hip, ankle, knee, at(x, y, z));
        }

        /** That of somebody whose thighs lie on the floor. */
        Leg low() {
            return new Leg(at(hip.x, -1.9, 0), ankle, knee, play);
        }
    }

    /**
     * A place for a hand.
     *
     * @param at  in table space, or the way there from the thigh in pixels
     * @param leg the thigh it lies on: 1 for the right one, -1 for the left one, 0 for none
     * @param way how far along that, 0..1
     */
    record Hand(Vector3f at, int leg, float way) {
    }

    private static Vector3f at(double x, double y, double z) {
        return new Vector3f((float) x, (float) y, (float) z);
    }

    private static Leg leg(double side, Vector3f ankle, Vector3f knee) {
        return new Leg(at(side, -1, 0), ankle, knee, new Vector3f());
    }

    private static Hand on(double x, double y, double z) {
        return new Hand(at(x, y, z), 0, 0);
    }

    private static Hand thigh(int leg, double way, double x, double y, double z) {
        return new Hand(at(x, y, z), leg, (float) way);
    }

    /** One over the other on the edge of the table. */
    private static final Hand[] EDGE = {new Hand(PlayerReach.rest(false), 0, 0), new Hand(PlayerReach.rest(true), 0, 0)};
    private static final Leg RIGHT = leg(2.13, at(3, 1.15, -4.9), at(.15, .5, -1)),
            LEFT = leg(-2.13, at(-3, 1.15, -4.9), at(-.15, .5, -1));

    private static Sitting stool(double turn, double lean, double bow, Leg[] work, Leg[] rest, Hand... idle) {
        return new Sitting(false, 0, 0, (float) turn, (float) lean, (float) bow, PlayerReach.RISE, .22f, work, rest, EDGE, idle,
                at(-.41, -.65, 1.19), at(-.38, -.13, 1.1));
    }

    /** The same with the pouch somewhere else. */
    Sitting with(Vector3f spot) {
        return new Sitting(floor, height, back, turn, lean, bow, up, near, work, rest, ready, idle, spot, lap);
    }

    /** Half turned away, one arm on the table and one foot beside the rail. */
    static final Sitting ASIDE = stool(.5, .05, .12, new Leg[]{RIGHT, LEFT}, new Leg[]{
            leg(2.13, at(1.2, 1.15, -5), at(-.2, .5, -1)),
            leg(-2.13, at(-5.9, 1.4, -3.2), at(-.9, .5, -.7)).playing(-.3, .2, -.9) },
            on(.03, .21, .87), thigh(-1, .9, -.4, 4.6, -.6)).with(at(-.41, -.65, 1.3));
    /** Leaning back, one leg hanging. */
    static final Sitting BACK = stool(0, -.21, .1, new Leg[]{RIGHT, LEFT}, new Leg[]{
            RIGHT, leg(-2.13, at(-2.6, 1.8, -6.8), at(-.2, .9, -.5)).playing(0, .5, -1.3) },
            thigh(1, .5, 2.6, 4.2, -.4), thigh(-1, .5, -2.6, 4.2, -.4));
    /** Bent over the table with both arms on it, the right one beside the cup, the knees wide apart. */
    static final Sitting OVER;
    /** One foot around a leg of the stool. */
    static final Sitting HOOKED;

    static {
        Leg[] wide = {leg(2.13, at(3.6, 1.15, -4.9), at(1, .3, -.8)), leg(-2.13, at(-3.6, 1.15, -4.9), at(-1, .3, -.8)) };
        OVER = stool(0, .34, .02, wide, wide, on(.06, .185, .76), on(-.15, .185, .72));
        Leg hook = leg(2.13, at(6.2, 2.3, -1.6), at(.7, .4, -1));
        HOOKED = stool(0, .037, .17, new Leg[]{hook, LEFT}, new Leg[]{hook, LEFT.playing(0, .5, .1)}, on(.138, .205, .87),
                on(-.152, .205, .88));
    }

    private static Sitting floor(double height, double back, double lean, double bow, double up, double near, Vector3f spot,
                                 Vector3f lap, Leg right, Leg left, Hand... hands) {
        Leg[] legs = {right, left};
        return new Sitting(true, (float) height, (float) back, 0, (float) lean, (float) bow, (float) up, (float) near, legs, legs,
                hands, hands, spot, lap);
    }

    private static final Leg KNEEL_RIGHT = leg(2.13, at(2.3, 2.3, 1.2), at(.1, -.1, -1)),
            KNEEL_LEFT = leg(-2.13, at(-2.3, 2.3, 1.2), at(-.1, -.1, -1));
    private static final Vector3f WIDE = at(-.56, FLOOR, 1.13), NARROW = at(-.44, FLOOR, 1.13);
    /** The legs crossed. */
    static final Sitting CROSSED = floor(4, 1.2, .1, .25, .1, .17, WIDE, at(-.36, .2, 1.14),
            leg(1.1, at(.2, 2, -3.85), at(1, .3, 0)).low(),
            leg(-1.1, at(-2.9, 2, -3.85), at(-1, .3, -.25)).low(), thigh(1, 1, .4, 4, -.6), thigh(-1, 1, -.4, 4.1, -.6));
    /** On both heels. */
    static final Sitting HEELS = floor(6, 0, .03, .25, .07, .22, NARROW, at(-.36, .24, 1.1), KNEEL_RIGHT, KNEEL_LEFT,
            thigh(1, .6, 2.4, 5.1, -1.1), thigh(-1, .6, -2.4, 5.1, -1.1));
    /** One knee up and an arm over it, the other leg on the floor. */
    static final Sitting KNEE_UP = floor(4, 1.2, .12, .22, .1, .17, WIDE, at(-.36, .2, 1.14),
            leg(2.13, at(3.1, 1.2, -3.4), at(.1, 1, 0)).low(),
            leg(-1.1, at(-1.6, 2, -3.8), at(-1, .3, -.2)).low(), thigh(1, 1, 0, 2.7, -2.6), thigh(-1, 1, -.3, 3.9, -.6));
    /** On one knee, the other foot on the floor. */
    static final Sitting ONE_KNEE = floor(6.2, 0, .06, .24, .07, .22, NARROW, at(-.36, .24, 1.1),
            leg(2.13, at(4.2, 1.3, -3), at(.9, .9, -.6)),
            KNEEL_LEFT, thigh(1, .95, 0, 4.4, -.4), thigh(-1, .6, -2.4, 5.1, -1.1));

    static final List<Sitting> STOOL = List.of(ASIDE, BACK, OVER, HOOKED), GROUND = List.of(CROSSED, HEELS, KNEE_UP, ONE_KNEE);

    /**
     * The right leg and the left one.
     *
     * @param rest how far they have settled back with nothing to do, 0..1
     * @param rise see waist
     * @param turn of the hips to the left
     * @param play how far a bored foot is from its place, 0..1
     */
    Limb[] legs(float unit, float rest, float rise, float turn, float play) {
        Limb[] legs = new Limb[2];
        for (int i = 0; i < 2; i++) {
            Leg a = work[i], b = this.rest[i];
            Vector3f hip = new Vector3f(a.hip).lerp(b.hip, rest).mul(unit).rotateY(turn).add(waist(unit, rise));
            Vector3f foot = new Vector3f(a.ankle).lerp(b.ankle, rest);
            // A foot that goes somewhere else is lifted.
            foot.y += 1.4f * a.ankle.distance(b.ankle) * rest * (1 - rest);
            foot.fma(play, b.play).mul(unit).add(0, floor ? FLOOR : RAIL, PlayerReach.SEAT);
            legs[i] = Limb.bent(hip, Limb.within(hip, foot, unit),
                    new Vector3f(a.knee).lerp(b.knee, rest).rotateY(turn - this.turn * rest), unit);
        }
        return legs;
    }

    static Vector3f place(Hand hand, Limb[] legs, float unit) {
        if (hand.leg == 0) return new Vector3f(hand.at);
        Limb leg = legs[hand.leg > 0 ? 0 : 1];
        return new Vector3f(leg.start()).lerp(leg.joint(), hand.way).fma(unit, hand.at);
    }

    /** Where a hand is between two things to do. */
    Vector3f ready(boolean left) {
        return place(ready[left ? 1 : 0], legs(UNIT, 0, 0, 0, 0), UNIT);
    }

    /** @param rise how far they have got up to reach further */
    Vector3f waist(float unit, float rise) {
        float y = floor ? FLOOR + height * unit : PlayerReach.NECK - 12 * unit;
        // First only up, then only forward, and one goes over into the other.
        float last = rise < .6f ? 0 : rise < 1.4f ? (rise - .6f) * (rise - .6f) / 1.6f : rise - 1;
        return new Vector3f(0, y + up * (rise - last), PlayerReach.SEAT + back * unit - near * (floor ? rise : last));
    }
}
