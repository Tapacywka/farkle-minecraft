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

    /** Whoever is glad shakes the cup this much longer, twice more to and fro. */
    static final float LONGER = 1.4f;
    private static final int TWICE = 2;

    /** Before a throw that decides the match the cup stands on the dice this much longer. */
    static final float HELD = 1.1f;
    /** From so long before that on the hand comes to a halt. */
    private static final float HALT = .12f;

    private CupCycle() {
    }

    /**
     * The moment of a throw at which another person is after so many seconds.
     *
     * @param longer how much longer they shake the cup
     * @param held   how much longer they leave it on the dice
     */
    static float outside(float seconds, float longer, float held) {
        if (seconds < 0) return seconds / DiceGather.CALM;
        float made = seconds * Tempo.SPEED, since = made - CupThrow.SHAKE_UP;
        if (longer > 0 && since > 0) {
            // The cup stands still at both ends of the shake, so that it can go back and come again.
            float far = (CupThrow.SECOND_UP - CupThrow.SHAKE_UP) / 2;
            if (since < longer) return CupThrow.SHAKE_UP + far * (1 - (float) Math.cos(2 * Math.PI * TWICE * since / longer));
            made -= longer;
        }
        made = own(made, held);
        return made < CLEAR ? made : CLEAR + (made - CLEAR) / CALM;
    }

    /** The same with the viewer's own hands, which are neither slower nor shake for longer. */
    static float own(float seconds, float held) {
        float since = seconds - CupThrow.REVEAL + HALT;
        if (held <= 0 || since <= 0) return seconds;
        if (since < 2 * HALT) return seconds - since * since / (4 * HALT);
        return Math.max(CupThrow.REVEAL, seconds - held);
    }

    /** The other way round: when a moment of the throw is shown, for the last time. */
    static float shown(float moment, boolean outside, float longer, float held) {
        float still = moment >= CupThrow.REVEAL ? held : 0;
        if (!outside) return moment + still;
        float made = still + (moment > CLEAR ? CLEAR + (moment - CLEAR) * CALM : moment);
        return Tempo.time(moment > CupThrow.SHAKE_UP ? made + longer : made);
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
