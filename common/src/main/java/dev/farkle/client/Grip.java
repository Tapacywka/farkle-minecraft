package dev.farkle.client;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Keeps an arm outside of what it holds: the end of it touches the wall of a box, the cup or the pouch. */
final class Grip {
    private static final float GAP = .0004f;

    /**
     * The two arms of somebody at a table.
     *
     * @param from where the right one comes from; the left one comes from the other side
     * @param half half of their width
     * @param past how far they go on beyond the place of the hand
     */
    record Arms(Vector3f from, float half, float past) {
        static final Arms OWN = new Arms(new Vector3f(.78f, .55f, 1.62f), CupThrow.ARM_HALF, 0),
                OTHERS = new Arms(new Vector3f(.35f, .32f, PlayerReach.SEAT), PlayerReach.ARM_HALF, Limb.PAST
                * PlayerReach.SCALE / 16);

        /** The way of an arm whose hand is here. */
        Vector3f way(Vector3f hand, boolean left) {
            return new Vector3f(hand).sub(left ? -from.x : from.x, from.y, from.z).normalize();
        }
    }

    private Grip() {
    }

    /**
     * Where the end of an arm touches a box from outside.
     *
     * @param box  the pose of the box around its middle
     * @param half half of its edges
     * @param way  the direction of the arm, a unit vector; its end is square to that
     * @param ray  from the middle of the box to the side it is held at, a unit vector
     * @param arm  half the width of the arm
     */
    static Vector3f touch(Matrix4f box, Vector3f half, Vector3f way, Vector3f ray, float arm) {
        return touch(box, half, new Matrix3f().rotation(CupThrow.armRotation(way)), ray, arm);
    }

    /** @param limb the edges of the arm, with the way it goes in the middle */
    static Vector3f touch(Matrix4f box, Vector3f half, Matrix3f limb, Vector3f ray, float arm) {
        Matrix3f turn = new Matrix3f().rotation(box.getNormalizedRotation(new Quaternionf()));
        Vector3f[] walls = new Vector3f[3], sides = new Vector3f[3];
        for (int i = 0; i < 3; i++) {
            walls[i] = turn.getColumn(i, new Vector3f());
            sides[i] = limb.getColumn(i, new Vector3f());
        }
        Vector3f thick = new Vector3f(arm, CupThrow.ARM_LENGTH / 2, arm);
        float far = Float.POSITIVE_INFINITY;
        for (int i = 0; i < 3; i++) {
            far = Math.min(far, apart(walls[i], walls, half, sides, thick, ray));
            far = Math.min(far, apart(sides[i], walls, half, sides, thick, ray));
            for (Vector3f side : sides) {
                far = Math.min(far, apart(walls[i].cross(side, new Vector3f()), walls, half, sides, thick, ray));
            }
        }
        return box.getTranslation(new Vector3f()).fma(far + GAP, ray);
    }

    // How far the end of the arm has to go along the ray until this axis separates both.
    private static float apart(Vector3f axis, Vector3f[] walls, Vector3f half, Vector3f[] sides, Vector3f thick, Vector3f ray) {
        float speed = axis.dot(ray);
        if (Math.abs(speed) < 1e-6f) return Float.POSITIVE_INFINITY;
        // The arm ends at its end face, half its length from its middle.
        float extent = Math.signum(speed) * axis.dot(sides[1]) * thick.y;
        for (int i = 0; i < 3; i++) {
            extent += half.get(i) * Math.abs(axis.dot(walls[i])) + thick.get(i) * Math.abs(axis.dot(sides[i]));
        }
        return extent / Math.abs(speed);
    }

    /** Moves the end of an arm straight out of the box if it is in there. */
    static void clear(Matrix4f box, Vector3f half, Vector3f way, Vector3f hand, float arm) {
        Vector3f ray = new Vector3f(hand).sub(box.getTranslation(new Vector3f()));
        if (ray.lengthSquared() < 1e-8f) ray.set(-1, 0, 0);
        Vector3f contact = touch(box, half, way, ray.normalize(), arm);
        if (ray.dot(contact) > ray.dot(hand)) hand.set(contact);
    }
}
