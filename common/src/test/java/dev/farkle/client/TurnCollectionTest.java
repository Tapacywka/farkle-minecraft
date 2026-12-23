package dev.farkle.client;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TurnCollectionTest {
    @Test void allSixTravelFromRowAndFieldToAStationaryCup() {
        for (int kept = 0; kept <= 5; kept++) {
            Vector3f[] from = new Vector3f[6];
            for (int i = 0; i < 6; i++) from[i] = new Vector3f(i * .17f - .59f, .053f, i < kept ? .71125f : .16f);
            DiceGather g = new DiceGather(100, from, true, 1);
            assertEquals(6, g.count);
            for (int slot = 0; slot < 6; slot++) {
                int i = g.die(slot);
                assertEquals(from[i], g.position(i, 0));
                int end = g.landing(slot);
                assertTrue(g.visible(i, end - 1));
                assertFalse(g.visible(i, end));
                var last = g.position(i, end - 1);
                for (boolean outside : new boolean[]{true, false}) {
                    var first = g.cup(end, outside).transformPosition(CupLoad.rest(slot, 6));
                    assertTrue(last.distance(first) < .005f);
                    assertTrue(g.cup(g.down, outside).equals(CupCycle.parked(), .00001f));
                    assertTrue(g.cup(g.duration - 1, outside).equals(CupCycle.parked(), .00001f));
                }
            }
        }
    }
}
