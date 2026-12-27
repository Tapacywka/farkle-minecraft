package dev.farkle.client;

import dev.farkle.game.DieKind;
import dev.farkle.game.PouchKind;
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
            var spread = new PouchSpread(PouchKind.PLAIN, Pouch.open(Collections.nCopies(18, DieKind.LUCKY), 0),
                    new TableSide(Vec3.ZERO, new Quaternionf()), true, new TableAudio(), 0, now);
            assertFalse(spread.busy(now));
            spread.lift(die, now);
            float gap = 0;
            for (long t = now; spread.busy(t); t += 20) {
                var aim = PlayerReach.aim(spread, Sitting.OVER, 0, t);
                Torso body = Torso.working(Sitting.OVER, UNIT, aim, 0, 1).body();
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
}
