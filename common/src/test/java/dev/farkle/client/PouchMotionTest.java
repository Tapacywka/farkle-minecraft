package dev.farkle.client;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

class PouchMotionTest {
    private static final Vector3f LEFT = PickingHands.home(true), RIGHT = PickingHands.home(false);
    private static final float DIE = Board.DIE;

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

    /** The dice lie side by side, clear of the pouch next to them, and the row fits between them and the edge. */
    @Test void everythingHasItsPlaceOnTheBoard() {
        for (int i = 0; i < 18; i++) {
            Vector3f p = PouchMotion.spot(i);
            assertTrue(Math.abs(p.x) + .7f * DIE < Board.FIELD_EDGE && p.z + .7f * DIE < Board.KEPT_ROW - DIE / 2,
                    "clear of the row");
            // Turned a little, two dice of this size need no more room than this.
            for (int k = 0; k < i; k++) assertTrue(p.distance(PouchMotion.spot(k)) > 1.3f * DIE);
            clearOfThePouch(p, "spot " + i);
        }
        for (int i = 0; i < 6; i++) {
            Vector3f p = PouchMotion.row(i);
            assertTrue(p.z + DIE / 2 < Board.FIELD_EDGE && Math.abs(p.x) + DIE / 2 < Board.FIELD_EDGE);
            assertTrue(Math.hypot(p.x - CupThrow.REST.x, p.z - CupThrow.REST.z) > CupThrow.CUP_W / 2 + .7f * DIE);
            clearOfThePouch(p, "row " + i);
        }
    }

    private static void clearOfThePouch(Vector3f die, String what) {
        var bag = PouchMotion.bag(PouchMotion.READY);
        for (float y = 0; y <= .27f; y += .03f) {
            Vector3f axis = bag.point(new Vector3f(0, y, 0));
            assertTrue(Math.hypot(axis.x - die.x, axis.z - die.z) > .1f + DIE / 2, what + " under the pouch");
        }
    }

    /** It never jumps or sinks into the board, stands while it is opened, and pours with its mouth down. */
    @Test void thePouchIsHandledInOnePiece() {
        Vector3f[] before = null;
        for (int t = 0; t <= PouchMotion.READY; t += 4) {
            var bag = PouchMotion.bag(t);
            Vector3f[] now = {bag.point(new Vector3f(0, 0, 0)), bag.point(new Vector3f(0, .26f, 0)),
                    bag.point(new Vector3f(.13f, .1f, 0)) };
            for (int i = 0; i < 3; i++) if (before != null) assertTrue(now[i].distance(before[i]) < .045f,
                    i + " jumps at " + t + ": " + now[i].distance(before[i]));
            before = now;
            if (t < PouchMotion.SET) continue;
            for (int a = 0; a < 8; a++) for (float[] ring : new float[][]{{.082f, 0}, {.12f, .1f}, {.12f, .262f}}) {
                Vector3f p = bag.point(new Vector3f(ring[0] * (float) Math.cos(a * Math.PI / 4), ring[1],
                        ring[0] * (float) Math.sin(a * Math.PI / 4)));
                assertTrue(p.y > -.02f, "in the board at " + t + ": " + p.y);
            }
        }
        assertEquals(0, PouchMotion.bag(PouchMotion.NECK).loose());
        assertEquals(1, PouchMotion.bag(PouchMotion.OPEN).loose(), 1e-4f);
        for (int t = PouchMotion.POUR + 80; t < 2280; t += 10) {
            var bag = PouchMotion.bag(t);
            assertTrue(bag.point(new Vector3f(0, .25f, 0)).y < bag.point(new Vector3f(0, .05f, 0)).y,
                    "the mouth is down at " + t);
        }
    }

    /** Where a point of the table is in the pouch. */
    private static Vector3f inside(PouchMotion.Bag bag, Vector3f p) {
        return bag.turn().transformInverse(p.sub(bag.at()).div(1, bag.flat(), 1)).div(bag.shape());
    }

    private static final Grip.Arms ARMS = Grip.Arms.OTHERS;
    private static final float[] TIED = TableModelsTest.widths(TableModels.POUCH),
            OPEN = TableModelsTest.widths(TableModels.OPEN_POUCH);

    /** How far out the leather is at this height, or less than nothing above the hem and under the bottom. */
    private static float wide(PouchMotion.Bag bag, float y) {
        float[] widths = bag.loose() > .5f ? OPEN : TIED;
        int layer = Mth.floor(y / PouchMotion.HEM * widths.length);
        return layer < 0 || layer >= widths.length ? -1 : widths[layer] * PouchMotion.HEM;
    }

    /** How far a corner of this die sticks out of the leather, at most; 0 while it is outside or all inside. */
    private static float pokes(PouchMotion.Bag bag, Vector3f at, float size, Quaternionf turn) {
        float hem = PouchMotion.HEM, worst = 0;
        Vector3f middle = inside(bag, new Vector3f(at));
        if (middle.y < 0 || middle.y > hem || Math.hypot(middle.x, middle.z) > wide(bag, middle.y)) return 0;
        for (int c = 0; c < 8; c++) {
            var corner = new Vector3f((c & 1) - .5f, (c >> 1 & 1) - .5f, (c >> 2 & 1) - .5f);
            Vector3f p = inside(bag, corner.mul(size * DIE).rotate(turn).add(at));
            if (p.y >= hem) continue;
            worst = Math.max(worst, Math.max(-p.y, Math.max(Math.abs(p.x), Math.abs(p.z)) - wide(bag, Math.max(0, p.y))));
        }
        return worst;
    }

    /** How deep the leather goes into a die that lies or rolls on the board. */
    private static float hits(PouchMotion.Bag bag, Vector3f at, float size, Quaternionf turn) {
        float worst = 0;
        for (int c = 0; c < 9; c++) {
            var corner = c == 8 ? new Vector3f() : new Vector3f((c & 1) - .5f, (c >> 1 & 1) - .5f, (c >> 2 & 1) - .5f).mul(.96f);
            Vector3f p = inside(bag, corner.mul(size * DIE).rotate(turn).add(at));
            float r = wide(bag, p.y);
            if (r > 0 && p.y < .25f) worst = Math.max(worst, Math.min(r - (float) Math.hypot(p.x, p.z), p.y));
        }
        return worst;
    }

    /** The empty pouch is laid down and taken up again without touching the dice on the board. */
    @Test void thePouchKeepsClearOfTheDiceOnTheBoard() {
        var hits = new TreeMap<String, Float>();
        for (int n : new int[]{1, 7, 13, 18}) {
            var motion = new PouchMotion(n);
            for (int i = 0; i < n + 6; i++) for (int t = Math.round(motion.left(i)) + 130; t <= PouchMotion.READY; t += 5) {
                Vector3f rest = i < n ? PouchMotion.spot(i) : PouchMotion.row(i - n);
                var p = motion.die(i, t, rest);
                float hit = hits(PouchMotion.bag(t), new Vector3f(p.x, p.y, p.z), motion.size(t, i),
                        motion.turned(i, t, rest, new Quaternionf()));
                if (hit > .012f) hits.merge("poured " + n + ", " + (i < n ? "spot " + i : "row " + (i - n)), hit, Math::max);
            }
            for (boolean all : new boolean[]{false, true}) {
                var rests = new Vector3f[n + 6];
                for (int i = 0; i < n + 6; i++) if (i < n || all) rests[i] = i < n ? PouchMotion.spot(i) : PouchMotion.row(i - n);
                var back = new PouchReturn(rests);
                for (int i = 0; i < n + 6; i++) for (int s = 0; s <= back.duration; s += 5) {
                    var rest = i < n ? PouchMotion.spot(i) : PouchMotion.row(i - n);
                    if (rests[i] != null && back.die(i, s).distance(rest.x, rest.y, rest.z, 1) > .01f) break;
                    float hit = hits(back.bag(s), rest, 1, new Quaternionf());
                    if (hit > .012f) {
                        hits.merge("swept " + n + (all ? " all, " : ", ") + (i < n ? "spot " + i : "row " + (i - n)), hit,
                                Math::max);
                    }
                }
            }
        }
        assertTrue(hits.isEmpty(), hits.toString());
    }

    /** Nothing sticks out of the leather, whichever way the pouch is held. */
    @Test void theDiceStayInsideThePouch() {
        float worst = 0;
        String where = "";
        for (int n : new int[]{1, 2, 5, 9, 14, 18}) {
            var motion = new PouchMotion(n);
            for (int i = 0; i < n + 6; i++) for (int t = PouchMotion.NECK; t <= PouchMotion.READY; t += 5) {
                Vector3f rest = i < n ? PouchMotion.spot(i) : PouchMotion.row(i - n);
                var p = motion.die(i, t, rest);
                float out = t <= motion.left(i) && PouchMotion.visible(PouchMotion.bag(t))
                        ? pokes(PouchMotion.bag(t), new Vector3f(p.x, p.y, p.z), motion.size(t, i),
                        motion.turned(i, t, rest, new Quaternionf().rotateY(.3f * (float) Math.sin(i * 7)))) : 0;
                if (out > worst) where = "pouring " + n + ", die " + i + " at " + t + ": " + (worst = out);
            }
            for (boolean all : new boolean[]{false, true}) {
                var rests = new Vector3f[n + 6];
                for (int i = 0; i < n + 6; i++) if (i < n || all) rests[i] = i < n ? PouchMotion.spot(i) : PouchMotion.row(i - n);
                var back = new PouchReturn(rests);
                for (int i = 0; i < rests.length; i++) for (int s = 0; rests[i] != null && s <= back.duration; s += 5) {
                    var p = back.die(i, s);
                    float out = PouchMotion.visible(back.bag(s))
                            ? pokes(back.bag(s), new Vector3f(p.x, p.y, p.z), p.w,
                            back.turned(i, s, new Quaternionf().rotateY(.3f * (float) Math.sin(i * 7)))) : 0;
                    if (out > worst) {
                        where = "sweeping " + n + ", die " + i + " at " + s + " of " + back.duration + ": " + (worst = out);
                    }
                }
            }
        }
        assertTrue(worst < .001f, where);
    }

    /** When every die is back in the pouch: a little before its cord is drawn. */
    private static int swept(PouchReturn back) {
        return back.drawn() - 360;
    }

    /** The palm pushes every die into the mouth: none jumps, is left behind or goes through another one's place in the line. */
    @Test void theHandSweepsAllDiceBack() {
        for (boolean all : new boolean[]{false, true}) for (int n : new int[]{1, 2, 7, 12, 18}) {
            var rests = new Vector3f[n + 6];
            for (int i = 0; i < n + 6; i++) if (i < n || all) rests[i] = i < n ? PouchMotion.spot(i) : PouchMotion.row(i - n);
            var back = new PouchReturn(rests);
            for (int i = 0; i < rests.length; i++) {
                if (rests[i] == null) continue;
                Vector3f last = rests[i];
                for (int s = 0; s <= back.duration; s += 5) {
                    var p = back.die(i, s);
                    var at = new Vector3f(p.x, p.y, p.z);
                    String where = n + (all ? " all " : " ") + i + " at " + s;
                    assertTrue(at.distance(last) < .04f, where + " jumps " + at.distance(last));
                    if (s < back.falls(i)) assertTrue(p.y > .6f * DIE / 2, where + " in the board");
                    last = at;
                }
                assertTrue(back.falls(i) < swept(back) + 40, "left behind: " + i);
                var end = back.die(i, swept(back));
                Vector3f belly = back.bag(swept(back)).point(new Vector3f(0, .1f, 0));
                assertTrue(belly.distance(end.x, end.y, end.z) < .13f,
                        n + " " + i + " is not inside: " + belly.distance(end.x, end.y, end.z));
            }
            Vector3f left = null, right = null;
            for (int s = 0; s <= back.duration; s += 5) {
                Vector3f a = back.left(s, LEFT, ARMS), b = back.right(s, RIGHT, ARMS);
                if (left != null) {
                    assertTrue(a.distance(left) < .035f && b.distance(right) < .035f,
                            n + " a hand jumps at " + s + ": " + a.distance(left) + " " + b.distance(right));
                }
                left = a;
                right = b;
            }
            assertTrue(left.distance(LEFT) < 1e-3f && right.distance(RIGHT) < 1e-3f);
            Vector3f belt = back.bag(back.duration).at();
            assertTrue(belt.z > 1.1f && belt.y < 0, "at the belt again");
        }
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
                assertEquals(1, motion.size(PouchMotion.READY, i), 1e-4f);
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
        for (int t = PouchMotion.POUR; t <= PouchMotion.READY; t += 10) for (boolean left : new boolean[]{true, false}) {
            Vector3f hand = left ? PouchMotion.left(t, LEFT, Grip.Arms.OWN) : PouchMotion.right(t, RIGHT, Grip.Arms.OWN);
            var arm = CupThrow.reach(hand, Grip.Arms.OWN.way(hand, left), left).invert();
            for (int i = 0; i < 13; i++) {
                Vector3f rest = i < 7 ? PouchMotion.spot(i) : PouchMotion.row(i - 7);
                var p = motion.die(i, t, rest);
                if (p.w == 0 && t < 2300 && p.x < -.28f) continue; // still in the pouch, which the hand holds
                float size = DIE * motion.size(t, i);
                Quaternionf turn = PouchMotion.rolling(rest, p.w);
                for (int c = 0; c < 8; c++) {
                    Vector3f v = arm.transformPosition(new Vector3f((c & 1) - .5f, (c >> 1 & 1) - .5f, (c >> 2 & 1) - .5f)
                            .mul(size).rotate(turn).add(p.x, p.y, p.z));
                    boolean inside = Math.abs(v.x - (left ? .375f : -.375f)) < .115f && Math.abs(v.z) < .115f && v.y > .01f
                            && v.y < .74f;
                    assertFalse(inside, "die " + i + " in the sleeve at " + t);
                }
            }
        }
    }

    /** Hands move without jumps, start and end at rest, and putting away leads back to the belt. */
    @Test void handsFollowOneSmoothPath() {
        for (boolean left : new boolean[]{true, false}) {
            Vector3f rest = left ? LEFT : RIGHT, last = null;
            for (int t = 0; t <= PouchMotion.READY; t += 4) {
                Vector3f p = left ? PouchMotion.left(t, rest, ARMS) : PouchMotion.right(t, rest, ARMS);
                if (last != null) assertTrue(p.distance(last) < .035f, left + " " + t + ": " + p.distance(last));
                last = p;
            }
            assertTrue(last.distance(rest) < 1e-3f);
            assertTrue((left ? PouchMotion.left(0, rest, ARMS) : PouchMotion.right(0, rest, ARMS)).distance(rest) < 1e-3f);
        }
        assertTrue(PouchMotion.bag(PouchMotion.GRAB).at().z > 1.1f && PouchMotion.bag(PouchMotion.GRAB).at().y < 0);
    }

    /** Somebody who has got up from the stool reaches everything without stretching an arm. */
    @Test void standingUpIsEnoughToReach() {
        float unit = PlayerReach.SCALE / 16, worst = 0;
        for (int t = 0; t <= PouchMotion.READY; t += 10) {
            float rise = PouchMotion.rise(t);
            Vector3f right = PouchMotion.right(t, PlayerReach.rest(false).lerp(PlayerReach.support(false), rise), ARMS);
            Vector3f left = PouchMotion.left(t, PlayerReach.rest(true).lerp(PlayerReach.support(true), rise), ARMS);
            worst = Math.max(worst, shortBy(rise, right, left, unit));
        }
        assertTrue(worst < .02f, "opening: " + worst);
        var rests = new Vector3f[24];
        for (int i = 0; i < 24; i++) rests[i] = i < 18 ? PouchMotion.spot(i) : PouchMotion.row(i - 18);
        var back = new PouchReturn(rests);
        worst = 0;
        for (int s = 0; s <= back.duration; s += 10) {
            float rise = back.rise(s);
            worst = Math.max(worst, shortBy(rise,
                    back.right(s, PlayerReach.rest(false).lerp(PlayerReach.support(false), rise), ARMS),
                    back.left(s, PlayerReach.rest(true).lerp(PlayerReach.support(true), rise), ARMS), unit));
        }
        assertTrue(worst < .02f, "putting away: " + worst);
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
            @Override
            public Vector3f hand(boolean useLeft, long now) {
                return new Vector3f(useLeft ? left : right);
            }

            @Override
            public float rise(long now) {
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
        for (float lift = .01f; lift <= PlayerReach.RISE
                + .001f; lift += .01f) for (float forward = 0; forward < .13f; forward += .02f) {
            Vector3f a = new Vector3f(thigh), b = new Vector3f(shin);
            SeatedModel.stretch(a, b, length, lift, forward);
            assertEquals(1, a.length(), .01f);
            assertEquals(1, b.length(), .01f);
            assertTrue(a.add(b).mul(length).add(0, lift, -forward).distance(foot) < .012f, "at " + lift);
        }
        // Seat, feet and stool agree with each other: this is how high above the floor of the table the soles are.
        float unit = PlayerReach.SCALE / 16, sole = 1 + PlayerReach.NECK - 13 * unit + foot.y - unit;
        assertEquals(TableModelsTest.FOOT_REST * Props.STOOL, sole, .01f);
        assertEquals(Props.SEAT, 1 + PlayerReach.NECK - 15 * unit, .01f);
    }
}
