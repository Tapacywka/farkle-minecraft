package dev.farkle.client;

import dev.farkle.game.FarkleGame;
import dev.farkle.game.PouchKind;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CupUnloadTest {
    private static final float UNIT = .9375f / 16;

    private static Vector3f at(int die, float t) {
        var p = CupUnload.die(die, 6, t);
        return new Vector3f(p.x, p.y, p.z);
    }

    @Test void theCupStandsWhereItStoodAndTheDiceAreGone() {
        assertTrue(CupUnload.cupAt(0).equals(CupCycle.parked(), 1e-5f));
        assertTrue(CupUnload.cupAt(CupUnload.DOWN).equals(CupCycle.parked(), 1e-5f));
        for (int i = 0; i < 6; i++) {
            assertTrue(at(i, 0).distance(CupLoad.rest(i, 6).add(CupThrow.REST)) < 1e-5f, "in the cup at first");
            assertEquals(0, CupUnload.die(i, 6, CupUnload.DOWN).w, 1e-6f, "in the pouch at last");
        }
    }

    @Test void nothingJumpsOrFallsThroughTheTable() {
        for (int i = 0; i < 6; i++) {
            for (int t = 0; t < CupUnload.DURATION; t += 4) {
                Vector3f p = at(i, t), next = at(i, t + 4);
                assertTrue(p.distance(next) < .024f, "die " + i + " at " + t + " moves " + p.distance(next));
                if (CupUnload.die(i, 6, t).w > .99f) {
                    assertTrue(p.y > Board.DIE / 2 - .002f, "die " + i + " at " + t + ": " + p);
                }
            }
        }
    }

    /** The arms are long enough for one who is seen from outside. */
    @Test void bothHandsGetThere() {
        var unload = new CupUnload(PouchKind.PLAIN, PackedDie.fresh(FarkleGame.ORDINARY), new TableSide(Vec3.ZERO, new Quaternionf()),
                true, new TableAudio(), 0);
        float worst = 0;
        for (int t = 0; !unload.done(t); t += 20) {
            var aim = PlayerReach.aim(unload, Sitting.OVER, 0, t);
            Torso body = Torso.working(Sitting.OVER, UNIT, aim, 0, 1).body();
            for (int side = -1; side <= 1; side += 2) {
                worst = Math.max(worst, body.shoulder(side, 6).distance(side < 0 ? aim.left() : aim.right())
                        - Torso.ARM * UNIT);
            }
        }
        assertTrue(worst < .02f, "arms too short by " + worst);
    }
}
