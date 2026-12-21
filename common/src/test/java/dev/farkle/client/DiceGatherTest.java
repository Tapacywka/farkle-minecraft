package dev.farkle.client;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DiceGatherTest {
    @Test void onlyFreeDiceMoveAndTheyLeaveThroughTheMouth() {
        for (int mask = 1; mask < 64; mask++) {
            Vector3f[] sources = new Vector3f[6];
            for (int i = 0; i < 6; i++) {
                if ((mask & (1 << i)) != 0) sources[i] = new Vector3f(.42f - .17f*i, .053f, .20f + .12f*(i%2));
            }
            var g = new DiceGather(100, sources);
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
                boolean upper = t > g.firstLanding();
                assertEquals(i, g.loaded(t, upper));
                var inside = g.cup(t).invert().transformPosition(g.position(i, t - 1));
                assertTrue(Math.abs(inside.x) < .001 && Math.abs(inside.z) < .001);
                assertTrue(Math.abs(inside.y) + FarkleSession.DIE / 2 < CupThrow.CUP_H / 2);
                assertEquals(CupThrow.loadHeight(upper, 0), inside.y, .005f);
                last = Math.max(last, t);
            }
            assertEquals(g.withdraw, last);
        }
    }

    @Test void visibleLoadStaysBelowTheRimDuringBothShakes() {
        for (int ms = 0; ms <= 630; ms++) {
            float low = CupThrow.loadHeight(false, ms / 1000f);
            float high = CupThrow.loadHeight(true, ms / 1000f);
            assertTrue(low - FarkleSession.DIE / 2 > -.43f * CupThrow.CUP_H);
            assertTrue(high + FarkleSession.DIE / 2 < .5f * CupThrow.CUP_H);
            assertTrue(high - low > FarkleSession.DIE);
        }
    }

    @Test void cupAndBothWristsMatchTheFirstThrowFrame() {
        var g = new DiceGather(0, new Vector3f[]{new Vector3f(.1f, .053f, .38f)});
        assertTrue(g.cup(g.duration).equals(CupThrow.cup(0), .00001f));
        assertTrue(g.arm(false, g.duration).equals(CupThrow.arm(0), .00001f));
        assertTrue(g.arm(true, g.duration).equals(CupThrow.leftArm(0), .00001f));
    }
}
