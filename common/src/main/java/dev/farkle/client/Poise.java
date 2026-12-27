package dev.farkle.client;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Gives a seated person weight. What the hands do is followed exactly as long as it is smooth; wherever one action
 * gives way to another the difference fades out instead of showing as a jump. The back and the head are heavier: they
 * set out early and arrive softly.
 */
final class Poise {
    /** The back looks this far ahead. */
    static final int LEAD = Tempo.ms(230);
    /** The movement of a source is measured over this time. */
    static final int GLANCE = 8;
    private static final float BACK = 10.6f * Tempo.SPEED, HEAD = 6.5f * Tempo.SPEED;
    private static final float STEP = .004f;
    private final Free right = new Free(), left = new Free();
    private final Quaternionf turn = new Quaternionf(), wanted = new Quaternionf();
    private final Vector3f spin = new Vector3f();
    /** The lean, the pitch, the look, the rise and the chin. */
    private final float[] value = new float[5], speed = new float[5];
    private boolean started;

    /** What somebody is about to do: hands in table space, and how firmly they hold something that moves by itself. */
    record Aim(Vector3f right, Vector3f left, float holdRight, float holdLeft, float lean, float pitch, float look,
               float rise) {
        /** The same from another height. */
        Aim rising(float rise) {
            return new Aim(right, left, holdRight, holdLeft, lean, pitch, look, rise);
        }
    }

    /** A hand: its source and what is left of the difference to where the hand was before. */
    private static final class Free {
        final Vector3f source = new Vector3f(), pace = new Vector3f(), rest = new Vector3f(), drift = new Vector3f();

        void start(Vector3f at) {
            source.set(at);
            pace.zero();
            rest.zero();
            drift.zero();
        }

        void follow(Vector3f now, Vector3f soon, float hold, float seconds) {
            // Leftovers fade like a well damped spring.
            float firm = (7.5f + 12 * hold) * Tempo.SPEED;
            for (float t = seconds; t > 0; t -= STEP) {
                float dt = Math.min(STEP, t);
                drift.fma(-dt * firm * firm, rest).mul(1 / (1 + 2 * firm * dt));
                rest.fma(dt, drift);
            }
            Vector3f moving = new Vector3f(soon).sub(now).div(GLANCE / 1000f);
            if (moving.length() > 8) moving.set(pace); // one action ends just there
            // A place that the known movement does not explain, or a change of speed no arm could make.
            Vector3f jump = new Vector3f(now).sub(source).fma(-.5f * seconds, pace).fma(-.5f * seconds, moving);
            if (jump.length() > .0025f + 6 * seconds * seconds) rest.sub(jump);
            Vector3f change = new Vector3f(moving).sub(pace);
            float most = (20 + 50 * hold) * Tempo.SPEED * Tempo.SPEED * seconds;
            if (change.length() > most) drift.fma(-(1 - most / change.length()), change);
            source.set(now);
            pace.set(moving);
        }

        Vector3f at() {
            return new Vector3f(source).add(rest);
        }
    }

    /**
     * @param now   what the hands do at this moment
     * @param soon  the same GLANCE later
     * @param later the same LEAD later
     * @param back  how the back is best held then
     * @param chin  how far the head has to give way to the arms then
     */
    void step(Aim now, Aim soon, Aim later, Quaternionf back, float chin, float seconds) {
        float[] goal = {later.lean, later.pitch, later.look, later.rise, chin};
        if (!started || seconds > .35f) {
            started = true;
            right.start(now.right);
            left.start(now.left);
            turn.set(back);
            wanted.set(back);
            spin.zero();
            for (int i = 0; i < goal.length; i++) {
                value[i] = goal[i];
                speed[i] = 0;
            }
            return;
        }
        if (seconds <= 0) return;
        right.follow(now.right, soon.right, now.holdRight, seconds);
        left.follow(now.left, soon.left, now.holdLeft, seconds);
        for (float t = seconds; t > 0; t -= STEP) {
            float dt = Math.min(STEP, t);
            wanted.slerp(back, 1 - (float) Math.exp(-dt * Tempo.SPEED / .055f));
            Vector3f way = between(turn, wanted);
            spin.fma(dt * BACK * BACK, way).mul(1 / (1 + 2 * BACK * dt));
            float angle = spin.length() * dt;
            if (angle > 1e-7f) {
                turn.premul(new Quaternionf().rotationAxis(angle, new Vector3f(spin).normalize())).normalize();
            }
            for (int i = 0; i < goal.length; i++) {
                float firm = i == 3 ? BACK : HEAD;
                speed[i] = (speed[i] + dt * firm * firm * (goal[i] - value[i])) / (1 + 2 * firm * dt);
                value[i] += dt * speed[i];
            }
        }
    }

    // The turn that leads from one to the other, as an axis with the length of its angle.
    private static Vector3f between(Quaternionf from, Quaternionf to) {
        Quaternionf d = new Quaternionf(from).conjugate().premul(to);
        if (d.w < 0) d.set(-d.x, -d.y, -d.z, -d.w);
        float sin = (float) Math.sqrt(d.x * d.x + d.y * d.y + d.z * d.z);
        float angle = 2 * (float) Math.atan2(sin, d.w);
        return new Vector3f(d.x, d.y, d.z).mul(sin < 1e-6f ? 2 : angle / sin);
    }

    Vector3f right() {
        return right.at();
    }

    Vector3f left() {
        return left.at();
    }

    Quaternionf turn() {
        return new Quaternionf(turn);
    }

    float lean() {
        return value[0];
    }

    float pitch() {
        return value[1];
    }

    float look() {
        return value[2];
    }

    float rise() {
        return value[3];
    }

    /** How far the chin is lifted because an arm goes below it. */
    float chin() {
        return value[4];
    }
}
