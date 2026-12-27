package dev.farkle.client;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The dice go back into the pouch: the left hand holds its mouth to the board and moves it towards them while the right one
 * sweeps them in with the edge of the palm, then both draw the cord tight. Times in milliseconds since that began,
 * everything in the table space of the owner.
 */
final class PouchReturn {
    private static final int TAKE = 360, FIRST = 700, SWEEP = 680;
    /** Another person takes this much longer for all of it. */
    static final float CALM = Tempo.time(1.35f);
    /** From the middle of the fist to what it pushes, and from there to the middle of a die. */
    private static final float PALM = .075f, HALF = Board.DIE / 2;

    /** One stroke of the hand over some of the dice, and how the pouch is held for it. */
    private record Sweep(Vector3f from, Vector3f to, PouchMotion.Bag bag, float closer, List<Integer> dice) {
        Vector3f way() {
            return new Vector3f(to).sub(from).setComponent(1, 0).normalize();
        }

        /** Where the pouch is held when the hand has made this much of its way, 0..1. */
        PouchMotion.Bag bag(float stroke) {
            return bag.moved(bag.turn().transform(new Vector3f(0, 1, 0)).setComponent(1, 0).normalize()
                    .mul(closer * Ease.soft(stroke, .3f, 1)));
        }
    }

    /** How far from the hand a die lies, how many are between them, and into which part of the mouth it goes. */
    private record Lane(int sweep, float start, int before, float side) {
    }

    private final List<Sweep> sweeps = new ArrayList<>();
    private final Vector3f[] rests;
    private final Lane[] lanes;
    /** The way back to the next stroke. */
    private final int again;
    /** The last die is in; the pouch stands; it is tied; it is at the belt; all is done. */
    private final int in, up, tied, belt;
    final int duration;

    /** @param rests where the dice lie that go into the pouch, null for one that does not */
    PouchReturn(Vector3f[] rests) {
        this(rests, 460, 640, 320);
    }

    /** By a seat the pouch is further away than on a belt. */
    static PouchReturn toSeat(Vector3f[] rests) {
        return new PouchReturn(rests, 580, 1080, 700);
    }

    /**
     * @param way  how long the pouch takes from the board to its place
     * @param free and the hand from there to its own
     */
    private PouchReturn(Vector3f[] rests, int again, int way, int free) {
        this.rests = rests;
        this.again = again;
        lanes = new Lane[rests.length];
        float middle = PouchMotion.PLACE.z;
        add(new Vector3f(.42f, .085f, .7f), new Vector3f(-.455f, .085f, .665f),
                PouchMotion.Bag.lying(new Vector3f(-.5f, PouchMotion.LIES, .4f), -1), .1f, .5f, 9);
        add(new Vector3f(.37f, .062f, middle + .13f), new Vector3f(-.24f, .062f, middle + .1f),
                PouchMotion.Bag.lying(new Vector3f(-.61f, PouchMotion.LIES, middle + .1f), 0), .3f, middle - .06f, .5f);
        add(new Vector3f(.37f, .062f, middle - .17f), new Vector3f(-.13f, .062f, middle + .05f),
                PouchMotion.Bag.lying(new Vector3f(-.6f, PouchMotion.LIES, middle + .04f), 0), .43f, -9, middle - .06f);
        in = sweeps.isEmpty() ? FIRST : end(sweeps.size() - 1);
        up = in + 340;
        tied = up + 300;
        belt = tied + way;
        duration = belt + free;
    }

    private void add(Vector3f from, Vector3f to, PouchMotion.Bag bag, float closer, float near, float far) {
        var dice = new ArrayList<Integer>();
        for (int i = 0; i < rests.length; i++) if (rests[i] != null && rests[i].z >= near && rests[i].z < far) dice.add(i);
        if (dice.isEmpty()) return;
        var sweep = new Sweep(from, to, bag, closer, dice);
        Vector3f way = sweep.way(), across = new Vector3f(-way.z, 0, way.x),
                mouth = bag.point(new Vector3f(PouchMotion.MOUTH)).sub(from);
        // Dice that lie one behind the other are pushed as a line.
        dice.sort(Comparator.comparingDouble(i -> new Vector3f(rests[i]).sub(from).dot(way)));
        for (int n = 0; n < dice.size(); n++) {
            Vector3f p = new Vector3f(rests[dice.get(n)]).sub(from);
            float side = p.dot(across);
            int before = 0;
            for (int k = 0; k < n; k++) if (Math.abs(new Vector3f(rests[dice.get(k)]).sub(from).dot(across)
                    - side) < HALF) before++;
            lanes[dice.get(n)] = new Lane(sweeps.size(), p.dot(way), before,
                    Math.clamp(side - mouth.dot(across), -.13f, .13f) * .22f);
        }
        sweeps.add(sweep);
    }

    private int start(int sweep) {
        return FIRST + sweep * (SWEEP + again);
    }

    private int end(int sweep) {
        return start(sweep) + SWEEP;
    }

    int sweeps() {
        return sweeps.size();
    }

    /** When the hand begins with this stroke, and when the cord is drawn. */
    int stroke(int sweep) {
        return start(sweep);
    }

    int drawn() {
        return up + 60;
    }

    /** They sit down again once the pouch is tied. */
    float rise(float s) {
        return 1 - Ease.soft(s, tied, duration - 60);
    }

    // --- the pouch ---

    /** The moment of the opening that looks like this one, once the pouch is tied. */
    float opening(float s, PouchMotion.Home home) {
        return s < belt ? Mth.lerp(Math.max(0, (s - tied) / (belt - tied)), home.set(), home.from())
                : home.from() * (1 - (s - belt) / (duration - belt));
    }

    PouchMotion.Bag bag(float s) {
        return bag(s, PouchMotion.HIP);
    }

    PouchMotion.Bag bag(float s, PouchMotion.Home home) {
        if (s >= tied) return PouchMotion.bag(Math.max(home.from(), opening(s, home)), home).with(0, 0);
        float full = 0;
        for (int i = 0; i < sweeps.size(); i++) full += Ease.soft(s, start(i) + 200, end(i)) / sweeps.size();
        if (sweeps.isEmpty()) full = 1;
        var at = PouchMotion.bag(PouchMotion.READY);
        for (int i = 0; i < sweeps.size(); i++) {
            at = at.towards(sweeps.get(i).bag, i == 0 ? Ease.soft(s, TAKE - 20, FIRST - 50)
                    : Ease.soft(s, end(i - 1), start(i) - 50),
                    .04f);
            if (s >= start(i) - 40) at = sweeps.get(i).bag(stroke(i, s));
        }
        at = at.towards(PouchMotion.standing(), Ease.soft(s, in, up), .1f);
        return at.with(1 - Ease.soft(s, up + 20, tied - 20), (1 - full) * Mth.lerp(Ease.soft(s, TAKE, FIRST), 1, .45f));
    }

    // --- the hands ---

    Vector3f left(float s, Vector3f rest, Grip.Arms arms) {
        return left(s, rest, arms, PouchMotion.HIP);
    }

    Vector3f left(float s, Vector3f rest, Grip.Arms arms, PouchMotion.Home home) {
        if (s < TAKE) return PouchMotion.go(rest, holding(bag(TAKE), arms), s, 0, TAKE, .1f);
        var bag = bag(Math.min(s, belt), home);
        if (s < belt) return holding(bag, arms).lerp(PouchMotion.neck(bag, true, arms), Ease.soft(s, in + 40, up));
        return PouchMotion.go(PouchMotion.neck(bag, true, arms), rest, s, belt, duration, .06f);
    }

    // From behind, where the other hand does not come to.
    private static Vector3f holding(PouchMotion.Bag bag, Grip.Arms arms) {
        return arms == Grip.Arms.OWN ? PouchMotion.top(bag, arms) : PouchMotion.side(bag, arms, new Vector3f(-.7f, .7f, 0));
    }

    Vector3f right(float s, Vector3f rest, Grip.Arms arms) {
        Vector3f from = rest;
        int since = 0;
        for (int i = 0; i < sweeps.size(); i++) {
            var sweep = sweeps.get(i);
            if (s < start(i)) return PouchMotion.go(from, sweep.from, s, since, start(i), .13f);
            if (s < end(i)) return new Vector3f(sweep.from).lerp(sweep.to, stroke(i, s));
            from = sweep.to;
            since = end(i);
        }
        if (s < up) return PouchMotion.go(from, PouchMotion.neck(bag(up), false, arms), s, since, up, .1f);
        if (s < tied) {
            return PouchMotion.neck(bag(s), false, arms)
                    .add(new Vector3f(.07f, .01f, .04f).mul(4 * Ease.soft(s, up, tied) * (1 - Ease.soft(s, up, tied))));
        }
        return PouchMotion.go(PouchMotion.neck(bag(tied), false, arms), rest, s, tied, duration - 100, .05f);
    }

    private float stroke(int sweep, float s) {
        return Ease.soft(s, start(sweep) - 40, end(sweep));
    }

    // --- the dice ---

    /** How much of its way to the mouth it has been pushed, how far behind the mouth it is already, and where it goes in. */
    private float[] way(int i, float s) {
        Lane lane = lanes[i];
        var sweep = sweeps.get(lane.sweep);
        Vector3f way = sweep.way();
        float stroke = s < start(lane.sweep) - 40 ? 0 : stroke(lane.sweep, s);
        float reach = new Vector3f(sweep.to).sub(sweep.from).setComponent(1, 0).length();
        // How far it has been pushed, and how far it is to the mouth, which comes to meet it.
        float pushed = Math.max(0, reach * stroke + PALM + HALF + lane.before * Board.DIE - lane.start);
        Vector3f mouth = sweep.bag(stroke).point(new Vector3f(PouchMotion.MOUTH)).add(-way.z * lane.side, 0, way.x * lane.side);
        float ahead = new Vector3f(mouth).sub(sweep.from).dot(way) - lane.start, left = Math.max(.07f, ahead);
        // One that lies beside the mouth from the beginning waits until the pouch or the hand comes to it.
        float beside = Math.max(0,
                lane.start - new Vector3f(sweep.bag.point(new Vector3f(PouchMotion.MOUTH))).sub(sweep.from).dot(way));
        float past = -ahead - beside - (beside > 0 ? .04f : 0);
        return new float[]{Math.min(1, pushed / left), Math.max(pushed - left, past), mouth.x, mouth.z, -way.z * lane.side,
                way.x * lane.side};
    }

    /** 0 = on the board, 1 = at its place in the pouch. */
    float inside(int i, float s) {
        return Ease.soft(way(i, s)[1], -.04f, .16f);
    }

    /** @return where this die is, and in w its size compared to one on the board */
    Vector4f die(int i, float s) {
        // Blends nearby moments, so that it slips over the lip without a jerk.
        return at(i, s).mul(.4f).fma(.3f, at(i, s - 36)).fma(.3f, at(i, s + 36));
    }

    private Vector4f at(int i, float s) {
        float[] way = way(i, s);
        // One that lies close to the mouth waits until the pouch is held to the board there.
        float held = Ease.soft(s, start(lanes[i].sweep) - 60, start(lanes[i].sweep) + 160),
                size = Mth.lerp(held * Ease.soft(way[1], -.2f, -.05f), 1, PouchMotion.PACKED);
        Vector3f p = new Vector3f(rests[i]).lerp(new Vector3f(way[2], rests[i].y, way[3]), way[0]);
        p.y = rests[i].y * size;
        // Over the lip in the middle of the mouth, then down into the belly.
        var bag = bag(s);
        Vector3f door = bag.point(new Vector3f(0, PouchMotion.HEM + .02f, 0)).add(way[4], 0, way[5]);
        door.y = Math.min(door.y, .054f);
        p.lerp(door, held * Ease.soft(way[1], -.22f, -.04f));
        return new Vector4f(p.lerp(bag.point(PouchMotion.heap(i)), inside(i, s)), size);
    }

    /** @param lies how this die is turned where the hand finds it */
    Quaternionf turned(int i, float s, Quaternionf lies) {
        return new Quaternionf(lies)
                .slerp(PouchMotion.heaped(bag(s), i), Ease.soft(s, start(lanes[i].sweep) - 60, start(lanes[i].sweep) + 160)
                * Ease.soft(way(i, s)[1], -.22f, -.06f));
    }

    /** When this die drops into the pouch. */
    int falls(int i) {
        int a = start(lanes[i].sweep) - 40, b = end(lanes[i].sweep);
        while (b - a > 4) {
            int m = (a + b) / 2;
            if (die(i, m).w < .8f) b = m;
            else a = m;
        }
        return b;
    }
}
