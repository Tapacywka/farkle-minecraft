package dev.farkle.client;

import dev.farkle.game.DieKind;
import dev.farkle.game.Stake;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Stakes are moved by hands, never jump and never lie where dice come to rest. */
class StakesTest {
    private static final float UNIT = PlayerReach.SCALE / 16;
    private static final TableSide NEAR = new TableSide(Vec3.ZERO, new Quaternionf()),
            FAR = new TableSide(Vec3.ZERO, new Quaternionf().rotationY((float) Math.PI));
    private static final List<Stake> BOTH = List.of(Stake.of(16, DieKind.LUCKY), Stake.of(16, DieKind.PIE));

    /** Follows one side while it lays its stake out and one side wins; both sit there. */
    private static void watch(int side, int winner, Sitting way) {
        var stakes = new Stakes(BOTH, false, 7);
        var seated = new Seated(way, UNIT, 1);
        stakes.sit(side, way);
        long end = 10_000;
        Vector3f[] before = new Vector3f[2];
        String who = "side " + side + ", " + winner + " wins, " + way + ": ";
        for (long now = 0; now < end; now += 16) {
            if (now == 496) for (int i = 0; i < 2; i++) stakes.lay(i, new TableAudio(), i == 0 ? NEAR : FAR, now);
            if (now == 3200) {
                assertTrue(stakes.laid(now));
                stakes.take(winner, true, null, new TableAudio(), winner == 0 ? NEAR : FAR, now);
            }
            Posture body = seated.at(stakes.work(side, now), .016f, now);
            for (int i = 0; i < 2; i++) {
                Vector3f at = stakes.place(i, now);
                if (at == null) continue;
                if (before[i] != null) {
                    assertTrue(at.distance(before[i]) < .05f, who + "a stake jumps at " + now + " by " + at.distance(before[i]));
                }
                boolean moves = before[i] != null && at.distance(before[i]) > 1e-4f;
                before[i] = at;
                // The loser pushes theirs as far as the middle.
                boolean pushed = i != winner && now <= 3200 + Stakes.CALM * (QuietHands.TAKE + QuietHands.CARRY);
                int mover = now < 3200 || pushed ? i : winner;
                if (!moves || mover != side) continue;
                // Seen from the seat of the one who moves it.
                Vector3f here = i == side ? new Vector3f(at) : new Vector3f(-at.x, at.y, -at.z);
                boolean left = i == side;
                Vector3f hand = left ? body.left() : body.right();
                float gap = body.arm(left ? -1 : 1, 6).end().distance(hand);
                assertTrue(gap < .015f, who + "out of reach by " + gap + " at " + now + ", hand " + hand);
                float off = (float) Math.hypot(hand.x - here.x, hand.z - here.z);
                assertTrue(off < .09f, who + "the hand is " + off + " beside what it moves at " + now);
            }
        }
        assertTrue(stakes.gone(end));
        assertNull(stakes.work(side, end));
    }

    @Test void handsMoveThem() {
        for (int side = 0; side < 2; side++) for (int winner = 0; winner < 2; winner++) {
            for (Sitting way : Sitting.STOOL) watch(side, winner, way);
            for (Sitting way : Sitting.GROUND) watch(side, winner, way);
        }
    }

    @Test void theyGoToTheWinnerAlsoWhenTheLoserIsAway() {
        var stakes = new Stakes(BOTH, true, 7);
        stakes.lie(0, 0);
        stakes.lie(1, 0);
        assertTrue(stakes.laid(0));
        assertFalse(stakes.gone(5000));
        stakes.take(0, false, DieKind.ODD, new TableAudio(), NEAR, 5000);
        assertFalse(stakes.gone(5100));
        assertNull(stakes.work(1, 5600), "nobody is there");
        assertNotNull(stakes.arm(false, false, 5000 + 1340));
        assertTrue(stakes.gone(9000));
        assertNull(stakes.arm(false, false, 9000));
        assertEquals(new Stake(32, List.of(DieKind.LUCKY, DieKind.PIE)), stakes.pot());
    }

    /** Stones at the same height whose faces look the same way would flicker where they overlap. */
    @Test void everyStoneLiesForItself() {
        float highest = 0;
        for (int sum : Stake.SUMS) for (int seed = 0; seed < 200; seed++) {
            var heap = Stakes.heap(sum, seed);
            for (int i = 0; i < heap.size(); i++) {
                Vector3f at = heap.get(i).at();
                highest = Math.max(highest, at.y + Stakes.THICK / 2);
                for (int j = 0; j < i; j++) {
                    Vector3f other = heap.get(j).at();
                    if (Math.hypot(at.x - other.x, at.z - other.z) >= Stakes.REACH) continue;
                    Vector3f up = new Vector3f(0, 0, 1).rotate(heap.get(i).turn()), up2 = new Vector3f(0, 0, 1).rotate(heap.get(j).turn());
                    assertTrue(Math.abs(at.y - other.y) > .004f || Math.abs(up.dot(up2)) < .99f,
                            sum + " emeralds, seed " + seed + ": " + i + " and " + j + " lie in the same place");
                }
            }
        }
        assertTrue(highest < .15f, "a tower of " + highest);
    }

    @Test void withoutStakesNothingHappens() {
        var none = new Stakes(Stake.NOTHING, true, 7);
        none.lay(0, new TableAudio(), NEAR, 0);
        none.take(0, true, null, new TableAudio(), NEAR, 0);
        assertTrue(none.laid(0) && none.gone(0) && none.isEmpty());
        assertNull(none.arm(true, false, 100));
    }

    /** No die comes to rest where a stake lies or passes through it on the way. */
    @Test void diceKeepAway() {
        float nearest = 9, passing = 9;
        for (int mask : new int[]{63, 31, 15, 7, 3, 1}) for (int seed = 0; seed < 700; seed++) {
            var motion = new DiceMotion(new Random(seed), mask, true, List.of());
            for (var track : motion.tracks) {
                if (track == null) continue;
                nearest = Math.min(nearest, clear(track.position(motion.duration)));
                for (int ms = 0; ms < motion.duration; ms += 12) passing = Math.min(passing, clear(track.position(ms)));
            }
        }

        assertTrue(nearest > 0, "a die lies on a stake: " + nearest);
        assertTrue(passing > -.03f, "a die rolls through a stake: " + passing);
    }

    // From the side of a die to the nearest emerald or staked die, those of the owner and those across the table.
    private static float clear(Vector3f die) {
        float best = 9;
        for (int side = 1; side >= -1; side -= 2) {
            float x = side * die.x - Stakes.PLACE.x, z = side * die.z - Stakes.PLACE.z;
            float dx = Math.max(0, Math.abs(x) - .1f), dz = Math.max(0, Math.abs(z - .06f) - .19f);
            best = Math.min(best, (float) Math.hypot(dx, dz) - Board.DIE * .6f);
        }
        return best;
    }
}
