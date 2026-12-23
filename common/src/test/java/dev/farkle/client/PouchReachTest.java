package dev.farkle.client;

import dev.farkle.game.DieKind;
import dev.farkle.table.Pouch;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

/** Whoever looks at a die of a full pouch really takes it up. */
class PouchReachTest {
    private static final float UNIT = .9375f / 16;

    @Test void everyDieOfAFullPouchIsWithinReach() {
        var report = new StringBuilder();
        float worst = 0;
        for (int die = 0; die < 18; die++) {
            long now = 10_000;
            var spread = new PouchSpread(Pouch.open(Collections.nCopies(18, DieKind.LUCKY), 0),
                    new TableSide(Vec3.ZERO, new Quaternionf()), true, new TableAudio(), 0, now);
            assertFalse(spread.busy(now));
            spread.lift(die, now);
            float gap = 0;
            for (long t = now; spread.busy(t); t += 20) {
                var aim = PlayerReach.aim(spread, false, 0, t);
                Torso body = PlayerReach.back(aim, false, UNIT);
                for (int side = -1; side <= 1; side += 2) {
                    gap = Math.max(gap, body.shoulder(side, 6).distance(side < 0 ? aim.left() : aim.right())
                            - Torso.ARM * UNIT);
                }
            }
            Vector3f at = PouchMotion.spot(die);
            report.append(String.format("%n%d at %.2f %.2f: %.3f", die, at.x, at.z, gap));
            worst = Math.max(worst, gap);
        }
        assertTrue(worst < .012f, "arms too short:" + report);
    }

    @Test void theOtherOneComesWhileThePouchIsPutAway() {
        for (Pouch.End end : new Pouch.End[]{Pouch.End.THROW, Pouch.End.STOW, Pouch.End.CANCEL}) {
            var spread = new PouchSpread(Pouch.open(Collections.nCopies(18, DieKind.LUCKY), 0),
                    new TableSide(Vec3.ZERO, new Quaternionf()), true, new TableAudio(), 0, 0);
            long closed = 5000;
            assertFalse(spread.hiding(closed));
            spread.close(end, closed);
            boolean stranger = end == Pouch.End.THROW; // only against them the dice are thrown from the row
            assertEquals(stranger, spread.hiding(closed), "with the first dice that go back");
            assertFalse(spread.lifted(closed + 900), "the dice are still being swept in");
            long up = closed;
            while (stranger && !spread.lifted(up)) up += 10;
            assertFalse(spread.done(up + 500), "the pouch is still on its way to the belt");
            assertTrue(spread.done(up + 6000) || end == Pouch.End.STOW, "it is put away");
        }
    }
}
