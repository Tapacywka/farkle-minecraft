package dev.farkle.client;

import dev.farkle.DicePouch;
import dev.farkle.table.Pouch;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.Comparator;
import java.util.stream.IntStream;

/**
 * The dice pouch before a match: taken from the belt and set down, its neck pulled open with both hands, tipped over so
 * that the dice pour out onto the board, shaken and laid aside. The pouch, the dice and both hands follow one clock, in
 * milliseconds of opening; everything is in the table space of its owner. See PouchReturn for the way back.
 */
final class PouchMotion {
    /** The hand is at the belt; the pouch stands on the board; all lies still. */
    static final int GRAB = 300, SET = 840, READY = 2980;
    /** A calm person takes this much longer for it than the figures here say. */
    static final float PACE = 1.25f;
    /** Another person reaches for it and brings it to the table in so many milliseconds, and then takes this much longer. */
    private static final int REACH = Tempo.ms(820), BRING = Tempo.ms(1950);
    private static final float CALM = Tempo.time(1.45f);
    /** Both hands are at the neck; it is open; the left one has the pouch from above; dice fall out of it; it lies aside. */
    static final int NECK = 1020, OPEN = 1360, GRIP = 1550, POUR = 1800, LAID = 2650;
    static final float HALF = Board.DIE / 2;
    /** How high the pouch is up to its hem. */
    static final float HEM = .3125f;
    /** How large it is by a seat, compared to that. On the board all the dice have to fit into it. */
    static final float SMALL = .65f;
    /** Where its shoulder begins, and from its middle to the side of the belly and to that of the hem, tied and open. */
    private static final float SHOULDER = HEM * 9.5f / 16, SIDE = HEM * 7 / 16, TIED_HEM = HEM * 4.5f / 16,
            OPEN_HEM = HEM * 7.5f / 16;
    /** Just inside the hem, and how high the middle of the belly is while the hem lies on the board. */
    static final Vector3f MOUTH = new Vector3f(0, HEM - .012f, 0);
    static final float LIES = .146f;
    /** The middle of the dice on the board. */
    static final Vector3f PLACE = new Vector3f(-.07f, 0, .2f);
    static final Vector3f BELT = new Vector3f(-.37f, -.33f, 1.19f);
    /** Somebody who sees their own hands does not see their belt. */
    static final Home HIP = new Home(BELT, .5f, .3f, GRAB, SET, 40);
    private static final Vector3f STAND = new Vector3f(-.36f, 0, .32f);
    // The belly of the pouch: it turns around this point.
    private static final Vector3f BELLY = new Vector3f(0, .1f, 0);
    private static final Vector3f OVER = new Vector3f(-.44f, .32f, .3f), ASIDE = new Vector3f(-.61f, .103f, .43f);
    private static final float PITCH = .148f;
    /** The size of packed dice, compared to those on the board. */
    static final float PACKED = .68f;
    private static final Vector3f[] SPOTS = spots();
    /** Which die falls out as the how manieth, those for the row counted after the others. */
    private final int[] order;
    private static final int SLIDE = 90, FLIGHT = 500;

    PouchMotion(int count) {
        order = new int[count + Pouch.ROW];
        // Those that roll back under the pouch go first.
        var sorted = IntStream.range(0, order.length).boxed()
                .sorted(Comparator.comparingDouble(i -> (i < count ? spot(i) : row(i - count)).x + .12 * Math.sin(5 * i)))
                .toList();
        for (int n = 0; n < order.length; n++) order[sorted.get(n)] = n;
    }

    // The densest layout of a round, from its middle outwards; of equally distant places the nearer ones come first.
    private static Vector3f[] spots() {
        return IntStream.range(0, 49).mapToObj(n -> new Vector3f(PITCH * (n % 7 - 3 + .5f * Math.floorMod(n / 7 - 3, 2)), HALF,
                        PITCH * .866f * (n / 7 - 3)))
                .sorted(Comparator.comparingDouble(p -> Math.hypot(p.x, p.z) - .012 * p.z + 1e-4 * p.x))
                .limit(DicePouch.CAPACITY).map(p -> p.add(PLACE.x, 0, PLACE.z)).toArray(Vector3f[]::new);
    }

    /** Where a die of the collection lies on the board. */
    static Vector3f spot(int i) {
        return new Vector3f(SPOTS[i]);
    }

    /** The six dice for the match lie along the edge, between the others and the owner. */
    static Vector3f row(int i) {
        return new Vector3f((i - 2.5f) * .165f - .14f, HALF, (float) Board.KEPT_ROW);
    }

    /** The moment of the opening after so many milliseconds. @param outside whether another person does it */
    static float moment(float ms, boolean outside) {
        if (!outside) return ms / PACE;
        Home seat = Home.seat(BELT);
        return ms < REACH ? ms * seat.from / REACH : ms < BRING ? Mth.map(ms, REACH, BRING, seat.from, seat.set)
                : seat.set + (ms - BRING) / CALM;
    }

    /** The other way round: the milliseconds until this moment. */
    static int ms(float moment, boolean outside) {
        if (!outside) return Math.round(moment * PACE);
        Home seat = Home.seat(BELT);
        return Math.round(moment < seat.from ? moment * REACH / seat.from : moment < seat.set ? Mth.map(moment, seat.from, seat.set,
                REACH, BRING) : BRING + (moment - seat.set) * CALM);
    }

    // --- the pouch ---

    /**
     * Where the pouch is before and after.
     *
     * @param at   the middle of its bottom
     * @param size how large it is seen there
     * @param high how high it is carried
     * @param from when it is lifted from there
     * @param set  when it stands on the board
     * @param lift how long it is only lifted before it goes over the edge of the table
     */
    record Home(Vector3f at, float size, float high, int from, int set, int lift) {
        /** By the seat of somebody else, where it can be seen all the time. Their elbow stays low. */
        static Home seat(Vector3f spot) {
            return new Home(spot, SMALL, .13f, GRAB + 50, SET + 120, 150);
        }
    }

    /**
     * How the pouch is held.
     *
     * @param at    the middle of its bottom
     * @param size  it grows as it comes out from behind the hip
     * @param loose 0 = tied, 1 = its mouth is open
     * @param empty how limp it is, 0..1
     * @param flat  how high it still is where it lies
     */
    record Bag(Vector3f at, Quaternionf turn, float size, float loose, float empty, float flat) {
        /** @param tip how far it is tipped over towards the dice, @param yaw the way its mouth looks then, in radians */
        static Bag around(Vector3f belly, float tip, float yaw, float loose, float empty, float flat) {
            var turn = new Quaternionf().rotationY(yaw).rotateZ(-tip);
            return new Bag(new Vector3f(belly).sub(new Vector3f(BELLY).rotate(turn).mul(1, flat, 1)), turn, 1, loose, empty,
                    flat);
        }

        /** On its side, with the mouth at the board. */
        static Bag lying(Vector3f belly, float yaw) {
            return around(belly, 1.6f, yaw, 1, .4f, .96f);
        }

        Vector3f point(Vector3f p) {
            return p.mul(size).rotate(turn).mul(1, flat, 1).add(at);
        }

        /** How large its model is drawn. The fewer dice there are in it, the further it sinks in. */
        Vector3f shape() {
            float wide = 1 - .06f * empty;
            return new Vector3f(wide, 1 - .1f * empty, wide).mul(size);
        }

        /** Moves a hand out of the leather, away from the belly and from the hem. At the belt it simply hangs in the hand. */
        private Vector3f outside(Vector3f hand, boolean left, Grip.Arms arms) {
            Vector3f way = arms.way(hand, left), clear = new Vector3f(hand).fma(arms.past(), way);
            for (int part = 0; part < 2; part++) {
                float low = part * SHOULDER, high = part == 0 ? SHOULDER : HEM;
                float wide = part == 0 ? SIDE : Mth.lerp(loose, TIED_HEM, OPEN_HEM);
                Matrix4f box = new Matrix4f().translate(point(new Vector3f(0, (low + high) / 2, 0))).rotate(turn);
                Grip.clear(box, new Vector3f(wide, (high - low) / 2, wide).mul(size), way, clear, arms.half());
            }
            return hand.lerp(clear.fma(-arms.past(), way), Ease.smooth(1.1f - at.z, 0, .4f));
        }

        Bag with(float loose, float empty) {
            return new Bag(at, turn, size, loose, empty, flat);
        }

        Bag moved(Vector3f by) {
            return new Bag(new Vector3f(at).add(by), turn, size, loose, empty, flat);
        }

        /** Turned over around its belly on the way from one place to another. */
        Bag towards(Bag next, float u, float arc) {
            if (u <= 0) return this;
            Vector3f from = point(new Vector3f(BELLY)), to = next.point(new Vector3f(BELLY));
            Vector3f belly = from.lerp(to, u).add(0, 4 * arc * u * (1 - u), 0);
            var way = new Quaternionf(turn).slerp(next.turn, u);
            float high = Mth.lerp(u, flat, next.flat);
            return new Bag(belly.sub(new Vector3f(BELLY).rotate(way).mul(1, high, 1)), way, 1, Mth.lerp(u, loose, next.loose),
                    Mth.lerp(u, empty, next.empty), high);
        }
    }

    static Bag standing() {
        return new Bag(new Vector3f(STAND), new Quaternionf(), 1, 1, 0, 1);
    }

    static Bag bag(float t) {
        return bag(t, HIP);
    }

    static Bag bag(float t, Home home) {
        float loose = Ease.soft(t, NECK, OPEN), empty = Ease.soft(t, POUR + 40, 2360);
        if (t >= GRIP) {
            // Two short shakes bring out the last of them.
            float shake = .16f * Mth.sin((t - 1930) / 190f * Mth.TWO_PI) * Ease.soft(t, 1900, 1990)
                    * (1 - Ease.soft(t, 2230, 2330));
            var pour = Bag.around(new Vector3f(OVER).add(0, .1f * shake, .05f * Mth.sin((t - POUR) / 500f * Mth.PI)),
                    2.05f + shake, 0, 1, empty, 1);
            var aside = Bag.around(ASIDE, 1.62f, .85f, 1, 1, .7f);
            return standing().towards(pour, Ease.soft(t, GRIP, 1890), .02f).towards(aside, Ease.soft(t, 2330, LAID), .09f)
                    .with(1, empty);
        }
        float up = Ease.soft(t, home.from, home.from + (home.set - home.from) * .61f),
                over = Ease.soft(t, home.from + home.lift, home.set),
                down = Ease.soft(t, home.set - 230, home.set);
        Vector3f at = new Vector3f(home.at).lerp(STAND, over);
        at.y = Mth.lerp(up, home.at.y, home.high) * (1 - down);
        float swing = 4 * over * (1 - over);
        return new Bag(at, new Quaternionf().rotateX(.34f * swing * (1 - down)).rotateZ(-.16f * swing),
                Mth.lerp(Ease.soft(t, home.from, home.from + 230), home.size, 1), loose, 0, 1);
    }

    // --- the hands ---

    static Vector3f go(Vector3f from, Vector3f to, float t, float a, float b, float arc) {
        float u = Ease.soft(t, a, b);
        return new Vector3f(from).lerp(to, u).add(0, 4 * arc * u * (1 - u), 0);
    }

    /** A hand that holds the hem from its side. */
    static Vector3f neck(Bag bag, boolean left, Grip.Arms arms) {
        float out = Mth.lerp(bag.loose, TIED_HEM, OPEN_HEM) + .012f;
        return bag.outside(bag.point(new Vector3f(left ? -out : out, .86f * HEM, .01f)), left, arms);
    }

    /** A hand that holds the belly from the side that comes to lie on top. */
    static Vector3f top(Bag bag, Grip.Arms arms) {
        if (arms == Grip.Arms.OWN) return bag.outside(bag.point(new Vector3f(-.165f, .1f, .02f)), true, arms);
        // Another person takes it from their own side, however it is turned, and so their arm stays below their face.
        return side(bag, arms, new Vector3f());
    }

    /** @param off how much further around than on the shortest way it is held */
    static Vector3f side(Bag bag, Grip.Arms arms, Vector3f off) {
        Vector3f belly = bag.point(new Vector3f(BELLY)), way = arms.way(belly, true);
        return belly.fma(SIDE + .01f, new Vector3f(off).sub(way).normalize()).fma(-arms.past(), way);
    }

    /** The left hand carries the pouch, pulls it open, tips it over and lays it aside; it starts and ends at rest. */
    static Vector3f left(float t, Vector3f rest, Grip.Arms arms) {
        return left(t, rest, arms, HIP);
    }

    static Vector3f left(float t, Vector3f rest, Grip.Arms arms, Home home) {
        if (t < home.from) return go(rest, neck(bag(home.from, home), true, arms), t, 0, home.from, .1f);
        if (t < LAID) return neck(bag(t, home), true, arms).lerp(top(bag(t), arms), Ease.soft(t, OPEN - 20, GRIP + 60));
        return go(top(bag(LAID), arms), rest, t, LAID, READY, .04f);
    }

    /** The right hand helps to open the neck. */
    static Vector3f right(float t, Vector3f rest, Grip.Arms arms) {
        if (t < NECK) return go(rest, neck(bag(NECK), false, arms), t, NECK - 420, NECK, .06f);
        if (t < OPEN) return neck(bag(t), false, arms);
        return go(neck(bag(OPEN), false, arms), rest, t, OPEN + 20, OPEN + 440, .06f);
    }

    /** They get up from the seat to reach the far side of the dice, 0..1. */
    static float rise(float t) {
        return Ease.soft(t, GRAB + 40, SET - 60);
    }

    // --- the dice ---

    /** Where a die lies in the pouch: few find room at the narrow bottom, the others lie around them in the belly. */
    static Vector3f heap(int i) {
        float y = i % 4 == 0 ? .047f : i % 4 == 1 ? .076f : .104f, r = i % 4 == 0 ? .02f : .05f;
        return new Vector3f(r * Mth.cos(2.4f * i), y, r * Mth.sin(2.4f * i));
    }

    /** A die in the pouch turns with it. */
    static Quaternionf heaped(Bag bag, int i) {
        return new Quaternionf(bag.turn).rotateY(.1f * Mth.sin(3 * i)).rotateZ(Mth.HALF_PI);
    }

    /** Whether the open mouth lets the dice inside be seen. */
    static boolean visible(Bag bag) {
        return bag.loose > .06f;
    }

    private float start(int i) {
        return POUR + 440f * order[i] / Math.max(1, order.length - 1);
    }

    /** When this die comes to rest. */
    int landing(int i) {
        return Math.round(start(i)) + SLIDE + FLIGHT;
    }

    static float size(float t, float start) {
        return Mth.lerp(Ease.soft(t, start, start + SLIDE + 160), PACKED, 1);
    }

    /** How large this die is drawn. */
    float size(float t, int i) {
        return size(t, start(i));
    }

    /**
     * Where a die is on its way out of the pouch, and how far it still has to turn over.
     *
     * @param i    a place of the collection, or its size plus a place of the row
     * @param rest where this die ends up
     * @return the position, and in w the angle left to roll along its way
     */
    Vector4f die(int i, float t, Vector3f rest) {
        float start = start(i), out = start + SLIDE;
        var heap = heap(i);
        if (t <= start) return new Vector4f(bag(t).point(heap), 0);
        float side = (i % 3 - 1) * .045f;
        Vector3f lip = new Vector3f(side * .4f, HEM, side);
        if (t < out) return new Vector4f(bag(t).point(heap.lerp(lip, (t - start) / SLIDE)), 0);
        Vector3f from = bag(out).point(lip);
        float u = Math.min(1, (t - out) / FLIGHT), along = 1 - (1 - u) * (1 - u) * (1 - .35f * u);
        Vector3f p = new Vector3f(from).lerp(rest, along);
        float way = (float) Math.hypot(rest.x - from.x, rest.z - from.z);
        float angle = (1 - along) * Math.round(way / Board.DIE + 1) * Mth.HALF_PI, size = size(t, i);
        // It falls, hops once and rolls out.
        float fall = u / .34f, hop = Math.clamp((u - .34f) / .3f, 0, 1);
        float high = fall < 1 ? (from.y - rest.y) * (1 - fall * fall) : .045f * 4 * hop * (1 - hop);
        float corner = size * HALF * (Math.abs(Mth.sin(angle)) + Math.abs(Mth.cos(angle)));
        p.y = Math.max(rest.y + high, corner);
        return new Vector4f(p, angle);
    }

    /** @param lies how this die is turned where it ends up */
    Quaternionf turned(int i, float t, Vector3f rest, Quaternionf lies) {
        float out = left(i);
        if (t <= out) return heaped(bag(t), i);
        return heaped(bag(out), i).slerp(new Quaternionf(lies).premul(rolling(rest, die(i, t, rest).w)),
                Ease.soft(t, out, out + .4f * FLIGHT));
    }

    /** When this die has left the mouth. */
    float left(int i) {
        return start(i) + SLIDE;
    }

    /** The turn of a die that rolls from the pouch towards its place. */
    static Quaternionf rolling(Vector3f rest, float angle) {
        Vector3f way = new Vector3f(rest).sub(OVER.x + .14f, 0, OVER.z).setComponent(1, 0);
        if (angle == 0 || way.lengthSquared() < 1e-6f) return new Quaternionf();
        way.normalize();
        return new Quaternionf().rotationAxis(-angle, way.z, 0, -way.x);
    }

    /**
     * A die of the pouch changes places with an ordinary one, which is held clear until the other wrist has withdrawn. Taken
     * back, both go the same ways.
     *
     * @param pace above 1 for somebody who takes more time
     */
    record Exchange(int special, int ordinary, int place, long start, boolean taking, float pace) {
        static final int END = 1700;
        static final float CALM = Tempo.time(1.85f);
        private static final int HOUSE_UP = 290, PERSONAL_UP = 380, PERSONAL_DOWN = 930, HOUSE_DOWN = 1400;

        // A longer reach takes more time.
        int duration() {
            return Math.round(pace * (1700 + 420 * spot(special).distance(row(place))));
        }

        boolean active(long now) {
            return now - start < duration();
        }

        private int millis(int phase) {
            return Math.round(phase * (float) duration() / END);
        }

        boolean left(boolean personal) {
            return personal == (spot(special).x < row(place).x);
        }

        int pickup(boolean personal) {
            return millis(taking ? (personal ? PERSONAL_UP : HOUSE_UP) : END - (personal ? PERSONAL_DOWN : HOUSE_DOWN));
        }

        int drop(boolean personal) {
            return millis(taking ? (personal ? PERSONAL_DOWN : HOUSE_DOWN) : END - (personal ? PERSONAL_UP : HOUSE_UP));
        }

        private int time(long now) {
            int span = duration();
            long age = taking ? now - start : start + span - now;
            return (int) Math.round(age * (double) END / span);
        }

        float amount(boolean personal, long now) {
            int t = time(now);
            return personal ? Ease.soft(t, PERSONAL_UP, PERSONAL_DOWN) : Ease.soft(t, 720, HOUSE_DOWN);
        }

        Vector3f position(boolean personal, long now) {
            int t = time(now);
            float side = left(personal) ? -1 : 1;
            var top = spot(special);
            var low = row(place);
            if (personal) {
                float travel = Ease.soft(t, PERSONAL_UP + 50, PERSONAL_DOWN - 50);
                float rise = Ease.soft(t, PERSONAL_UP, PERSONAL_UP + 190)
                        * (1 - Ease.soft(t, PERSONAL_DOWN - 190, PERSONAL_DOWN));
                float arc = 4 * travel * (1 - travel);
                return top.lerp(low, travel).add(.054f * side * arc, .142f * rise + .048f * arc, 0);
            }
            float rise = Ease.soft(t, HOUSE_UP, 490) * (1 - Ease.soft(t, 1190, HOUSE_DOWN));
            float held = Ease.soft(t, 380, 700) * (1 - Ease.soft(t, 830, 1220));
            float advance = Ease.soft(t, 850, 1320);
            return low.lerp(top, advance)
                    .add(.152f * side * held, .128f * rise + .047f * 4 * advance * (1 - advance), -.051f * held);
        }

        Vector3f wrist(boolean personal, long now, Vector3f rest) {
            boolean left = left(personal);
            int t = time(now);
            float w = personal ? Ease.soft(t, 0, PERSONAL_UP) * (1 - Ease.soft(t, PERSONAL_DOWN, 1290))
                    : Ease.soft(t, 0, HOUSE_UP) * (1 - Ease.soft(t, HOUSE_DOWN, END));
            Vector3f target = position(personal, now).add(left ? -.104f : .104f, .096f, .019f);
            return new Vector3f(rest).lerp(target, w).add(0, .65f * w * (1 - w), 0);
        }
    }
}
