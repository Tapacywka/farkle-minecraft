package dev.farkle.client;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The upper body of a seated player in table space, turning about the waist. An arm never stretches: when a hand has
 * to go further than it reaches, the body bends and turns after it for as long as that takes.
 *
 * @param unit size of a model pixel in blocks
 */
record Torso(Vector3f waist, Quaternionf turn, float unit) {
    /** From the shoulder to the palm, in model pixels. */
    static final float ARM = 10;
    /** How far a back bends without effort and at most, how far the shoulders turn and tilt, and how far the hips come after. */
    static final float EASY = .5f, BEND = .77f;
    private static final float TWIST = .92f, TILT = .38f, RISE = 1.45f;
    /** So much shorter than they are arms are at work, and thus a little bent, and at rest. */
    private static final float SPARE = .08f, REST = .02f;
    /** From the back to a hand before the chest, and from the middle of the head to one before the face, in model pixels. */
    private static final float CHEST = 4.4f, HEAD = 7;
    /** Nearer to its shoulder than this a hand folds the arm too much. */
    private static final float FOLD = 6;
    /** Further than this beyond the middle of the body a hand goes only with the shoulders. */
    private static final float OVER = 1;
    /** How far a shoulder can come forward, in model pixels. */
    private static final float GIVE = 1.9f;

    Vector3f shoulder(int side, float width) {
        return turn.transform(new Vector3f(side * width * unit, 10 * unit, 0)).add(waist);
    }

    /** The same shoulder as it comes a little after a hand that is further away than the arm is long. */
    Vector3f shoulder(int side, float width, Vector3f hand) {
        Vector3f at = shoulder(side, width), way = new Vector3f(hand).sub(at);
        float span = way.length(), slack = .02f * ARM * unit, far = span - ARM * unit + slack;
        // It sets out before the arm is straight and so without a jerk.
        return far <= 0 ? at : at.fma(Math.min(far * far / (far + slack), GIVE * unit) / span, way);
    }

    Vector3f neck() {
        return turn.transform(new Vector3f(0, 12 * unit, 0)).add(waist);
    }

    /** How far the chest is turned to the left. */
    float yaw() {
        Vector3f front = turn.transform(new Vector3f(0, 0, -1));
        return (float) Math.atan2(-front.x, -front.z);
    }

    /** How far the back is from upright. */
    float bend() {
        return (float) Math.acos(Math.min(1, turn.transformPositiveY(new Vector3f()).y));
    }

    /** How a body is best held, and how far it has got up for that. */
    record Working(Torso body, float rise) {
    }

    /**
     * The posture in which neither hand has to stretch. The hips come nearer, the shoulders turn, and the back bends; nobody
     * lies down on the table for a die.
     *
     * @param aim  where the hands are, and how far the back is bent and its owner has got up in any case
     * @param hips how far the hips are turned to the left
     * @param busy 0 for hands that rest, 1 for hands that do something
     */
    static Working working(Sitting way, float unit, Poise.Aim aim, float hips, float busy) {
        float lean = aim.lean(), first = aim.rise();
        float[] at = {Math.max(lean, .3f * busy), 0, hips, first}, low = {Math.min(0, lean), -TILT, hips - TWIST, first},
                high = {BEND, TILT, hips + TWIST, Math.max(first, busy * RISE)};
        var strain = new Strain(way, unit, aim, hips, busy);
        float best = strain.of(at);
        for (float step = .32f; step > .002f; step *= .5f) {
            for (boolean better = true; better;) {
                better = false;
                for (int axis = 0; axis < 4; axis++) {
                    for (int side = -1; side <= 1; side += 2) {
                        float before = at[axis];
                        at[axis] = Math.clamp(before + side * step, low[axis], high[axis]);
                        float now = strain.of(at);
                        if (now < best - 1e-7f) {
                            best = now;
                            better = true;
                        } else {
                            at[axis] = before;
                        }
                    }
                }
            }
        }
        return new Working(new Torso(way.waist(unit, at[3]),
                new Quaternionf().rotationZ(-at[1]).rotateX(-at[0]).rotateY(at[2]), unit), at[3]);
    }

    /**
     * What speaks against a posture: how far the back is bent, tilted and turned, and how far its owner has got up. It is asked
     * some hundred times for every person in every frame and so gets along without any vectors.
     */
    private static final class Strain {
        private final Sitting way;
        private final float unit, hips, busy, spare;
        private final Poise.Aim aim;
        private final float[] known = {Float.NaN, Float.NaN, Float.NaN}, sin = new float[3], cos = new float[3];
        /** What has been turned last, as the body sees it. */
        private float x, y, z;

        Strain(Sitting way, float unit, Poise.Aim aim, float hips, float busy) {
            this.way = way;
            this.unit = unit;
            this.aim = aim;
            this.hips = hips;
            this.busy = busy;
            spare = Mth.lerp(busy, REST, SPARE) / unit;
        }

        // Reaching what the hands are at comes first, an easy posture second.
        float of(float[] at) {
            for (int i = 0; i < 3; i++) if (at[i] != known[i]) {
                known[i] = at[i];
                sin[i] = (float) Math.sin(at[i]);
                cos[i] = (float) Math.cos(at[i]);
            }
            Vector3f waist = way.waist(unit, at[3]);
            float bend = at[0] - aim.lean(), deep = Math.max(0, at[0] - EASY), twist = at[2] - hips, up = at[3] - aim.rise();
            return hand(1, aim.right(), waist) + hand(-1, aim.left(), waist) + .012f * bend * bend + .5f * deep * deep
                    + .02f * at[1] * at[1] + .016f * twist * twist + .005f * up * up;
        }

        private void turn(float ax, float ay, float az) {
            float bx = ax * cos[1] - ay * sin[1], by = ax * sin[1] + ay * cos[1], cz = by * sin[0] + az * cos[0];
            x = bx * cos[2] - cz * sin[2];
            y = by * cos[0] - az * sin[0];
            z = bx * sin[2] + cz * cos[2];
        }

        // A hand wants to be reached, and room before the chest, below the chin and away from its own shoulder.
        private float hand(int side, Vector3f hand, Vector3f waist) {
            float ax = (hand.x - waist.x) / unit, ay = (hand.y - waist.y) / unit, az = (hand.z - waist.z) / unit;
            turn(ax, ay, az);
            float arm = length(x - side * 6, y - 10, z), gap = Math.max(0, arm - .985f * ARM + spare) * unit;
            float beside = Math.max(0, 1 - Math.max(0, Math.abs(x) - 5) / 3), high = Math.clamp((y + 1) / 3, 0, 1);
            float chest = Math.max(0, z + CHEST) * beside * high, near = Math.max(0, FOLD - arm);
            float across = Math.max(0, -side * x - OVER);
            turn(ax, ay - 3.5f, az + 2);
            float head = Math.max(0, HEAD - length(x, y - 12, z));
            return 60 * gap * gap + busy * (.0021f * chest * chest + .001f * head * head + .003f * near * near
                    + .004f * across * across);
        }

        private static float length(float x, float y, float z) {
            return (float) Math.sqrt(x * x + y * y + z * z);
        }
    }
}
