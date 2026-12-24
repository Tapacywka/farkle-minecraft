package dev.farkle.client;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PouchGripTest {
    @Test void exchangeIsHiddenAndOnlyTurnsAboveTheRim() {
        for (int ms = -565; ms <= 565; ms++) {
            var g = PouchGrip.sample(2000 + ms, ms, 2.1f, -1.7f);
            var p = g.tilt().transformInverse(new Vector3f(g.die()).sub(g.bag()));
            if (ms == 0) assertTrue(p.y + PouchGrip.SIZE / 2 < .04f);
            if (p.y < .24f) {
                assertTrue(Math.abs(p.x) < .01f);
                assertEquals(0, g.spin().angle());
            }
            var prev = PouchGrip.sample(1999 + ms, ms - 1, 2.1f, -1.7f);
            assertTrue(prev.fist().distance(g.fist()) < .005f);
        }
    }

    /** Nothing is in the hand before it has been in the pouch, and the first die appears out of sight. */
    @Test void theHandGoesInEmpty() {
        var clock = new PouchGrip.Clock(0);
        int first = 0;
        while (clock.emptyHanded(first)) first++;
        assertTrue(first > 0);
        assertTrue(clock.drawn(first));
        var g = clock.grip(first, 0, 0);
        assertTrue(g.tilt().transformInverse(new Vector3f(g.die()).sub(g.bag())).y + PouchGrip.SIZE / 2 < .04f);
        clock.draw(2000);
        assertFalse(clock.emptyHanded(2001), "the die before is put back");
        clock.close(5000);
        assertFalse(clock.emptyHanded(5400));

        var hasty = new PouchGrip.Clock(0);
        hasty.close(100);
        assertTrue(hasty.emptyHanded(600), "closed before anything was taken");
    }

    @Test void contactTracksTurnedChamferedDie() {
        float half = PouchGrip.SIZE / 2;
        for (int i = 0; i < 100; i++) {
            var grip = PouchGrip.sample(1000, 565, i * .149f, i * -.217f);
            var direction = new Vector3f(.7f, -.62f, .8f).sub(grip.die()).normalize();
            float max = 0;
            for (int x : new int[]{-1, 1}) for (int y : new int[]{-1, 1}) for (int z : new int[]{-1, 1}) {
                for (int axis = 0; axis < 3; axis++) {
                    var p = new Vector3f(x, y, z).mul(half);
                    p.setComponent(axis, p.get(axis) * (1 - 2 * TableMeshes.CUT));
                    max = Math.max(max, p.rotate(grip.spin()).rotate(grip.wrist()).dot(direction));
                }
            }
            assertEquals(max - .009f, grip.fist().distance(grip.die()), .00001f);
        }
    }
}
