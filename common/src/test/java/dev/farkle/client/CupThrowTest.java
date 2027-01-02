package dev.farkle.client;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The arm keeps its proportions and its shoulder end out of frame in both table views; the cup stays out of it. */
class CupThrowTest {
    private static final float TAN = (float) Math.tan(Math.toRadians(35)); // half of the 70 degree FOV
    private static final float ASPECT = 16 / 9f;
    // Camera basis: position, forward, up (right is always +x in table space).
    private static final Vector3f SEAT = new Vector3f(CupThrow.SEAT);
    private static final float PITCH = (float) Math.toRadians(CupThrow.SEAT_PITCH);
    private static final float PICK = (float) Math.toRadians(TableCamera.PICK_PITCH);
    private static final Vector3f TOP_F = new Vector3f(0, 0, -1).rotateX(-PICK);
    private static final Vector3f TOP_U = new Vector3f(0, 1, 0).rotateX(-PICK);

    @Test void shakeSoundsAreKeyedToActualDirectionChanges() {
        for (float time : new float[]{CupThrow.SHAKE_UP, CupThrow.SHAKE_BACK,
                CupThrow.SECOND_UP, CupThrow.SECOND_BACK, CupThrow.FLIP}) {
            float y = CupThrow.cup(time).m31();
            float before = CupThrow.cup(time - .005f).m31();
            float after = CupThrow.cup(time + .005f).m31();
            assertTrue((y - before) * (after - y) < 0, "No reversal at " + time);
        }
    }

    /** The right arm during the throw. */
    private static Matrix4f arm(float t) {
        return CupThrow.holdingArm(CupThrow.cup(t), t);
    }

    @Test void slimSkinsHaveTheSameWristAndGrip() {
        for (boolean left : new boolean[]{true, false}) {
            float side = left ? 1 : -1;
            for (int i = 0; i < 174; i++) {
                Matrix4f arm = left ? CupThrow.leftArm(i / 60f) : arm(i / 60f);
                if (arm == null) continue;
                Matrix4f slim = CupThrow.fitSlim(new Matrix4f(arm), left);
                for (int k = 0; k < 8; k++) {
                    float y = (k & 1) == 0 ? 0 : .75f;
                    float z = (k & 2) == 0 ? -.125f : .125f;
                    Vector3f a = arm.transformPosition(new Vector3f(side * ((k & 4) == 0 ? 4 : 8) / 16f, y, z));
                    Vector3f b = slim.transformPosition(new Vector3f(side * ((k & 4) == 0 ? 4 : 7) / 16f, y, z));
                    assertTrue(a.distance(b) < 1e-5f);
                }
            }
        }
    }

    @Test void settledDiceShowTheScoredNumberAtEveryYaw() {
        FarkleSession session = new FarkleSession(null, 1);
        Vector3f[] normals = {
                new Vector3f(0, 1, 0), new Vector3f(0, 0, 1), new Vector3f(1, 0, 0),
                new Vector3f(-1, 0, 0), new Vector3f(0, 0, -1), new Vector3f(0, -1, 0)
        };
        for (int i = 0; i < 6; i++) {
            session.game.dice[i] = i + 1;
            for (int angle = 0; angle < 360; angle += 5) {
                session.dice[i].yaw = (float) Math.toRadians(angle);
                Vector3f n = session.rotation(i, 0).transform(new Vector3f(normals[i]));
                assertTrue(n.distance(0, 1, 0) < 1e-4f);
            }
        }
    }

    @Test void throwArmShoulderStaysOutOfFrame() {
        for (float t = 0; t < CupThrow.DURATION; t += .01f) {
            float lean = CupThrow.lean(t);
            float pitch = PITCH + (float) Math.toRadians(1.65f * lean);
            Vector3f cam = new Vector3f(SEAT).add(.018f * lean, -.024f * lean, -.07f * lean);
            Vector3f forward = new Vector3f(0, 0, -1).rotateX(-pitch);
            Vector3f up = new Vector3f(0, 1, 0).rotateX(-pitch);
            check(arm(t), cam, forward, up, "throw t=" + t);
        }
    }

    @Test void pickingShouldersStayOutOfFrame() {
        for (float x = 0; x <= .65f; x += .04f) {
            for (float z = .053f; z <= .56f; z += .05f) {
                PickingHands hands = new PickingHands();
                hands.touch(new Vector3f(x, 0, z), .055f, 0);
                for (int t = 0; t <= 1200; t += 15) {
                    Matrix4f arm = hands.pose(false, null, 1, t);
                    check(arm, TableCamera.PICK_EYE, TOP_F, TOP_U, x + " " + z + " " + t);
                }
            }
        }
    }

    /** Whether an own arm is in the cup, which stands in its corner unless it has another pose. */
    static boolean inTheCup(Matrix4f arm, boolean left, Matrix4f cup) {
        float low = left ? 4 / 16f : -8 / 16f;
        return !separated(corners(arm, low, low + 4 / 16f, -12 / 16f, 12 / 16f, -2 / 16f, 2 / 16f),
                cupHull(cup != null ? cup : new Matrix4f().translation(CupThrow.REST)));
    }

    @Test void noHandGoesThroughTheCup() {
        for (float x = -.5f; x <= .55f; x += .05f) for (float z = -.1f; z <= .7f; z += .05f) {
            PickingHands hands = new PickingHands();
            Vector3f die = new Vector3f(x, 0, z);
            hands.touch(die, .055f, 0);
            for (int t = 0; t <= 2200; t += 20) for (boolean left : new boolean[]{true, false}) {
                Matrix4f arm = hands.pose(left, t < 200 ? die : null, 1, t);
                assertFalse(inTheCup(arm, left, null),
                        x + " " + z + " at " + t + (left ? " left" : " right"));
            }
        }
    }

    @Test void overlappingClicksUseIndependentHandsAndReturnToRest() {
        PickingHands hands = new PickingHands();
        int first = hands.touch(new Vector3f(.21f, 0, .3f), .04f, 0);
        int second = hands.touch(new Vector3f(-.19f, 0, .38f), .05f, 70);
        assertTrue(Math.max(first, second) < 450, "a click is answered soon: " + first + " " + second);
        for (boolean left : new boolean[]{true, false}) {
            float x = left ? .375f : -.375f;
            Vector3f end = new Vector3f(x, .75f, 0);
            long hit = left ? 70 + second : first;
            Vector3f p = hands.pose(left, null, 1, hit).transformPosition(new Vector3f(end));
            assertTrue(Math.abs(p.x - (left ? -.309f : .319f)) < .002);
            Vector3f q = hands.pose(left, null, 1, hit + Math.round(QuietHands.DRAW * PickingHands.PACE))
                    .transformPosition(new Vector3f(end));
            assertTrue(Math.abs(q.z - p.z - (left ? .05f : .04f)) < .002);
            assertTrue(Math.abs(hands.pose(left, null, 1, 2000).transformPosition(end).z
                    - (left ? .864f : .836f)) < .001f);
        }
    }

    @Test void centralClicksKeepTheSleevesApart() {
        PickingHands hands = new PickingHands();
        hands.touch(new Vector3f(-.03f, 0, .2f), .04f, 0);
        hands.touch(new Vector3f(-.08f, 0, .4f), .03f, 60);
        for (int t = 0; t <= 1400; t += 5) {
            Matrix4f left = hands.pose(true, null, 1, t);
            Matrix4f right = hands.pose(false, null, 1, t);
            Vector3f[] a = corners(left, 4 / 16f, 8 / 16f, 0, 12 / 16f, -2 / 16f, 2 / 16f);
            Vector3f[] b = corners(right, -8 / 16f, -4 / 16f, 0, 12 / 16f, -2 / 16f, 2 / 16f);
            float edge = -Float.MAX_VALUE;
            for (Vector3f p : a) edge = Math.max(edge, p.x);
            for (Vector3f p : b) assertTrue(p.x > edge, "sleeves overlap at " + t);
        }
    }

    @Test void cupAndKeptDiceFitInsideBoardRails() {
        assertTrue(Board.KEPT_ROW + Board.DIE / 2 < Board.FIELD_EDGE);
        for (int frame = 0; frame <= 180; frame++) {
            for (Vector3f p : cupHull(frame / 60f)) {
                if (p.y < 1 / 16f) {
                    assertTrue(Math.max(Math.abs(p.x), Math.abs(p.z)) < Board.FIELD_EDGE,
                            "Rail contact at frame " + frame + " " + p);
                }
            }
        }
    }

    @Test void supportingHandClearsTheCupAndLeavesBeforeImpact() {
        for (int frame = 0; frame < 60; frame++) {
            float t = frame / 60f;
            Matrix4f left = CupThrow.leftArm(t);
            if (left == null) {
                assertTrue(t >= .62f);
                continue;
            }
            Vector3f[] a = corners(left, 4 / 16f, 8 / 16f, 0, 12 / 16f, -2 / 16f, 2 / 16f);
            assertTrue(separated(a, cupHull(t)), "left t=" + t);
        }

        assertTrue(CupThrow.cup(CupThrow.SET_DOWN).getTranslation(new Vector3f()).equals(CupThrow.REST));
    }

    @Test void cupNeverSinksIntoTheFist() {
        for (float t = 0; t < CupThrow.DURATION; t += .01f) {
            Matrix4f arm = arm(t);
            // Test the arm box against the actual leather outer shell.
            Vector3f[] a = corners(arm, -8 / 16f, -4 / 16f, 0, 12 / 16f, -2 / 16f, 2 / 16f);
            Vector3f[] c = cupHull(t);
            assertTrue(separated(a, c), "cup inside the fist at t=" + t);
            if (t <= 2.38f) {
                // A tiny step inward along the grip ray must close the clearance.
                for (Vector3f p : a) p.fma(-.002f, CupThrow.gripRay(t));
                assertTrue(!separated(a, c), "cup floating away from hand at t=" + t);
            }
        }
    }

    @Test void cupIsTurnedOverOntoTheTableAndLiftedOffTheDice() {
        float w = CupThrow.CUP_W / 2, h = CupThrow.CUP_H / 2;
        for (float t = 0; t < CupThrow.DURATION; t += .01f) {
            Matrix4f cup = CupThrow.cup(t);
            float low = Float.MAX_VALUE;
            for (Vector3f p : corners(cup, -w, w, -h, h, -w, w)) low = Math.min(low, p.y);
            assertTrue(low > -.005f, "cup goes into the table at t=" + t);
            if (t >= CupThrow.SLAM && t <= CupThrow.REVEAL) {
                assertTrue(low < .01f, "cup is not down on the table at t=" + t);
                assertTrue(cup.transformDirection(new Vector3f(0, 1, 0)).y < -.98f, "cup is not upside down at t=" + t);
            }
            Matrix4f arm = arm(t);
            for (Vector3f p : corners(arm, -8 / 16f, -4 / 16f, 0, 12 / 16f, -2 / 16f, 2 / 16f)) {
                assertTrue(Math.abs(p.x) > 1 || Math.abs(p.z) > 1 || p.y > -.005f, "arm goes into the table at t=" + t);
            }
        }
        // The dice are let out exactly where the upturned cup stands.
        Vector3f at = CupThrow.cup(CupThrow.REVEAL).transformPosition(new Vector3f());
        assertTrue(at.distance(CupThrow.SPILL) < .02f, "cup is not over the dice when they are let out: " + at);
    }

    private static Vector3f[] corners(Matrix4f m, float x0, float x1, float y0, float y1, float z0, float z1) {
        Vector3f[] out = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            out[i] = m.transformPosition(new Vector3f((i & 1) == 0 ? x0 : x1, (i & 2) == 0 ? y0 : y1, (i & 4) == 0 ? z0 : z1));
        }
        return out;
    }

    @Test void bothSleevesClearTheLeatherWhileLoadingAndClosingTheGrip() {
        var sources = new Vector3f[6];
        for (int n = 0; n < 12; n++) {
            int count = n % 6 + 1;
            if (count == 1) sources = new Vector3f[6];
            sources[count - 1] = new Vector3f(-.59f + .17f * (count - 1), .053f, .71f);
            var g = new DiceGather(0, sources, false, n < 6 ? 1 : DiceGather.OWN);
            for (int ms = 0; ms <= g.duration; ms += 5) {
                if (g.cup(ms, false) == null) continue;
                var hull = cupHull(g.cup(ms, false));
                var left = corners(g.arm(true, ms), .25f, .5f, 0, .75f, -.125f, .125f);
                var right = corners(g.arm(false, ms), -.5f, -.25f, 0, .75f, -.125f, .125f);
                assertTrue(separated(left, hull), "left " + count + " at " + (ms - g.withdraw));
                assertTrue(separated(right, hull), "right " + count + " at " + (ms - g.withdraw));
            }
        }
    }

    private static Vector3f[] die(Matrix4f pose) {
        return corners(pose, -Board.DIE / 2, Board.DIE / 2, -Board.DIE / 2, Board.DIE / 2,
                -Board.DIE / 2, Board.DIE / 2);
    }

    @Test void diceGetIntoTheCupOnlyThroughItsMouth() {
        var rng = new Random(4);
        for (int n = 0; n < 160; n++) {
            boolean stowing = n % 2 == 0;
            var sources = new Vector3f[6];
            var yaw = new float[6];
            var thrown = new DiceMotion(new Random(n), stowing ? 63 : 1 + rng.nextInt(63), true, List.of());
            for (int i = 0; i < 6; i++) {
                if (thrown.tracks[i] != null) {
                    sources[i] = thrown.tracks[i].position(thrown.duration).add(0, Board.DIE / 2, 0);
                }
                if (n == 0) sources[i] = PouchMotion.row(i);
                else yaw[i] = 6 * rng.nextFloat();
            }
            var g = new DiceGather(0, sources, stowing, n % 3 == 0 ? .85f : DiceGather.OWN);
            for (int ms = 0; ms <= g.withdraw; ms += 5) {
                Matrix4f cup = g.cup(ms, false);
                var hull = cupHull(new Matrix4f(cup));
                for (int i = 0; i < 6; i++) {
                    if (!g.visible(i, ms)) continue;
                    String where = "gathering " + n + ", die " + i + ", " + (ms - g.pour) + " ms after the first one";
                    var die = die(new Matrix4f().translation(g.position(i, ms)).rotateY(g.yaw(i, ms, yaw[i])));
                    if (!g.released(i, ms)) {
                        assertTrue(separated(die, hull), where);
                        continue;
                    }
                    for (Vector3f p : die) {
                        cup.invert(new Matrix4f()).transformPosition(p);
                        assertTrue(p.y > CupLoad.BOTTOM && (p.y > CupThrow.CUP_H / 2
                                || Math.max(Math.abs(p.x), Math.abs(p.z)) < CupLoad.HOLLOW), where + " at " + p);
                    }
                }
            }
        }
    }

    @Test void theCupPassesOverTheDiceSetAside() {
        var g = new DiceGather(0, new Vector3f[]{new Vector3f(.2f, .053f, .3f), null, null, null, null, null}, false,
                DiceGather.CALM);
        for (boolean outside : new boolean[]{false, true}) for (int slot = 0; slot < 5; slot++) {
            var kept = die(new Matrix4f().translation((slot - 2) * .17f - .25f, Board.DIE / 2,
                    (float) Board.KEPT_ROW));
            for (int ms = 0; ms < g.duration; ms += 5)
                assertTrue(separated(kept, cupHull(g.cup(ms, outside))), "filled, slot " + slot + " at " + ms);
            for (int ms = 0; ms < CupThrow.SET_DOWN * 1000; ms += 5)
                assertTrue(separated(kept, cupHull(CupCycle.throwPose(ms / 1000f, true, outside))),
                "thrown, slot " + slot + " at " + ms + (outside ? " by another" : ""));
        }
    }

    private static Vector3f[] cupHull(float t) {
        return cupHull(CupThrow.cup(t));
    }

    private static Vector3f[] cupHull(Matrix4f pose) {
        Vector3f h = CupThrow.HALF;
        return corners(pose, -h.x, h.x, -h.y, h.y, -h.z, h.z);
    }

    // Independent world-space separation test for two boxes.
    private static boolean separated(Vector3f[] a, Vector3f[] b) {
        List<Vector3f> axes = new ArrayList<>();
        for (int i = 1; i < 8; i *= 2) {
            Vector3f edge = new Vector3f(a[i]).sub(a[0]);
            axes.add(edge);
            axes.add(new Vector3f(b[i]).sub(b[0]));
            for (int j = 1; j < 8; j *= 2) axes.add(new Vector3f(edge).cross(new Vector3f(b[j]).sub(b[0])));
        }
        for (Vector3f axis : axes) {
            if (axis.lengthSquared() < 1e-10f) continue;
            float aMin = Float.MAX_VALUE, aMax = -Float.MAX_VALUE, bMin = Float.MAX_VALUE, bMax = -Float.MAX_VALUE;
            for (Vector3f p : a) {
                aMin = Math.min(aMin, p.dot(axis));
                aMax = Math.max(aMax, p.dot(axis));
            }
            for (Vector3f p : b) {
                bMin = Math.min(bMin, p.dot(axis));
                bMax = Math.max(bMax, p.dot(axis));
            }
            if (aMax <= bMin || bMax <= aMin) return true;
        }
        return false;
    }

    // The arm keeps its proportions, never rolls about its length (palm side down, other sides level),
    // and its shoulder end lies out of frame.
    private static void check(Matrix4f m, Vector3f cam, Vector3f f, Vector3f u, String where) {
        Vector3f shoulder = m.transformPosition(new Vector3f(-6 / 16f, 0, 0));
        Vector3f fist = m.transformPosition(new Vector3f(-6 / 16f, 12 / 16f, 0));
        // 3/4 of the arm's width and 1.5 times its length.
        assertTrue(Math.abs(m.transformDirection(new Vector3f(1, 0, 0)).length() - .75f) < 1e-4, where + ": width");
        assertTrue(Math.abs(fist.distance(shoulder) - .75f * 1.5f) < 1e-4, where + ": length");
        assertTrue(Math.abs(m.transformDirection(new Vector3f(0, 0, 1)).normalize().y) < 1e-4, where + ": the arm is rolled");
        assertTrue(m.transformDirection(new Vector3f(1, 0, 0)).y < 0, where + ": the palm does not face the board");

        // The shoulder end face is out of frame when all four of its corners lie beyond the same edge of the frame.
        Vector3f[] face = new Vector3f[4];
        for (int i = 0; i < 4; i++) {
            face[i] = m.transformPosition(new Vector3f((i & 1) == 0 ? -8 / 16f : -4 / 16f, 0, (i & 2) == 0 ? -2 / 16f : 2 / 16f))
                    .sub(cam);
        }
        boolean[] beyond = {true, true, true, true, true}; // behind the camera, past right, left, top, bottom
        for (Vector3f c : face) {
            float d = c.dot(f), a = c.x, b = c.dot(u);
            beyond[0] &= d < .05f;
            beyond[1] &= a > TAN * ASPECT * d;
            beyond[2] &= a < -TAN * ASPECT * d;
            beyond[3] &= b > TAN * d;
            beyond[4] &= b < -TAN * d;
        }
        assertTrue(beyond[0] || beyond[1] || beyond[2] || beyond[3] || beyond[4], where + ": the end of the arm is on screen");
    }
}
