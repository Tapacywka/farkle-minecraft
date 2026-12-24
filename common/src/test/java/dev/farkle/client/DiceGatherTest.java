package dev.farkle.client;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DiceGatherTest {
    @Test void onlyFreeDiceMoveAndTheyLeaveThroughTheMouth() {
        for (int mask = 1; mask < 64; mask++) {
            Vector3f[] sources = new Vector3f[6];
            for (int i = 0; i < 6; i++) {
                if ((mask & (1 << i)) != 0) sources[i] = new Vector3f(.42f - .17f * i, .053f, .2f + .12f * (i % 2));
            }
            var g = new DiceGather(100, sources, false, 1);
            int last = 0;
            for (int i = 0; i < 6; i++) {
                if (sources[i] == null) {
                    assertFalse(g.visible(i, 0));
                    continue;
                }
                assertEquals(sources[i], g.position(i, g.contact(i)));
                int t = g.pour;
                while (t <= g.withdraw && g.visible(i, t)) t++;
                assertTrue(t <= g.withdraw);
                int slot = 0;
                while (g.die(slot) != i) slot++;
                assertEquals(g.landing(slot), t);
                var inside = g.cup(t, false).invert().transformPosition(g.position(i, t - 1));
                assertTrue(inside.distance(CupLoad.rest(slot, g.count)) < .005f);
                assertTrue(Math.abs(inside.y) + Board.DIE / 2 < CupThrow.CUP_H / 2);
                last = Math.max(last, t);
            }
            assertEquals(g.withdraw, last);
        }
    }

    @Test void visibleLoadStaysBelowTheRimDuringBothShakes() {
        for (int count = 1; count <= 6; count++) {
            CupLoad load = new CupLoad(count, count < 6);
            float travel = 0;
            for (int ms = 0; ms <= CupLoad.HIDDEN_MS; ms++) {
                for (int i = 0; i < count; i++) {
                    Vector3f p = load.position(i, ms);
                    assertTrue(p.y - .053f >= CupLoad.BOTTOM);
                    assertTrue(p.y + .053f <= .5f * CupThrow.CUP_H);
                    assertTrue(Math.max(Math.abs(p.x), Math.abs(p.z)) + .053f <= CupLoad.HOLLOW);
                    if (i >= 2) assertTrue(p.y - load.position(i - 2, ms).y >= Board.DIE - 1e-6f);
                    travel = Math.max(travel, p.distance(CupLoad.rest(i, count)));
                }
            }
            assertTrue(travel > .01f);
        }
    }

    @Test void cupAndBothWristsMatchTheFirstThrowFrame() {
        var g = new DiceGather(0, new Vector3f[]{new Vector3f(.1f, .053f, .38f) }, false, 1);
        var start = CupThrow.reloaded(0);
        assertTrue(g.cup(g.duration, false).equals(start, .00001f));
        assertTrue(g.arm(false, g.duration).equals(CupThrow.holdingArm(start, 0), .00001f));
        assertTrue(g.arm(true, g.duration).equals(CupThrow.supportingArm(start, 0), .00001f));
    }
}
