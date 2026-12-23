package dev.farkle.client;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PouchMotionTest {
    private static final Vector3f LEFT = PickingHands.home(true), RIGHT = PickingHands.home(false);
    private static final float DIE = FarkleSession.DIE;

    @Test void allPairsExchangeAndUndoWithoutLosingEitherDie() {
        for (int i = 0; i < 18; i++) for (int j = 0; j < 6; j++) {
            var take = new PouchMotion.Exchange(i, 18 + j, j, 0, true);
            var undo = new PouchMotion.Exchange(i, 18 + j, j, 0, false);
            int end = take.duration();
            assertTrue(take.position(false, 0).distance(PouchMotion.row(j)) < .0001f);
            assertTrue(take.position(true, 0).distance(PouchMotion.spot(i)) < .0001f);
            assertTrue(take.position(false, end).distance(PouchMotion.spot(i)) < .0001f);
            assertTrue(take.position(true, end).distance(PouchMotion.row(j)) < .0001f);
            for (int t = 0; t <= end; t += 5) {
                var a = take.position(true, t);
                var b = take.position(false, t);
                assertEquals(a, undo.position(true, end - t));
                assertEquals(b, undo.position(false, end - t));
                assertTrue(a.distance(b) > .14f, i + " " + j + " " + t + ": " + a.distance(b));
                assertTrue(take.wrist(true, t, take.left(true) ? LEFT : RIGHT)
                        .distance(take.wrist(false, t, take.left(false) ? LEFT : RIGHT)) > .19f);
                for (int k = 0; k < 6; k++) if (k != j) {
                    checkClear(a, PouchMotion.row(k));
                    checkClear(b, PouchMotion.row(k));
                }
                for (int k = 0; k < 18; k++) if (k != i) {
                    checkClear(a, PouchMotion.spot(k));
                    checkClear(b, PouchMotion.spot(k));
                }
            }
        }
    }

    private static void checkClear(Vector3f at, Vector3f other) {
        var d = other.sub(at).absolute();
        assertTrue(Math.max(d.x, Math.max(d.y, d.z)) >= DIE - .001f, () -> "Clearance: " + d);
    }

    /** The dice lie side by side on the lining, clear of its raised hem, and the row fits between it and the edge. */
    @Test void everythingHasItsPlaceOnTheBoard() {
        for (int i = 0; i < 18; i++) {
            Vector3f p = PouchMotion.spot(i);
            assertTrue(Math.hypot(p.x - PouchMotion.PLACE.x, p.z - PouchMotion.PLACE.z) + .7f * DIE < Leather.CORD + .01f);
            // Turned a little, two dice of this size need no more room than this.
            for (int k = 0; k < i; k++) assertTrue(p.distance(PouchMotion.spot(k)) > 1.3f * DIE);
        }
        for (int i = 0; i < 6; i++) {
            Vector3f p = PouchMotion.row(i);
            assertTrue(p.z + DIE / 2 < FarkleSession.FIELD_EDGE && Math.abs(p.x) + DIE / 2 < FarkleSession.FIELD_EDGE);
            assertTrue(Math.hypot(p.x - CupThrow.REST.x, p.z - CupThrow.REST.z) > CupThrow.CUP_W / 2 + .7f * DIE);
            float angle = (float) Math.atan2(p.z - PouchMotion.PLACE.z, p.x - PouchMotion.PLACE.x);
            Vector3f hem = Leather.hem(angle, 1).add(PouchMotion.PLACE);
            assertTrue(hem.z < p.z - DIE / 2, "hem under the row: " + hem);
        }
    }

    @Test void leatherKeepsItsLengthAndLeavesTheBoardWhole() {
        Vector3f before = null;
        for (int i = 0; i <= 200; i++) {
            float open = i / 200f;
            // From the crease around the bottom to the hem the leather neither stretches nor shrinks.
            float length = 0;
            Vector3f last = null;
            for (float s = .13f; s <= .361f; s += .005f) {
                Vector3f p = Leather.ring(s, open);
                if (last != null) length += p.distance(last);
                last = p;
                assertTrue(p.y >= .005f);
            }
            assertEquals(.23f, length, .012f, "at " + open);
            Vector3f hem = Leather.hem(2.5f, open);
            if (before != null) assertTrue(hem.distance(before) < .02f, "jumps at " + open);
            before = hem;
        }
        assertTrue(Leather.ring(Leather.CORD, 0).x < .05f, "the neck is tied");
        assertEquals(Leather.CORD, Leather.ring(Leather.CORD, 1).x, .01f);
    }

    @Test void everyDieComesOutOfThePouchAndRestsInItsPlace() {
        for (int n = 1; n <= 18; n++) {
            var motion = new PouchMotion(n);
            for (int i = 0; i < n + 6; i++) {
                Vector3f rest = i < n ? PouchMotion.spot(i) : PouchMotion.row(i - n);
                assertTrue(motion.landing(i) <= PouchMotion.READY);
                var end = motion.die(i, PouchMotion.READY, rest);
                assertTrue(new Vector3f(end.x, end.y, end.z).distance(rest) < 1e-4f);
                assertEquals(0, end.w, 1e-4f);
                assertEquals(1, PouchMotion.size(PouchMotion.READY, i, n), 1e-4f);
                Vector3f last = null;
                for (int t = 1000; t <= PouchMotion.READY; t += 5) {
                    var p = motion.die(i, t, rest);
                    var at = new Vector3f(p.x, p.y, p.z);
                    // None sinks into the board or jumps.
                    assertTrue(p.y >= .72f * DIE / 2, n + " " + i + " " + t);
                    if (last != null) assertTrue(at.distance(last) < .025f, n + " " + i + " " + t + ": " + at.distance(last));
                    last = at;
                }
            }
        }
    }

    /** The viewer's own sleeves and the rolling dice keep out of each other's way. */
    @Test void handsLetTheDicePass() {
        var motion = new PouchMotion(7);
        for (int t = 1300; t <= PouchMotion.READY; t += 10) for (boolean left : new boolean[]{true, false}) {
            Vector3f hand = left ? PouchMotion.left(t, LEFT) : PouchMotion.right(t, RIGHT, false);
            var arm = CupThrow.reach(hand, new Vector3f(hand).sub(left ? -.78f : .78f, .55f, 1.62f).normalize(), left).invert();
            for (int i = 0; i < 13; i++) {
                Vector3f rest = i < 7 ? PouchMotion.spot(i) : PouchMotion.row(i - 7);
                var p = motion.die(i, t, rest);
                float size = DIE * PouchMotion.size(t, i, 7);
                Quaternionf turn = PouchMotion.rolling(rest, p.w);
                for (int c = 0; c < 8; c++) {
                    Vector3f v = arm.transformPosition(new Vector3f((c & 1) - .5f, (c >> 1 & 1) - .5f, (c >> 2 & 1) - .5f)
                            .mul(size).rotate(turn).add(p.x, p.y, p.z));
                    boolean inside = Math.abs(v.x - (left ? .375f : -.375f)) < .115f && Math.abs(v.z) < .115f && v.y > .01f && v.y < .74f;
                    assertFalse(inside, "die " + i + " in the sleeve at " + t);
                }
            }
        }
    }

    /** Hands move without jumps, start and end at rest, and putting away leads back to the belt. */
    @Test void handsFollowOneSmoothPath() {
        for (boolean away : new boolean[]{true, false}) for (boolean left : new boolean[]{true, false}) {
            Vector3f rest = left ? LEFT : RIGHT, last = null;
            for (int t = 0; t <= PouchMotion.READY; t += 4) {
                Vector3f p = left ? PouchMotion.left(t, rest) : PouchMotion.right(t, rest, away);
                if (last != null) assertTrue(p.distance(last) < .035f, left + " " + t + ": " + p.distance(last));
                last = p;
            }
            assertTrue(last.distance(rest) < 1e-3f);
            assertTrue((left ? PouchMotion.left(0, rest) : PouchMotion.right(0, rest, away)).distance(rest) < 1e-3f);
        }
        assertEquals(PouchMotion.READY, PouchMotion.backwards(0));
        assertEquals(0, PouchMotion.backwards(PouchMotion.AWAY));
        assertTrue(PouchMotion.bag(PouchMotion.GRAB).at().z > 1.1f && PouchMotion.bag(PouchMotion.GRAB).at().y < 0);
    }

    /** Somebody who has got up from the stool reaches everything without stretching an arm. */
    @Test void standingUpIsEnoughToReach() {
        float unit = PlayerReach.SCALE / 16, worst = 0;
        for (boolean away : new boolean[]{true, false}) for (int t = 0; t <= PouchMotion.READY; t += 10) {
            float rise = PouchMotion.rise(t);
            Vector3f right = PouchMotion.right(t, PlayerReach.rest(false).lerp(PlayerReach.support(false), rise), away);
            Vector3f left = PouchMotion.left(t, PlayerReach.rest(true).lerp(PlayerReach.support(true), rise));
            worst = Math.max(worst, shortBy(rise, right, left, unit));
        }
        assertTrue(worst < .02f, "opening: " + worst);
        for (int i = 0; i < 18; i++) for (int j = 0; j < 6; j++) {
            var swap = new PouchMotion.Exchange(i, 18 + j, j, 0, true);
            for (int t = 0; t < swap.duration(); t += 40) {
                float gap = shortBy(1, swap.wrist(!swap.left(true), t, PlayerReach.support(false)),
                        swap.wrist(swap.left(true), t, PlayerReach.support(true)), unit);
                assertTrue(gap < .015f, "die " + i + " place " + j + ": " + gap);
            }
        }
    }

    private static float shortBy(float rise, Vector3f right, Vector3f left, float unit) {
        Torso body = PlayerReach.back(PlayerReach.aim(new Handwork() {
            @Override public Vector3f hand(boolean useLeft, long now) {
                return new Vector3f(useLeft ? left : right);
            }

            @Override public float rise(long now) {
                return rise;
            }
        }, false, 0, 0), false, unit);
        return Math.max(body.shoulder(1, 6).distance(right), body.shoulder(-1, 6).distance(left)) - Torso.ARM * unit;
    }

    /** Getting up straightens the legs; the feet stay on the rail of the stool. */
    @Test void feetStayOnTheRail() {
        float length = 5 * PlayerReach.SCALE / 16;
        Vector3f thigh = new Vector3f(.23f, -.17f, -1).normalize(), shin = new Vector3f(.04f, -1, .16f).normalize();
        Vector3f foot = new Vector3f(thigh).add(shin).mul(length);
        for (float lift = .01f; lift <= PlayerReach.RISE + .001f; lift += .01f) for (float forward = 0; forward < .13f; forward += .02f) {
            Vector3f a = new Vector3f(thigh), b = new Vector3f(shin);
            PlayerReach.stretch(a, b, length, lift, forward);
            assertEquals(1, a.length(), .01f);
            assertEquals(1, b.length(), .01f);
            assertTrue(a.add(b).mul(length).add(0, lift, -forward).distance(foot) < .012f, "at " + lift);
        }
        // Seat, feet and stool agree with each other: this is how high above the floor of the table the soles are.
        float unit = PlayerReach.SCALE / 16, sole = 1 + PlayerReach.NECK - 13 * unit + foot.y - unit;
        assertEquals(TableMeshes.FOOT_REST, sole, .01f);
        assertEquals(TableMeshes.STOOL_SEAT, 1 + PlayerReach.NECK - 15 * unit, .01f);
    }
}
