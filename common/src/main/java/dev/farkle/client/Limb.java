package dev.farkle.client;

import org.joml.Vector3f;

/**
 * An arm or a leg in table space, with two halves of the same length.
 *
 * @param start the middle of the shoulder or the hip
 * @param joint the middle of the elbow or the knee
 * @param end   the palm or the ankle, one pixel before the limb ends
 * @param out   where the outer side of the joint looks, square to the way from the start to the end
 */
record Limb(Vector3f start, Vector3f joint, Vector3f end, Vector3f out) {
    /** Flesh does not let a limb fold any further. */
    private static final float FOLDED = (float) Math.cos(Math.toRadians(152) / 2);
    /** The length of a half, half the thickness, and how much of a limb is before its start and past its end. All in pixels. */
    static final float HALF = 5, THICK = 2, PAST = 1;

    /**
     * @param end  where it has to go. It stays short of that when it is too far or too near.
     * @param pole where the joint goes, as far as the ends allow
     */
    static Limb bent(Vector3f start, Vector3f end, Vector3f pole, float unit) {
        float half = HALF * unit;
        Vector3f axis = new Vector3f(end).sub(start);
        float span = Math.clamp(axis.length(), 2 * half * FOLDED, 2 * half - .0001f);
        axis.normalize();
        Vector3f out = new Vector3f(pole).fma(-axis.dot(pole), axis).normalize();
        return new Limb(new Vector3f(start), new Vector3f(start).fma(span / 2, axis)
                .fma((float) Math.sqrt(half * half - span * span / 4), out), new Vector3f(start).fma(span, axis), out);
    }

    Vector3f upper() {
        return new Vector3f(joint).sub(start).normalize();
    }

    Vector3f lower() {
        return new Vector3f(end).sub(joint).normalize();
    }

    /** How far it is from straight. */
    float bend() {
        return upper().angle(lower());
    }

    /** An end that is a little nearer when it is almost too far away, so that the joint straightens without a jerk. */
    static Vector3f within(Vector3f start, Vector3f end, float unit) {
        float full = 2 * HALF * unit, free = .93f * full, rest = full - free;
        Vector3f way = new Vector3f(end).sub(start);
        float span = way.length();
        return span <= free ? end : new Vector3f(start).fma((free + rest * (1 - (float) Math.exp((free - span) / rest))) / span,
                way);
    }

    /** The two halves as they are drawn, without the corner at the joint. */
    Box[] boxes(float width, float unit) {
        Vector3f side = new Vector3f(out).cross(new Vector3f(end).sub(start)).normalize();
        return new Box[]{box(start, upper(), side, PAST, HALF, width, unit),
                box(joint, lower(), side, 0, HALF + PAST, width, unit) };
    }

    private static Box box(Vector3f from, Vector3f way, Vector3f side, float before, float past, float width, float unit) {
        return new Box(new Vector3f(from).fma((past - before) / 2 * unit, way), side, way, new Vector3f(side).cross(way),
                new Vector3f(width / 2, (before + past) / 2, THICK).mul(unit));
    }
}
