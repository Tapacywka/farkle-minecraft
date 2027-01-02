package dev.farkle.client;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** What the viewer's own hands show. */
class OwnGestureTest {
    private static final OwnGesture.Eyes SEATED = new TableCamera().eyes(0);
    private static final OwnGesture.Eyes LEANING = new OwnGesture.Eyes(TableCamera.PICK_EYE,
            (float) Math.toRadians(TableCamera.PICK_PITCH));

    private static Vector3f fist(Matrix4f arm, boolean left) {
        return arm.transformPosition(new Vector3f((left ? 6 : -6) / 16f, .75f, 0));
    }

    /** The lowest corner of the fist. */
    private static float lowest(Matrix4f arm, boolean left) {
        float low = 9;
        for (int i = 0; i < 4; i++) low = Math.min(low, arm.transformPosition(
                new Vector3f((left ? 6 : -6) / 16f + (i % 2 * 4 - 2) / 16f, .75f, (i / 2 * 4 - 2) / 16f)).y);
        return low;
    }

    /** Through the arms as they are drawn, with the hands over the board before and nothing afterwards. */
    @Test void handsNeverHurryNorSinkIntoTheTable() {
        for (OwnGesture gesture : OwnGesture.ALL) for (OwnGesture.Eyes eyes : new OwnGesture.Eyes[]{SEATED, LEANING}) {
            boolean seated = gesture == OwnGesture.WIN || gesture == OwnGesture.LOSE;
            if (seated != (eyes == SEATED)) continue;
            var arms = new OwnArms();
            var hands = new PickingHands();
            String name = "gesture " + OwnGesture.ALL.indexOf(gesture);
            for (boolean left : new boolean[]{false, true}) {
                Vector3f last = null, pace = null;
                for (long now = 10_000; now < 14_500; now += 8) {
                    float time = (now - 11_000) / 1000f;
                    Matrix4f shown = time < 0 || time >= gesture.length ? null : gesture.arm(left, time, eyes);
                    Matrix4f arm = shown != null ? arms.follow(left, shown, gesture, now)
                            : arms.follow(left, seated ? null : hands.pose(left, null, 1, now), hands, now);
                    if (arm == null) {
                        last = pace = null;
                        continue;
                    }
                    assertEquals(CupThrow.ARM_STRETCH, arm.transformDirection(new Vector3f(0, 1, 0)).length(), 1e-4f, name + " is stretched at " + time);
                    Vector3f at = fist(arm, left);
                    if (Math.abs(at.x) < 1 && at.z < 1) {
                        assertTrue(lowest(arm, left) > -.012f, name + " in the table at " + time + ": " + lowest(arm, left));
                    }
                    if (last != null) {
                        Vector3f speed = new Vector3f(at).sub(last).div(.008f);
                        assertTrue(speed.length() < 5, name + " hurries at " + time + ": " + speed.length());
                        if (pace != null) {
                            float change = speed.distance(pace);
                            assertTrue(change < 1, name + " jerks at " + time + ": " + change);
                        }
                        pace = speed;
                    }
                    last = at;
                }
            }
        }
    }

    /** The hand comes to a halt on the cup, stands still, and everything after that is just later. */
    @Test void theCupStaysOnTheDice() {
        float held = CupCycle.HELD, last = 0;
        for (boolean outside : new boolean[]{false, true}) {
            for (float t = last = 0; t < 5; t += .004f) {
                float moment = outside ? CupCycle.outside(t, 0, held) : CupCycle.own(t, held);
                assertTrue(moment >= last - 1e-5f && moment - last < .006f, "a seam at " + t);
                last = moment;
            }
            for (float moment : new float[]{.1f, CupThrow.SLAM, CupThrow.TURN, CupThrow.REVEAL, CupThrow.SPILL_START,
                    CupThrow.DURATION}) {
                float shown = CupCycle.shown(moment, outside, 0, held);
                assertEquals(moment, outside ? CupCycle.outside(shown, 0, held) : CupCycle.own(shown, held), 1e-3f);
            }
        }
    }

    @Test void aThrowDecidesWhenMuchIsAtRiskAndLittleIsMissing() {
        assertTrue(Feelings.decides(600, 300, 5000));
        assertFalse(Feelings.decides(600, 700, 5000), "the goal is far away");
        assertFalse(Feelings.decides(200, 300, 5000), "nothing much is at risk");
        assertFalse(Feelings.decides(900, 0, 5000), "they have won already if they stop");
        assertTrue(Feelings.decides(300, 150, 1000));
    }
}
