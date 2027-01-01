package dev.farkle.client;

import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * What somebody feels, as moves on top of the way they sit. Times are seconds at the pace 1 and distances are pixels of the
 * body. Everything begins and ends with nothing at all, so that it joins whatever they do before and afterwards.
 */
final class Act {
    /** Hands, feet, elbows and thighs. */
    static final int RIGHT = 0, LEFT = 1;
    /** Further parts of the body that move to and fro. The back goes forward and aside, the head down and aside. */
    static final int RIGHT_FOOT = 2, LEFT_FOOT = 3, WAIST = 4, BACK = 5, HEAD = 6, SHOULDERS = 7;
    private static final int PARTS = 8;
    /** A movement to and fro begins and ends within this time. */
    private static final float EDGE = .16f;

    /** A place for a hand, by the body as it is right now. */
    interface Spot extends Function<Live, Vector3f> {
    }

    /** The body of this moment, for hands that go to some part of it. */
    record Live(Torso torso, Quaternionf head, Limb[] legs) {
        private Vector3f pixels(double x, double y, double z) {
            return new Vector3f((float) x, (float) y, (float) z).mul(torso.unit());
        }
    }

    /** A place that holds the hand on it, so that it does not swing past. */
    private record Touch(Spot at) implements Spot {
        @Override
        public Vector3f apply(Live body) {
            return at.apply(body);
        }
    }

    private static Vector3f at(double x, double y, double z) {
        return new Vector3f((float) x, (float) y, (float) z);
    }

    /** In table space, in blocks. */
    static Spot air(double x, double y, double z) {
        return body -> at(x, y, z);
    }

    static Spot table(double x, double y, double z) {
        return new Touch(air(x, y, z));
    }

    /** From the waist. */
    static Spot chest(double x, double y, double z) {
        return body -> body.torso.turn().transform(body.pixels(x, y, z)).add(body.torso.waist());
    }

    /** From the neck. */
    static Spot head(double x, double y, double z) {
        return new Touch(body -> body.head.transform(body.pixels(x, y, z)).add(body.torso.neck()));
    }

    /** @param way how far along the thigh, 0..1 */
    static Spot leg(int side, double way, double x, double y, double z) {
        return new Touch(body -> new Vector3f(body.legs[side].start()).lerp(body.legs[side].joint(), (float) way)
                .add(body.pixels(x, y, z)));
    }

    private record Num(float from, float to, float value) {
    }

    private record Bend(float from, float to, @Nullable Quaternionf turn) {
    }

    private record Go(float from, float to, @Nullable Spot spot, Vector3f arc, boolean strike) {
        float way(float t) {
            float u = Math.clamp((t - from) / (to - from), 0, 1);
            return strike ? u * u * (1.6f - .6f * u) : Ease.soft(t, from, to);
        }

        boolean holds() {
            return strike || spot == null || spot instanceof Touch;
        }
    }

    private record Beat(float from, float to, float rate, Vector3f far, boolean taps) {
    }

    /** Something that is heard. */
    record Sound(float time, String name, float volume) {
    }

    final float length;
    /** How slowly the elbows change their mind, in seconds: little for sudden moves, much for sad ones. */
    private float calm = .055f;
    private final List<Bend> back = new ArrayList<>();
    private final List<Num> pitch = new ArrayList<>(), look = new ArrayList<>(), shrug = new ArrayList<>();
    private final List<List<Go>> hands = List.of(new ArrayList<>(), new ArrayList<>()),
            feet = List.of(new ArrayList<>(), new ArrayList<>());
    private final List<Go> waist = new ArrayList<>();
    private final List<List<Beat>> beats = new ArrayList<>();
    private final Vector3f[] pole = new Vector3f[2];
    private final Spot[] prop = new Spot[2];
    final List<Sound> sounds = new ArrayList<>();

    Act(double length) {
        this.length = (float) length;
        for (int i = 0; i < PARTS; i++) beats.add(new ArrayList<>());
    }

    // --- what they do ---

    Act calm(double seconds) {
        calm = (float) seconds;
        return this;
    }

    /** Forward, to the right and to the left about itself, in radians. */
    Act back(double from, double to, double lean, double tilt, double turn) {
        back.add(new Bend((float) from, (float) to,
                new Quaternionf().rotationZ((float) -tilt).rotateX((float) -lean).rotateY((float) turn)));
        return this;
    }

    /** To where it would be anyway. */
    Act back(double from, double to) {
        back.add(new Bend((float) from, (float) to, null));
        return this;
    }

    Act nod(double from, double to, double down) {
        pitch.add(new Num((float) from, (float) to, (float) down));
        return this;
    }

    Act look(double from, double to, double right) {
        look.add(new Num((float) from, (float) to, (float) right));
        return this;
    }

    Act head(double from, double to) {
        return nod(from, to, Double.NaN).look(from, to, Double.NaN);
    }

    /** Both shoulders go up. */
    Act shrug(double from, double to, double up) {
        shrug.add(new Num((float) from, (float) to, (float) up));
        return this;
    }

    private static Go go(double from, double to, @Nullable Spot spot, Vector3f arc, boolean strike) {
        return new Go((float) from, (float) to, spot, arc, strike);
    }

    /**
     * @param spot where the hand goes, or null for where it would be anyway
     * @param x    how far it goes aside on its way there
     */
    Act hand(int side, double from, double to, @Nullable Spot spot, double x, double y, double z) {
        hands.get(side).add(go(from, to, spot, at(x, y, z), false));
        return this;
    }

    Act hand(int side, double from, double to, @Nullable Spot spot) {
        return hand(side, from, to, spot, 0, 0, 0);
    }

    /** The hand comes down faster and faster until something stops it. */
    Act strike(int side, double from, double to, Spot spot) {
        hands.get(side).add(go(from, to, spot, new Vector3f(), true));
        return this;
    }

    Act waist(double from, double to, double x, double y, double z) {
        waist.add(go(from, to, air(x, y, z), new Vector3f(), false));
        return this;
    }

    Act foot(int side, double from, double to, double x, double y, double z) {
        feet.get(side).add(go(from, to, air(x, y, z), new Vector3f(), false));
        return this;
    }

    /** Where the elbow would like to be, seen from the chest. */
    Act elbow(int side, double x, double y, double z) {
        pole[side] = at(x, y, z).normalize();
        return this;
    }

    /** This elbow leans on something there. */
    Act prop(int side, Spot at) {
        prop[side] = at;
        return this;
    }

    /** Goes there and back again and again. */
    Act beat(int part, double from, double to, double rate, double x, double y, double z) {
        beats.get(part).add(new Beat((float) from, (float) to, (float) rate, at(x, y, z), false));
        return this;
    }

    /** The same, but springs off whenever it is back. */
    Act taps(int part, double from, double to, double rate, double x, double y, double z) {
        beats.get(part).add(new Beat((float) from, (float) to, (float) rate, at(x, y, z), true));
        return this;
    }

    Act sound(String name, double volume, double... times) {
        for (double time : times) sounds.add(new Sound((float) time, name, (float) volume));
        return this;
    }

    // --- what comes of that at some moment ---

    /** Whether a hand leaves its place, so that it cannot do anything else. */
    boolean handy() {
        return !hands.get(RIGHT).isEmpty() || !hands.get(LEFT).isEmpty();
    }

    /** When the first hand sets out, or 0. */
    float sets() {
        float first = length;
        for (List<Go> hand : hands) for (Go go : hand) first = Math.min(first, go.from);
        return first < length ? first : 0;
    }

    float calm() {
        return calm;
    }

    private Vector3f beat(int part, float t) {
        Vector3f sum = new Vector3f();
        for (Beat b : beats.get(part)) {
            if (t <= b.from || t >= b.to) continue;
            float edge = Math.min(EDGE, (b.to - b.from) / 3), since = (t - b.from) * b.rate;
            float there = b.taps ? (float) Math.abs(Math.sin(Math.PI * since))
                    : .5f * (1 - (float) Math.cos(2 * Math.PI * since));
            sum.fma(Ease.soft(t, b.from, b.from + edge) * (1 - Ease.soft(t, b.to - edge, b.to)) * there, b.far);
        }
        return sum;
    }

    Quaternionf back(Quaternionf idle, float t) {
        Quaternionf turn = new Quaternionf(idle);
        for (Bend b : back) if (t > b.from) turn.slerp(b.turn == null ? idle : b.turn, Ease.soft(t, b.from, b.to));
        Vector3f more = beat(BACK, t);
        return turn.premul(new Quaternionf().rotationZ(-more.y).rotateX(-more.x));
    }

    private static float num(List<Num> all, float idle, float t) {
        float v = idle;
        for (Num n : all) if (t > n.from) v += ((Float.isNaN(n.value) ? idle : n.value) - v) * Ease.soft(t, n.from, n.to);
        return v;
    }

    float pitch(float idle, float t) {
        return num(pitch, idle, t) + beat(HEAD, t).x;
    }

    float look(float idle, float t) {
        return num(look, idle, t) + beat(HEAD, t).y;
    }

    float shrug(float t) {
        return num(shrug, 0, t) + beat(SHOULDERS, t).y;
    }

    private static Vector3f go(List<Go> all, Vector3f idle, @Nullable Live body, float t, float unit) {
        Vector3f v = new Vector3f(idle);
        for (Go g : all) {
            if (t <= g.from) continue;
            float way = g.way(t);
            v.lerp(g.spot == null ? idle : g.spot.apply(body), way).fma(16 * way * way * (1 - way) * (1 - way) * unit, g.arc);
        }
        return v;
    }

    Vector3f hand(int side, Vector3f idle, Live body, float t) {
        return go(hands.get(side), idle, body, t, body.torso.unit()).fma(body.torso.unit(), beat(side, t));
    }

    Vector3f waist(float t) {
        return go(waist, new Vector3f(), null, t, 1).add(beat(WAIST, t));
    }

    Vector3f foot(int side, float t) {
        return go(feet.get(side), new Vector3f(), null, t, 1).add(beat(RIGHT_FOOT + side, t));
    }

    @Nullable Vector3f pole(int side) {
        return pole[side];
    }

    @Nullable Spot prop(int side) {
        return prop[side];
    }

    /** How firmly this hand lies on something, 0..1. Otherwise it swings like anything that has a weight. */
    float firm(int side, float t) {
        float v = 1;
        for (Go g : hands.get(side)) {
            if (t <= g.from) continue;
            float way = g.way(t);
            float done = g.strike ? Ease.smooth(way, 0, .4f) : g.spot instanceof Touch ? Ease.smooth(way, .7f, 1)
                    : Ease.smooth(way, 0, .3f);
            v += ((g.holds() ? 1 : 0) - v) * done;
        }
        return v;
    }

    /** How much of this hand is away from where it rests, 0..1. */
    float busy(int side, float t) {
        float v = 0;
        for (Go g : hands.get(side)) if (t > g.from) v += ((g.spot == null ? 0 : 1) - v) * Ease.soft(t, g.from, g.to);
        return v;
    }
}
