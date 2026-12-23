package dev.farkle.client;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The prop stays on the board when the wrist withdraws. All times are relative to the shake. */
final class CupCycle {
    static final int PICKUP_MS = 760;
    static final int LIFT_MS = 455;

    private CupCycle() {}

    static float ease(float t, float start, float end) {
        return PickingHands.smooth((t-start)/(end-start));
    }

    static Matrix4f parked() {
        return new Matrix4f().translate(CupThrow.REST);
    }

    static Matrix4f throwPose(float time, boolean reloaded, boolean outside) {
        if (time >= CupThrow.SET_DOWN) return parked();
        if (time < 0) {
            float lift = ease(time, -LIFT_MS / 1000f, 0);
            Matrix4f end = throwPose(0, false, outside);
            Vector3f center = new Vector3f(CupThrow.REST).lerp(end.getTranslation(new Vector3f()), lift);
            center.y += .105f*4*lift*(1-lift);
            return new Matrix4f().translate(center).rotate(new Quaternionf().slerp(
                    end.getNormalizedRotation(new Quaternionf()), lift));
        }
        Matrix4f cup = reloaded ? CupThrow.reloaded(time) : CupThrow.cup(time);
        // Keep the shake between chest and board. From the flip on all viewpoints share the same path.
        if (outside && time < CupThrow.FLIP) {
            float blend = ease(time, CupThrow.SECOND_BACK, CupThrow.FLIP);
            float z = .79f + .16f*(cup.m32()-1.08f);
            float y = .158f + .48f*cup.m31(); // over the dice that have been set aside
            cup.m32(z + blend*(cup.m32()-z));
            cup.m31(y + blend*(cup.m31()-y));
        }
        return cup;
    }
}
