package dev.farkle.client;

import org.joml.Vector3f;

/** How far the joints of a body go. All angles are in radians and seen from the trunk. */
final class Anatomy {
    /** A shoulder turns the arm this far inwards and outwards about itself without effort, and at most. */
    private static final float INWARDS = rad(62), OUTWARDS = rad(25), MOST_INWARDS = rad(90), MOST_OUTWARDS = rad(50),
            LIFTED = rad(38);

    private Anatomy() {
    }

    private static float rad(double degrees) {
        return (float) Math.toRadians(degrees);
    }

    /**
     * How far an arm is turned about itself from one that has been lifted there straight from beside the body.
     *
     * @param arm its joint is the elbow
     * @return above 0 inwards, as when the hand goes to the belly, below 0 outwards
     */
    static float twist(Torso torso, int side, Limb arm) {
        Vector3f way = torso.turn().transformInverse(arm.upper()), out = torso.turn().transformInverse(new Vector3f(arm.out()));
        out.fma(-out.dot(way), way);
        // The back of a hanging arm, turned the shortest way with the arm.
        float turn = way.z / Math.max(1 - way.y, 1e-6f);
        Vector3f back = new Vector3f(-way.x * turn, way.z, 1 - way.z * turn);
        return -side * (float) Math.atan2(new Vector3f(back).cross(out).dot(way), back.dot(out));
    }

    /** How far this arm is turned beyond what a shoulder can do, 0 when it can. */
    static float beyond(Torso torso, int side, Limb arm) {
        float twist = twist(torso, side, arm);
        return Math.max(0, Math.max(twist - MOST_INWARDS, -MOST_OUTWARDS - LIFTED * lifted(torso, arm) - twist));
    }

    /**
     * How far a raised upper arm points behind the back beyond what a shoulder can do, 0 when it can. One that hangs goes back
     * without effort, one at the height of the shoulder hardly: whoever scratches their head has the elbow at their side.
     */
    static float behind(Torso torso, Limb arm) {
        Vector3f way = torso.turn().transformInverse(arm.upper());
        float raised = Ease.smooth(way.y, -.6f, -.25f);
        return raised * Math.max(0, way.z - .65f + .3f * Math.clamp((way.y + .3f) / .6f, 0, 1));
    }

    /** What it costs to hold an arm like this, 0 when it hangs beside the body. */
    static float effort(Torso torso, int side, Limb arm) {
        float twist = twist(torso, side, arm), up = Math.max(0, arm.upper().y);
        float far = Math.max(0, Math.max(twist - INWARDS, -OUTWARDS - LIFTED * lifted(torso, arm) - twist));
        return .25f * twist * twist + 6 * far * far + 4 * up * up;
    }

    // An arm that has been lifted to the height of the shoulder turns outwards further, like that of somebody who waves.
    private static float lifted(Torso torso, Limb arm) {
        return Ease.smooth(torso.turn().transformInverse(arm.upper()).y, -.85f, -.1f);
    }
}
