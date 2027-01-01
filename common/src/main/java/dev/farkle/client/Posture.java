package dev.farkle.client;

import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The body of somebody at a table at one moment, in their table space.
 *
 * @param hips       how far the hips are turned to the left
 * @param right      the hands
 * @param rightElbow where the elbows point
 * @param legs       the right one first
 * @param pitch      of the head, down
 * @param look       of the head, to the right
 * @param lifted     how far the shoulders are from where the trunk has them, the right one first, or null
 */
record Posture(Torso torso, float hips, Vector3f right, Vector3f left, Vector3f rightElbow, Vector3f leftElbow, Limb[] legs,
               float pitch, float look, Vector3f @Nullable [] lifted) {
    /** The elbows of arms that hang down point straight back. */
    private static final Vector3f BACK = new Vector3f(0, 0, 1);
    /** The width of an arm, and half that of the head, in pixels. */
    static final float ARM = 4, HEAD = 4;

    Posture(Torso torso, float hips, Vector3f right, Vector3f left, Vector3f rightElbow, Vector3f leftElbow, Limb[] legs,
            float pitch, float look) {
        this(torso, hips, right, left, rightElbow, leftElbow, legs, pitch, look, null);
    }

    static Limb arm(Torso torso, int side, float width, Vector3f hand, Vector3f elbow) {
        return Limb.bent(torso.shoulder(side, width, hand), hand, elbow, torso.unit());
    }

    /** @param width from the middle of the body to that of the arm, in pixels */
    Limb arm(int side, float width) {
        Vector3f hand = side > 0 ? right : left, elbow = side > 0 ? rightElbow : leftElbow;
        if (lifted == null) return arm(torso, side, width, hand, elbow);
        return Limb.bent(torso.shoulder(side, width, hand).add(lifted[side > 0 ? 0 : 1]), hand, elbow, torso.unit());
    }

    Quaternionf head() {
        return head(pitch, look);
    }

    static Quaternionf head(float pitch, float look) {
        // Like the model of the game, but in table space.
        return new Quaternionf().rotationYXZ(-look, -pitch, 0);
    }

    static Box head(Vector3f neck, Quaternionf turn, float unit) {
        return box(neck, turn, 0, 2 * HEAD, HEAD, HEAD, unit);
    }

    Box chest() {
        return box(torso.waist(), torso.turn(), 0, 12, 4, 2, torso.unit());
    }

    static Box box(Vector3f at, Quaternionf turn, float from, float to, float wide, float deep, float unit) {
        Vector3f y = turn.transform(new Vector3f(0, 1, 0));
        return new Box(new Vector3f(at).fma((from + to) / 2 * unit, y), turn.transform(new Vector3f(1, 0, 0)), y,
                turn.transform(new Vector3f(0, 0, 1)), new Vector3f(wide, (to - from) / 2, deep).mul(unit));
    }

    /** Somebody who stands on the floor of table space with their arms hanging down. */
    static Posture upright(float unit) {
        Torso torso = new Torso(new Vector3f(0, 12 * unit, 0), new Quaternionf(), unit);
        return new Posture(torso, 0, hanging(torso, 1), hanging(torso, -1), new Vector3f(BACK), new Vector3f(BACK),
                standing(torso.waist(), unit), 0, 0);
    }

    /** The same body with its left hand on something else. The back bends to that side as far as it takes. */
    Posture holding(Vector3f thing, float hold) {
        Vector3f hand = new Vector3f(left).lerp(thing, hold);
        Torso bent = torso;
        float low = 0, high = .45f;
        for (int i = 0; i < 9 && torso.shoulder(-1, 6).distance(hand) > Torso.ARM * torso.unit(); i++) {
            float tilt = (low + high) / 2;
            bent = new Torso(torso.waist(), new Quaternionf().rotationZ(tilt).mul(torso.turn()), torso.unit());
            if (bent.shoulder(-1, 6).distance(hand) > Torso.ARM * torso.unit()) low = tilt;
            else high = tilt;
        }
        // It bends as firmly as the hand holds, so that nothing jerks when that begins.
        if (high < .45f) bent = new Torso(torso.waist(), new Quaternionf().rotationZ(high * hold).mul(torso.turn()), torso.unit());
        return new Posture(bent, hips, right, hand, rightElbow, leftElbow, legs, pitch, look, lifted);
    }

    private static Vector3f standing(Vector3f waist, int side, float unit) {
        return new Vector3f(side * 1.9f, -1, 0).mul(unit).add(waist);
    }

    static Limb[] standing(Vector3f waist, float unit) {
        Limb[] legs = new Limb[2];
        for (int i = 0; i < 2; i++) {
            Vector3f hip = standing(waist, i == 0 ? 1 : -1, unit);
            legs[i] = Limb.bent(hip, new Vector3f(hip).sub(0, 2 * Limb.HALF * unit, 0), new Vector3f(0, 0, -1), unit);
        }
        return legs;
    }

    static Vector3f hanging(Torso torso, int side) {
        return torso.shoulder(side, 6).sub(0, Torso.ARM * torso.unit(), 0);
    }
}
