package dev.farkle.client;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The prop stays on the board when the wrist withdraws. All times are relative to the shake. */
final class CupCycle {
    static final int PICKUP_MS = 760;
    static final int LIFT_MS = 455;
    /** Up to the first of these heights others see the cup where its owner does, and it never gets to the second one. */
    private static final float LOW = .27f, HIGH = .42f;

    /** From when the cup is clear of the dice, another person takes this much longer to set it aside. */
    private static final float CLEAR = 1.55f, CALM = 1.35f;

    private CupCycle() {
    }

    /** The moment of a throw at which another person is after so many seconds. */
    static float outside(float seconds) {
        if (seconds < 0) return seconds / DiceGather.CALM;
        float made = seconds * Tempo.SPEED;
        return made < CLEAR ? made : CLEAR + (made - CLEAR) / CALM;
    }

    /** The other way round: when a moment of the throw is shown. */
    static float shown(float moment, boolean outside) {
        return !outside ? moment : Tempo.time(moment > CLEAR ? CLEAR + (moment - CLEAR) * CALM : moment);
    }

    static Matrix4f parked() {
        return new Matrix4f().translate(CupThrow.REST);
    }

    static Matrix4f throwPose(float time, boolean reloaded, boolean outside) {
        if (time >= CupThrow.SET_DOWN) return parked();
        if (time < 0) {
            float lift = Ease.smooth(time, -LIFT_MS / 1000f, 0);
            Matrix4f end = throwPose(0, false, outside);
            Vector3f center = new Vector3f(CupThrow.REST).lerp(end.getTranslation(new Vector3f()), lift);
            center.y += .105f * 4 * lift * (1 - lift);
            return new Matrix4f().translate(center).rotate(new Quaternionf().slerp(
                    end.getNormalizedRotation(new Quaternionf()), lift));
        }
        Matrix4f cup = reloaded ? CupThrow.reloaded(time) : CupThrow.cup(time);
        // The shake is between chest and board. From the flip on the path is the same from every viewpoint.
        if (outside && time < CupThrow.FLIP) {
            float blend = Ease.smooth(time, CupThrow.SECOND_BACK, CupThrow.FLIP);
            float z = .79f + .16f * (cup.m32() - 1.08f);
            float y = .158f + .48f * cup.m31(); // over the dice that have been set aside
            cup.m32(z + blend * (cup.m32() - z));
            cup.m31(y + blend * (cup.m31() - y));
        }
        // Nobody lifts it above their own shoulders to turn it over.
        if (outside && cup.m31() > LOW) cup.m31(LOW + (HIGH - LOW) * (float) Math.tanh((cup.m31() - LOW) / (HIGH - LOW)));
        return cup;
    }
}
