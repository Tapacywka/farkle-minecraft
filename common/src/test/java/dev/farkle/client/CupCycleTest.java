package dev.farkle.client;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class CupCycleTest {
    @Test void continuityAtPickupReloadAndRelease() {
        var gather = new DiceGather(0, new Vector3f[]{new Vector3f(.1f, .053f, .2f), null, null, null, null, null}, false, 1);
        for (boolean outside : new boolean[]{true, false}) {
            var rest = CupCycle.parked();
            assertTrue(rest.equals(CupCycle.throwPose(-CupCycle.LIFT_MS / 1000f, false, outside), 1e-5f));
            assertTrue(rest.equals(gather.cup(0, outside), 1e-5f));
            assertTrue(gather.cup(gather.duration, outside).equals(CupCycle.throwPose(0, true, outside), 1e-4f));
            assertTrue(CupCycle.throwPose(-.0001f, false, outside).equals(CupCycle.throwPose(0, false, outside), 1e-4f));
            for (boolean reload : new boolean[]{true, false}) {
                assertTrue(rest.equals(CupCycle.throwPose(CupThrow.SET_DOWN - .0001f, reload, outside), .002f));
                assertTrue(rest.equals(CupCycle.throwPose(CupThrow.DURATION, reload, outside), 1e-5f));
            }
        }
    }

    @Test void allViewsAgreeDuringSpill() {
        for (int ms = 630; ms <= 1960; ms++) {
            for (boolean reload : new boolean[]{true, false}) {
                // Other people only do not lift it as high.
                var physical = CupCycle.throwPose(ms * .001f, reload, false);
                var seen = CupCycle.throwPose(ms * .001f, reload, true);
                assertTrue(seen.m31() <= physical.m31() + 1e-6f && physical.m31() - seen.m31() < .25f, "at " + ms);
                assertTrue(physical.equals(seen.m31(physical.m31()), 1e-6f), "at " + ms);
            }
        }
    }
}
