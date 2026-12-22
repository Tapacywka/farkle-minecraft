package dev.farkle.client;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Comparator;
import java.util.stream.IntStream;

/**
 * The dice pouch before a match: taken from the belt, set down, untied and spread out with both hands. Putting it away
 * is the same motion backwards. The leather, the dice on it and both hands follow one clock, in milliseconds of
 * opening; everything is in the table space of its owner.
 */
final class PouchMotion {
    /** The hand is at the belt; the pouch stands on the board; both hands let the hem go; all lies still. */
    static final int GRAB = 300, SET = 840, SPREAD = 1760, READY = 2080;
    /** A calm person takes this much longer for it than the figures here say. */
    static final float PACE = 1.4f;
    /** Milliseconds until it is open, and for putting it away. */
    static final int OPENING = Math.round(READY * PACE), AWAY = 2850;
    private static final int KNOT = 900, UNTIED = 1090, HEM = 1240, LET_GO = 1560;
    static final float HALF = FarkleSession.DIE / 2, FLOOR = HALF + Leather.THICK;
    static final Vector3f PLACE = new Vector3f(-.07f, 0, .20f);
    private static final Vector3f BELT = new Vector3f(-.37f, -.33f, 1.19f);
    /** The hands take the hem on both sides, nearer to their owner than its middle. */
    private static final float LEFT = 2.52f, RIGHT = .62f;
    private static final float PITCH = .148f;
    /** Dice are drawn a little smaller while they are packed: a pouch of this size could not hold them all. */
    private static final float PACKED = .72f;
    private static final int ORDINARY = 6;
    private static final Vector3f[] SPOTS = spots();

    final int count;
    private final int top;

    PouchMotion(int count) {
        this.count = count;
        top = count == 0 ? 0 : layer(count - 1) + 1;
    }

    static float ease(float t, float a, float b) {
        float u = Math.clamp((t - a) / (b - a), 0, 1);
        return u * u * u * (10 + u * (6 * u - 15));
    }

    /** The moment of the opening that is shown this long after the owner began to put the pouch away. */
    static int backwards(int ms) {
        return Math.round(READY - ms * (float) READY / AWAY);
    }

    // The densest layout of a round, from its middle outwards; of equally distant places the nearer ones come first.
    private static Vector3f[] spots() {
        return IntStream.range(0, 49).mapToObj(n -> new Vector3f(PITCH * (n % 7 - 3 + .5f * Math.floorMod(n / 7 - 3, 2)), FLOOR,
                        PITCH * .866f * (n / 7 - 3)))
                .sorted(Comparator.comparingDouble(p -> Math.hypot(p.x, p.z) - .012 * p.z + 1e-4 * p.x))
                .limit(dev.farkle.DicePouch.CAPACITY).map(p -> p.add(PLACE.x, 0, PLACE.z)).toArray(Vector3f[]::new);
    }

    /** Where a die of the collection lies on the leather. */
    static Vector3f spot(int i) {
        return new Vector3f(SPOTS[i]);
    }

    /** The six dice for the match lie along the edge, between the leather and the owner. */
    static Vector3f row(int i) {
        return new Vector3f((i - 2.5f) * .165f - .14f, HALF, (float) FarkleSession.KEPT_ROW);
    }

    /** How far the leather is open: untied first, then spread. */
    static float open(float t) {
        return .15f * ease(t, KNOT + 20, UNTIED + 60) + .85f * ease(t, UNTIED + 60, SPREAD);
    }

    /** The bag: the middle of its bottom, its swing and its size, as it comes out from behind the hip. */
    record Bag(Vector3f at, Quaternionf turn, float size) {
        Vector3f point(Vector3f p) {
            return p.mul(size).rotate(turn).add(at);
        }
    }

    static Bag bag(float t) {
        float up = ease(t, GRAB, GRAB + 330), over = ease(t, GRAB + 40, SET), down = ease(t, SET - 230, SET);
        Vector3f at = new Vector3f(BELT).lerp(PLACE, over);
        at.y = Mth.lerp(up, BELT.y, .30f) * (1 - down);
        float swing = 4 * over * (1 - over);
        return new Bag(at, new Quaternionf().rotateX(.34f * swing * (1 - down)).rotateZ(-.16f * swing),
                Mth.lerp(ease(t, GRAB - 40, GRAB + 190), .5f, 1));
    }

    private static Vector3f go(Vector3f from, Vector3f to, float t, float a, float b, float arc) {
        float u = ease(t, a, b);
        return new Vector3f(from).lerp(to, u).add(0, 4 * arc * u * (1 - u), 0);
    }

    private static Vector3f hold(float t, float angle) {
        float open = open(t);
        Vector3f p = Leather.hem(angle, open);
        float out = .075f - .03f * open;
        return bag(t).point(p.add(out * Mth.cos(angle), .035f, out * Mth.sin(angle)));
    }

    /** The left hand carries the pouch and holds its hem; it starts and ends at the given place of rest. */
    static Vector3f left(float t, Vector3f rest) {
        if (t < GRAB) return go(rest, hold(GRAB, LEFT), t, 0, GRAB, .10f);
        return back(hold(Math.min(t, LET_GO), LEFT), rest, t);
    }

    // Lifted off the hem at once: the last dice still roll by below.
    private static Vector3f back(Vector3f from, Vector3f rest, float t) {
        float up = ease(t, LET_GO, LET_GO + 170) * (1 - ease(t, READY - 260, READY));
        return go(from, rest, t, LET_GO + 60, READY, 0).add(0, .21f * up, 0);
    }

    /** The right hand undoes the cord, then helps to spread the leather. Putting away, it draws the cord tight. */
    static Vector3f right(float t, Vector3f rest, boolean away) {
        Vector3f knot = Leather.knot(0).add(PLACE).add(.07f, .015f, .06f);
        if (t < UNTIED) return go(rest, knot, t, KNOT - 390, KNOT, .06f).add(pull(t, away));
        if (t < HEM) return go(new Vector3f(knot).add(pull(t, away)), hold(HEM, RIGHT), t, UNTIED, HEM, .03f);
        return back(hold(Math.min(t, LET_GO), RIGHT), rest, t);
    }

    /** Where the right hand has drawn the ends of the cord to, from the knot. */
    static Vector3f pull(float t, boolean away) {
        float drawn = away ? ease(t, KNOT - 60, KNOT + 40) * (1 - ease(t, UNTIED - 60, UNTIED + 60)) : ease(t, KNOT, UNTIED) * (1 - ease(t, UNTIED, HEM));
        return away ? new Vector3f(.10f, .01f, .13f).mul(drawn) : new Vector3f(.03f, -.01f, .07f).mul(drawn);
    }

    /** They get up from the seat to reach the far side of the leather, 0..1. */
    static float rise(float t) {
        return ease(t, GRAB + 40, SET - 60);
    }

    // --- the dice ---

    private static int layer(int i) {
        return i < 7 ? 0 : i < 13 ? 1 : 2;
    }

    /** Whether the open mouth lets this die be seen. */
    static boolean visible(float t) {
        return open(t) > .06f;
    }

    static float size(float t, int i, int count) {
        return Mth.lerp(ease(t, start(i, count) - 60, start(i, count) + 300), PACKED, 1);
    }

    // The dice on top leave first: those for the row, then the outer places of the leather.
    private static float start(int i, int count) {
        int j = i - count;
        return i >= count ? 1300 + 110 * (1 - (j & 1)) + 46 * Math.abs(j - 2.5f) : 1355 + 40 * (2 - layer(i));
    }

    /** When this die comes to rest. */
    int landing(int i) {
        return Math.round(start(i, count)) + (i < count ? 440 : 540);
    }

    /**
     * Where a die is on its way out of the pouch, and how far it still has to turn over.
     *
     * @param i    a place of the collection, or its size plus a place of the row
     * @param rest where this die ends up
     * @return the position, and in w the angle left to roll along its way
     */
    org.joml.Vector4f die(int i, float t, Vector3f rest) {
        boolean own = i < count;
        int layer = own ? layer(i) : top;
        Vector3f from = new Vector3f(rest).sub(PLACE);
        // The heap has room only once the neck is wide; what lies under its top layer cannot be seen before.
        float room = ease(t, UNTIED + 110, 1400);
        if (own) {
            from.mul(layer == 0 ? .55f : (layer == 1 ? .087f : .07f) / Math.max(.01f, (float) Math.hypot(from.x, from.z)));
        } else {
            int j = i - count;
            from.set((j - 2.5f) * .055f, 0, ((j & 1) - .5f) * .102f);
        }
        from.mul(Mth.lerp(room, layer == 0 ? .75f : .36f, 1));
        from.y = Leather.THICK + PACKED * HALF + Mth.lerp(room, Math.min(.055f, .055f / Math.max(1, top)), .06f) * layer;
        from.add(PLACE.x, 0, PLACE.z);
        float start = start(i, count), length = own ? 440 : 540;
        float u = Math.clamp((t - start) / length, 0, 1);
        float along = own ? 1 - (1 - u) * (1 - u) : u * (2 - u) * .75f + u * u * (3 - 2 * u) * .25f;
        Vector3f p = new Vector3f(from).lerp(rest, along);
        if (!own) p.x = Mth.lerp(ease(u, .03f, 1), from.x, rest.x);
        float way = (float) Math.hypot(rest.x - from.x, rest.z - from.z);
        float angle = (1 - along) * Math.round(way / FarkleSession.DIE + (own ? 0 : 1)) * Mth.HALF_PI;
        float size = size(t, i, count);
        float low = Mth.lerp(ease(u, own ? .15f : .3f, own ? .95f : .98f), from.y, rest.y);
        float hop = own ? .035f * layer * 4 * u * (1 - u) : (.235f + .195f * ((i - count) & 1)) * u * (1 - u);
        float corner = size * HALF * (Math.abs(Mth.sin(angle)) + Math.abs(Mth.cos(angle)));
        p.y = Math.max(low + hop, (rest.y - HALF) + corner);
        return new org.joml.Vector4f(p, angle);
    }

    /** The turn of a die that rolls from the middle of the pouch towards its place. */
    static Quaternionf rolling(Vector3f rest, float angle) {
        Vector3f way = new Vector3f(rest).sub(PLACE.x, 0, PLACE.z).setComponent(1, 0);
        if (angle == 0 || way.lengthSquared() < 1e-6f) return new Quaternionf();
        way.normalize();
        return new Quaternionf().rotationAxis(-angle, way.z, 0, -way.x);
    }

    /** Hold the house die clear until the other wrist has withdrawn. Undo
     * retraces the same paths so even a corner-to-corner trade stays readable. */
    record Exchange(int special,int ordinary,int place,long start,boolean taking) {
        static final int END=1700;
        private static final int HOUSE_UP=290, PERSONAL_UP=380, PERSONAL_DOWN=930, HOUSE_DOWN=1400;

        // Give a long reach more time while retaining the same contact phases.
        int duration() {
            return 1700+Math.round(420*spot(special).distance(row(place)));
        }

        boolean active(long now) { return now-start<duration(); }

        private int millis(int phase) { return Math.round(phase*(float)duration()/END); }

        boolean left(boolean personal) {
            return personal==(spot(special).x<row(place).x);
        }

        int pickup(boolean personal) {
            return millis(taking ? (personal?PERSONAL_UP:HOUSE_UP) : END-(personal?PERSONAL_DOWN:HOUSE_DOWN));
        }

        int drop(boolean personal) {
            return millis(taking ? (personal?PERSONAL_DOWN:HOUSE_DOWN) : END-(personal?PERSONAL_UP:HOUSE_UP));
        }

        private int time(long now) {
            int span=duration();
            long age=taking ? now-start : start+span-now;
            return (int)Math.round(age*(double)END/span);
        }

        float amount(boolean personal,long now) {
            int t=time(now);
            return personal ? ease(t,PERSONAL_UP,PERSONAL_DOWN) : ease(t,720,HOUSE_DOWN);
        }

        Vector3f position(boolean personal,long now) {
            int t=time(now);
            float side=left(personal)?-1:1;
            var top=spot(special);
            var low=row(place);
            if (personal) {
                float travel=ease(t,PERSONAL_UP+50,PERSONAL_DOWN-50);
                float rise=ease(t,PERSONAL_UP,PERSONAL_UP+190)*(1-ease(t,PERSONAL_DOWN-190,PERSONAL_DOWN));
                float arc=4*travel*(1-travel);
                return top.lerp(low,travel).add(.054f*side*arc,.142f*rise+.048f*arc,0);
            }
            float rise=ease(t,HOUSE_UP,490)*(1-ease(t,1190,HOUSE_DOWN));
            float held=ease(t,380,700)*(1-ease(t,830,1220));
            float advance=ease(t,850,1320);
            return low.lerp(top,advance)
                    .add(.152f*side*held,.128f*rise+.047f*4*advance*(1-advance),-.051f*held);
        }

        Vector3f wrist(boolean personal,long now,Vector3f rest) {
            boolean left=left(personal);
            int t=time(now);
            float w=personal ? ease(t,0,PERSONAL_UP)*(1-ease(t,PERSONAL_DOWN,1400))
                    : ease(t,0,HOUSE_UP)*(1-ease(t,HOUSE_DOWN,END));
            Vector3f target=position(personal,now).add(left?-.104f:.104f,.096f,.019f);
            return new Vector3f(rest).lerp(target,w).add(0,.65f*w*(1-w),0);
        }
    }
}
