package dev.farkle.client;

import dev.farkle.FarkleMod;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The way of both elbows through a whole act. Where they hang best at one moment matters less than that they never have to
 * hurry: a muscle plans ahead. So the way is found at once for all moments, once for each act and way to sit.
 */
final class ElbowPath {
    /** Moments in a second, and how much is looked at before and after the act, in seconds. */
    private static final int RATE = 60;
    private static final float AROUND = .5f;
    /** So many places around the arm are compared, and an elbow gets no further than that many of them in one moment. */
    private static final int ROUND = 90, FAST = 12;
    private static final float TURN = 2 * (float) Math.PI, STEP = TURN / ROUND;
    /** What it costs to move an elbow, and how much more when its hand lies still. */
    private static final float HURRY = .16f, STILL = .45f;
    /** An arm above its shoulder turns about itself further than one at work on a table. */
    private static final float RAISED = 1.7f;

    private record Key(Sitting.Hand[] way, Act act) {
    }

    private static final Map<Key, CompletableFuture<ElbowPath>> KNOWN = new ConcurrentHashMap<>();

    /** Where the elbows point, seen from the trunk: the right one first, from the beginning of the act on. */
    private final Vector3f[][] outs;

    private ElbowPath(Vector3f[][] outs) {
        this.outs = outs;
    }

    /** Somebody who sits like this may need all of them soon. They are found one after the other, away from the game. */
    static void prepare(Sitting way) {
        Map<Act, CompletableFuture<ElbowPath>> wanted = new LinkedHashMap<>();
        for (Act act : Acts.handy(way)) {
            var path = new CompletableFuture<ElbowPath>();
            if (KNOWN.putIfAbsent(new Key(way.idle(), act), path) == null) wanted.put(act, path);
        }
        if (wanted.isEmpty()) return;
        Util.backgroundExecutor().execute(() -> wanted.forEach((act, path) -> {
            try {
                path.complete(find(way, act));
            } catch (RuntimeException e) {
                FarkleMod.LOG.warn("Nobody will make this gesture", e);
                path.complete(null);
            }
        }));
    }

    /** The way that has been found, or null as long as there is none. */
    static @Nullable ElbowPath of(Sitting way, Act act) {
        CompletableFuture<ElbowPath> path = KNOWN.get(new Key(way.idle(), act));
        return path == null ? null : path.getNow(null);
    }

    /** The same, however long that takes. */
    static ElbowPath wait(Sitting way, Act act) {
        prepare(way);
        return KNOWN.get(new Key(way.idle(), act)).join();
    }

    Vector3f at(int arm, float t) {
        Vector3f[] all = outs[arm];
        float f = Math.clamp(Tempo.time(t) * RATE, 0, all.length - 1);
        int i = Math.min((int) f, all.length - 2);
        return new Vector3f(all[i]).lerp(all[i + 1], f - i);
    }

    private static ElbowPath find(Sitting way, Act act) {
        List<Acting.Moment> all = new ArrayList<>();
        var seated = new Seated(way, Sitting.UNIT, 0);
        var acting = new Acting(act, 0, null);
        int first = Math.round(AROUND * RATE), length = Math.round(Tempo.time(act.length) * RATE);
        // Before that they get used to sitting there.
        for (int i = -first - RATE; i <= length + first; i++) {
            long now = 40_000 + Math.round(1000d * i / RATE);
            Acting.Moment moment = acting.at(seated.at(null, 1f / RATE, now), i * Tempo.SPEED / RATE, 1f / RATE, now);
            if (i >= -first) all.add(moment);
        }
        Limb[][] arms = new Limb[2][];
        Vector3f[][] outs = new Vector3f[2][length + 1];
        for (int arm = 0; arm < 2; arm++) {
            arms[arm] = new Arm(act, way, all, arm, arms[0]).path();
            for (int i = 0; i <= length; i++) {
                outs[arm][i] = all.get(first + i).torso().turn().transformInverse(new Vector3f(arms[arm][first + i].out()));
            }
        }
        return new ElbowPath(outs);
    }

    static float over(Torso torso, Vector3f hand) {
        return RAISED * Ease.smooth(Acting.local(torso, hand).y, 10.5f, 13.5f);
    }

    /** One arm through all moments. */
    private static final class Arm {
        private final Act act;
        private final Sitting way;
        private final List<Acting.Moment> all;
        private final int arm, side, count;
        private final Limb @Nullable [] other;
        /** From the shoulder to the hand, and the place beside that from which the turns of the elbow are counted. */
        private final Vector3f[] to, zero;

        Arm(Act act, Sitting way, List<Acting.Moment> all, int arm, Limb @Nullable [] other) {
            this.act = act;
            this.way = way;
            this.all = all;
            this.arm = arm;
            this.other = other;
            side = 1 - 2 * arm;
            count = all.size();
            to = new Vector3f[count];
            zero = new Vector3f[count];
            for (int f = 0; f < count; f++) {
                to[f] = new Vector3f(hand(f)).sub(all.get(f).shoulders()[arm]).normalize();
                // It goes along with the arm, without any turn of its own.
                zero[f] = Acting.square(f == 0 ? own(0) : new Vector3f(zero[f - 1])
                        .rotate(new Quaternionf().rotationTo(to[f - 1], to[f])), to[f]);
            }
        }

        private Vector3f hand(int f) {
            return all.get(f).hands()[arm];
        }

        /** Where the elbow is without the act. */
        private Vector3f own(int f) {
            Posture idle = all.get(f).idle();
            return arm == 0 ? idle.rightElbow() : idle.leftElbow();
        }

        private Limb limb(int f, float angle) {
            Vector3f out = new Vector3f(zero[f]).rotateAxis(angle, to[f].x, to[f].y, to[f].z);
            return Limb.bent(all.get(f).shoulders()[arm], hand(f), out, Sitting.UNIT);
        }

        Limb[] path() {
            float[] angle = cheapest(), own = own(angle);
            for (int pass = 0; pass < 3; pass++) {
                join(angle, own);
                angle = soft(angle, act.calm() * RATE);
            }
            join(angle, own);
            Limb[] limbs = new Limb[count];
            for (int f = 0; f < count; f++) limbs[f] = limb(f, angle[f]);
            return limbs;
        }

        // The way through all moments that costs least.
        private float[] cheapest() {
            float[] cost = new float[ROUND];
            int[][] from = new int[count][ROUND];
            Vector3f[] before = new Vector3f[ROUND];
            for (int f = 0; f < count; f++) {
                List<Box> around = around(f);
                Acting.Moment m = all.get(f);
                Box chest = Posture.box(m.torso().waist(), m.torso().turn(), 0, 12, 4, 2, Sitting.UNIT);
                Act.Spot prop = act.prop(arm);
                Vector3f leans = prop == null ? null
                        : prop.apply(new Act.Live(m.torso(), Posture.head(m.pitch(), m.look()), m.legs()));
                Vector3f own = Acting.square(own(f), to[f]);
                float[] next = new float[ROUND];
                Vector3f[] joints = new Vector3f[ROUND];
                // An elbow moves with its hand, not while that lies still.
                float speed = f == 0 ? 0 : Tempo.time(hand(f).distance(hand(f - 1)) * RATE);
                float dear = HURRY + STILL * (float) Math.exp(-speed / .25f);
                for (int a = 0; a < ROUND; a++) {
                    Limb limb = limb(f, a * STEP);
                    joints[a] = limb.joint();
                    next[a] = pain(f, limb, around, chest, leans, own);
                    if (f == 0) continue;
                    float best = Float.MAX_VALUE;
                    for (int d = -FAST; d <= FAST; d++) {
                        int b = Math.floorMod(a + d, ROUND);
                        float fast = Tempo.time(joints[a].distance(before[b]) * RATE), turn = d * STEP * RATE * .12f;
                        float c = cost[b] + dear * (fast * fast + turn * turn);
                        if (c < best) {
                            best = c;
                            from[f][a] = b;
                        }
                    }
                    next[a] += best;
                }
                cost = next;
                before = joints;
            }
            int at = 0;
            for (int a = 1; a < ROUND; a++) if (cost[a] < cost[at]) at = a;
            float[] angle = new float[count];
            angle[count - 1] = at * STEP;
            for (int f = count - 1; f > 0; f--) {
                int b = from[f][at], d = Math.floorMod(b - at + ROUND / 2, ROUND) - ROUND / 2;
                angle[f - 1] = angle[f] + d * STEP;
                at = b;
            }
            return angle;
        }

        private static float near(float angle, float other) {
            return angle + Math.round((other - angle) / TURN) * TURN;
        }

        // The turns of the elbow without the act. In its second half they are counted from the end: nobody comes home with a
        // turn of the arm about itself.
        private float[] own(float[] angle) {
            float[] own = new float[count];
            for (int f = 0; f < count; f++) {
                own[f] = near(zero[f].angleSigned(Acting.square(own(f), to[f]), to[f]), f == 0 ? angle[0] : own[f - 1]);
            }
            for (int f = count - 1; f >= 0 && all.get(f).t() > act.length / 2; f--) {
                own[f] = near(own[f], f == count - 1 ? angle[f] : own[f + 1]);
            }
            return own;
        }

        // Goes over to the elbow without the act as far as the hand and the back are where they are without it.
        private void join(float[] angle, float[] own) {
            for (int f = 0; f < count; f++) {
                Acting.Moment m = all.get(f);
                Quaternionf off = new Quaternionf(m.idle().torso().turn()).conjugate().premul(m.torso().turn());
                float bent = 2 * (float) Math.acos(Math.min(1, Math.abs(off.w)));
                float in = Math.max(Ease.smooth(1.12f * act.busy(arm, m.t())), Ease.smooth(bent, .02f, .6f));
                if (m.t() < 0 || m.t() > act.length) in = 0;
                angle[f] = own[f] + (angle[f] - own[f]) * in;
            }
        }

        private static float[] soft(float[] v, float wide) {
            int reach = (int) (3 * wide) + 1;
            float[] out = new float[v.length];
            for (int f = 0; f < v.length; f++) {
                float sum = 0, weight = 0;
                for (int d = -reach; d <= reach; d++) {
                    float w = (float) Math.exp(-d * d / (2 * wide * wide));
                    sum += w * v[Math.clamp(f + d, 0, v.length - 1)];
                    weight += w;
                }
                out[f] = sum / weight;
            }
            return out;
        }

        // What this arm has to go around.
        private List<Box> around(int f) {
            Acting.Moment m = all.get(f);
            List<Box> around = new ArrayList<>(Seated.around(way));
            around.add(Posture.head(m.torso().neck(), Posture.head(m.pitch(), m.look()), Sitting.UNIT));
            for (Limb leg : m.legs()) around.addAll(List.of(leg.boxes(Posture.ARM, Sitting.UNIT)));
            if (other != null) around.addAll(List.of(other[f].boxes(Posture.ARM, Sitting.UNIT)));
            return around;
        }

        /**
         * @param leans what the elbow leans on, or null
         * @param own   where it would point without the act
         */
        private float pain(int f, Limb limb, List<Box> around, Box chest, @Nullable Vector3f leans, Vector3f own) {
            Acting.Moment m = all.get(f);
            Torso torso = m.torso();
            Vector3f out = limb.out(), pole = act.pole(arm);
            // An elbow at ease hangs, or is where the act wants it.
            float pain = .5f * (1 + out.y) + Anatomy.effort(torso, side, limb), busy = act.busy(arm, m.t());
            if (leans != null) {
                Vector3f way = new Vector3f(leans).sub(limb.start()).normalize();
                pain = pain * (1 - .7f * busy) + 9 * busy * (1 - limb.upper().dot(way));
            } else if (pole != null) {
                pain = pain * (1 - .7f * busy) + 2 * busy * (1 - out.dot(torso.turn().transform(new Vector3f(pole))));
            }
            // That of a hand that stays where it is stays, too.
            pain += 2.5f * (1 - busy) * (1 - out.dot(own));
            float beyond = Math.max(0, Anatomy.beyond(torso, side, limb) - over(torso, hand(f)));
            float behind = Anatomy.behind(torso, limb);
            pain += 90 * behind * behind;
            Box[] halves = limb.boxes(Posture.ARM, Sitting.UNIT);
            pain += 60 * beyond * beyond + pain(halves[1].depth(chest)) + .5f * pain(halves[0].depth(chest));
            for (Box box : around) for (Box half : halves) pain += pain(half.depth(box));
            return pain;
        }

        private static float pain(float depth) {
            float pixels = depth / Sitting.UNIT;
            return 1.5f * pixels * pixels;
        }
    }
}
