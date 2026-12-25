package dev.farkle.client;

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
    static final float BEND = .64f;
    private static final float TWIST = .92f, TILT = .45f, SPARE = .08f;
    /** How far a shoulder can come forward, in model pixels. */
    private static final float GIVE = 1.25f;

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

    /** How far the back is from upright. */
    float bend() {
        return (float) Math.acos(Math.min(1, turn.transformPositiveY(new Vector3f()).y));
    }

    private float gap(int side, Vector3f hand) {
        return shoulder(side, 6).distance(hand) - .985f * ARM * unit;
    }

    /**
     * The posture in which neither hand has to stretch: the back bends, tilts and turns.
     *
     * @param most the furthest it may bend
     */
    static Torso working(Vector3f waist, float unit, float lean, float most, Vector3f right, Vector3f left) {
        float[] at = {Math.max(lean, .4f * most), 0, 0}, low = {0, -TILT, -TWIST}, high = {most, TILT, TWIST};
        float best = strain(waist, unit, lean, at, right, left);
        for (float step = .32f; step > .002f; step *= .5f) {
            for (boolean better = true; better;) {
                better = false;
                for (int axis = 0; axis < 3; axis++) {
                    for (int way = -1; way <= 1; way += 2) {
                        float before = at[axis];
                        at[axis] = Math.clamp(before + way * step, low[axis], high[axis]);
                        float now = strain(waist, unit, lean, at, right, left);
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
        return posed(waist, unit, at);
    }

    private static Torso posed(Vector3f waist, float unit, float[] at) {
        return new Torso(waist, new Quaternionf().rotationZ(-at[1]).rotateX(-at[0]).rotateY(at[2]), unit);
    }

    // Reaching what the hands are at comes first, an easy posture second.
    private static float strain(Vector3f waist, float unit, float lean, float[] at, Vector3f right, Vector3f left) {
        Torso body = posed(waist, unit, at);
        // Arms stay a little bent.
        float r = Math.max(0, body.gap(1, right) + SPARE), l = Math.max(0, body.gap(-1, left) + SPARE), bend = at[0] - lean;
        return 40 * (r * r + l * l) + .012f * bend * bend + .02f * at[1] * at[1] + .008f * at[2] * at[2];
    }
}
