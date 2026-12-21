package dev.farkle.client;

import static dev.farkle.client.TableMeshes.CUP_SIDES;

import dev.farkle.game.FarkleGame;
import java.util.Random;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** The arm has the agreed proportions and keeps its shoulder end out of frame in both table views; the cup stays out of it. */
class CupThrowTest {

    private static final float TAN = (float) Math.tan(Math.toRadians(35)); // half of the 70 degree FOV
    private static final float ASPECT = 16 / 9f;

    @Test void shakeSoundsAreKeyedToActualDirectionChanges() {
        for (float time : new float[]{CupThrow.SHAKE_UP, CupThrow.SHAKE_BACK, CupThrow.FLIP}) {
            float y = CupThrow.cup(time).m31();
            float before = CupThrow.cup(time - .005f).m31();
            float after = CupThrow.cup(time + .005f).m31();
            assertTrue((y - before) * (after - y) < 0, "No reversal at " + time);
        }
    }

    // Camera basis: position, forward, up (right is always +x in table space).
    private static final Vector3f SEAT = new Vector3f(CupThrow.SEAT);
    private static final float PITCH = (float) Math.toRadians(CupThrow.SEAT_PITCH);
    private static final float PICK = (float)Math.toRadians(FarkleSession.PICK_PITCH);
    private static final Vector3f TOP_F = new Vector3f(0,0,-1).rotateX(-PICK);
    private static final Vector3f TOP_U = new Vector3f(0,1,0).rotateX(-PICK);

    @Test
    void cupBelongsOnlyToTheSeatedHumanThrow() {
        for (var phase : FarkleGame.Phase.values()) {
            assertTrue(!FarkleSession.showThrowProps(true, false, phase, 1));
            assertTrue(!FarkleSession.showThrowProps(false, true, phase, 1));
            assertTrue(!FarkleSession.showThrowProps(true, true, phase, -1));
            assertTrue(!FarkleSession.showThrowProps(true, true, phase, CupThrow.DURATION));
            assertTrue(FarkleSession.showThrowProps(true, true, phase, 1) == (phase != FarkleGame.Phase.OVER));
        }
    }

    @Test
    void slimSkinsHaveTheSameWristAndGrip() {
        for (boolean left : new boolean[]{true, false}) {
            float side = left ? 1 : -1;
            for (int i=0; i<174; i++) {
                Matrix4f arm = left ? CupThrow.leftArm(i/60f) : CupThrow.arm(i/60f);
                if (arm == null) continue;
                Matrix4f slim = CupThrow.fitSlim(new Matrix4f(arm), left);
                for (int k=0; k<8; k++) {
                    float y = (k & 1) == 0 ? 0 : 0.75f;
                    float z = (k & 2) == 0 ? -0.125f : 0.125f;
                    Vector3f a = arm.transformPosition(new Vector3f(side*((k&4)==0?4:8)/16f,y,z));
                    Vector3f b = slim.transformPosition(new Vector3f(side*((k&4)==0?4:7)/16f,y,z));
                    assertTrue(a.distance(b) < 1e-5f);
                }
            }
        }
    }

    @Test
    void settledDiceShowTheScoredNumberAtEveryYaw() {
        FarkleSession session = new FarkleSession(null);
        Vector3f[] normals = {
                new Vector3f(0,1,0), new Vector3f(0,0,1), new Vector3f(1,0,0),
                new Vector3f(-1,0,0), new Vector3f(0,0,-1), new Vector3f(0,-1,0)
        };
        for (int i=0; i<6; i++) {
            session.game.dice[i] = i+1;
            for (int angle=0; angle<360; angle+=5) {
                session.dice[i].yaw = (float) Math.toRadians(angle);
                Vector3f n = session.rotation(i, 0).transform(new Vector3f(normals[i]));
                assertTrue(n.distance(0,1,0) < 1e-4f);
            }
        }
    }

    @Test
    void throwArmShoulderStaysOutOfFrame() {
        for (float t = 0; t < CupThrow.DURATION; t += 0.01f) {
            float lean = CupThrow.lean(t);
            float pitch = PITCH + (float)Math.toRadians(1.65f * lean);
            Vector3f cam = new Vector3f(SEAT).add(0.018f * lean,-0.024f * lean,-0.07f * lean);
            Vector3f forward = new Vector3f(0,0,-1).rotateX(-pitch);
            Vector3f up = new Vector3f(0,1,0).rotateX(-pitch);
            check(CupThrow.arm(t), cam, forward, up, "throw t=" + t);
        }
    }

    @Test
    void pickingShouldersStayOutOfFrame() {
        for (float x = 0; x <= .65f; x += .04f) {
            for (float z = .053f; z <= .56f; z += .05f) {
                PickingHands hands = new PickingHands();
                hands.touch(new Vector3f(x, 0, z), .055f, 0);
                for (int t = 0; t <= 450; t += 15) {
                    Matrix4f arm = hands.pose(false, null, 1, t);
                    check(arm, FarkleSession.PICK_EYE, TOP_F, TOP_U, x + " " + z + " " + t);
                }
            }
        }
    }

    @Test
    void overlappingClicksUseIndependentHandsAndReturnToRest() {
        PickingHands hands = new PickingHands();
        hands.touch(new Vector3f(.21f, 0, .3f), .04f, 0);
        hands.touch(new Vector3f(-.19f, 0, .38f), .05f, 70);
        for (boolean left : new boolean[]{true, false}) {
            float x = left ? .375f : -.375f;
            Vector3f end = new Vector3f(x, .75f, 0);
            long hit = PickingHands.CONTACT + (left ? 70 : 0);
            Vector3f p = hands.pose(left, null, 1, hit).transformPosition(new Vector3f(end));
            assertTrue(Math.abs(p.x - (left ? -.309f : .329f)) < .001);
            Vector3f q = hands.pose(left, null, 1, hit + PickingHands.SLIDE).transformPosition(new Vector3f(end));
            assertTrue(Math.abs(q.z - p.z - (left ? .05f : .04f)) < .001);
            assertTrue(Math.abs(hands.pose(left, null, 1, 600).transformPosition(end).z
                    - (left ? .864f : .836f)) < .001f);
        }
    }

    @Test
    void centralClicksKeepTheSleevesApart() {
        PickingHands hands = new PickingHands();
        hands.touch(new Vector3f(-.03f,0,.2f), .04f, 0);
        hands.touch(new Vector3f(-.08f,0,.4f), .03f, 60);
        for (int t = 0; t <= 520; t += 5) {
            Matrix4f left = hands.pose(true, null, 1, t);
            Matrix4f right = hands.pose(false, null, 1, t);
            Vector3f[] a = corners(left, 4 / 16f, 8 / 16f, 0, 12 / 16f, -2 / 16f, 2 / 16f);
            Vector3f[] b = corners(right, -8 / 16f, -4 / 16f, 0, 12 / 16f, -2 / 16f, 2 / 16f);
            float edge = -Float.MAX_VALUE;
            for (Vector3f p : a) edge = Math.max(edge, p.x);
            for (Vector3f p : b) assertTrue(p.x > edge, "sleeves overlap at " + t);
        }
    }

    @Test
    void diceHaveRoomEvenWhenRandomPointsKeepColliding() {
        Random repeated = new Random() {
            @Override protected int next(int bits) { return 0; }
        };
        for (Random rng : new Random[]{new Random(321), repeated}) {
            for (boolean human : new boolean[]{true, false}) {
                for (int n = 1; n <= 6300; n++) {
                    int mask = (n - 1) % 63 + 1;
                    Vector3f[] spots = FarkleSession.landingSpots(rng, mask, human);
                    for (int i = 0; i < 6; i++) {
                        Vector3f p = spots[i];
                        assertTrue((p != null) == ((mask & (1 << i)) != 0));
                        if (p == null) continue;
                        assertTrue(!human || p.z >= FarkleSession.DIE / 2);
                        assertTrue(p.distance(CupThrow.REST) >= 0.3f);
                        double corner = FarkleSession.DIE / Math.sqrt(2);
                        assertTrue(Math.abs(p.x) + corner < FarkleSession.FIELD_EDGE);
                        assertTrue(Math.abs(p.z) + corner < FarkleSession.KEPT_ROW - FarkleSession.DIE / 2);
                        for (int j = 0; j < i; j++) {
                            assertTrue(spots[j] == null || p.distance(spots[j]) >= FarkleSession.DIE * 1.5f);
                        }
                    }
                }
            }
        }
    }

    @Test
    void cupAndKeptDiceFitInsideBoardRails() {
        assertTrue(FarkleSession.KEPT_ROW + FarkleSession.DIE / 2 < FarkleSession.FIELD_EDGE);
        for (int frame = 0; frame <= 180; frame++) {
            for (Vector3f p : cupHull(frame / 60f)) {
                if (p.y < 1 / 16f) {
                    assertTrue(Math.max(Math.abs(p.x), Math.abs(p.z)) < FarkleSession.FIELD_EDGE);
                }
            }
        }
    }

    @Test
    void supportingHandClearsTheCupAndLeavesBeforeImpact() {
        for (int frame = 0; frame < 60; frame++) {
            float t = frame / 60f;
            Matrix4f left = CupThrow.leftArm(t);
            if (left == null) {
                assertTrue(t >= 0.62f);
                continue;
            }
            Vector3f[] a = corners(left, 4 / 16f, 8 / 16f, 0, 12 / 16f, -2 / 16f, 2 / 16f);
            assertTrue(separated(a, cupHull(t)), "left t=" + t);
        }
        assertTrue(CupThrow.arm(CupThrow.DURATION) == null);
        assertTrue(CupThrow.cup(CupThrow.SET_DOWN).getTranslation(new Vector3f()).equals(CupThrow.REST));
    }

    @Test
    void cupNeverSinksIntoTheFist() {
        for (float t = 0; t < CupThrow.DURATION; t += 0.01f) {
            Matrix4f arm = CupThrow.arm(t);
            if (arm == null) {
                continue;
            }
            // Test the arm box against the actual leather outer shell.
            Vector3f[] a = corners(arm, -8 / 16f, -4 / 16f, 0, 12 / 16f, -2 / 16f, 2 / 16f);
            Vector3f[] c = cupHull(t);
            assertTrue(separated(a, c), "cup inside the fist at t=" + t);
            if (t <= 2.38f) {
                // A tiny step inward along the grip ray must close the clearance.
                for (Vector3f p : a) p.fma(-0.002f, CupThrow.gripRay(t));
                assertTrue(!separated(a, c), "cup floating away from hand at t=" + t);
            }
        }
    }

    @Test
    void cupIsTurnedOverOntoTheTableAndLiftedOffTheDice() {
        float w = CupThrow.CUP_W / 2, h = CupThrow.CUP_H / 2;
        for (float t = 0; t < CupThrow.DURATION; t += 0.01f) {
            Matrix4f cup = CupThrow.cup(t);
            float low = Float.MAX_VALUE;
            for (Vector3f p : corners(cup, -w, w, -h, h, -w, w)) {
                low = Math.min(low, p.y);
            }
            assertTrue(low > -0.005f, "cup goes into the table at t=" + t);
            if (t >= CupThrow.SLAM && t <= CupThrow.REVEAL) {
                assertTrue(low < 0.01f, "cup is not down on the table at t=" + t);
                assertTrue(cup.transformDirection(new Vector3f(0, 1, 0)).y < -0.98f, "cup is not upside down at t=" + t);
            }
            Matrix4f arm = CupThrow.arm(t);
            for (Vector3f p : corners(arm, -8 / 16f, -4 / 16f, 0, 12 / 16f, -2 / 16f, 2 / 16f)) {
                assertTrue(Math.abs(p.x) > 1 || Math.abs(p.z) > 1 || p.y > -0.005f, "arm goes into the table at t=" + t);
            }
        }
        // The dice are let out exactly where the upturned cup stands.
        Vector3f at = CupThrow.cup(CupThrow.REVEAL).transformPosition(new Vector3f());
        assertTrue(at.distance(CupThrow.SPILL) < 0.02f, "cup is not over the dice when they are let out: " + at);
    }

    private static Vector3f[] corners(Matrix4f m, float x0, float x1, float y0, float y1, float z0, float z1) {
        Vector3f[] out = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            out[i] = m.transformPosition(new Vector3f((i & 1) == 0 ? x0 : x1, (i & 2) == 0 ? y0 : y1, (i & 4) == 0 ? z0 : z1));
        }
        return out;
    }

    private static Vector3f[] cupHull(float t) {
        Matrix4f m = CupThrow.cup(t).scale(CupThrow.CUP_W, CupThrow.CUP_H, CupThrow.CUP_W);
        Vector3f[] hull = new Vector3f[CUP_SIDES * 2];
        for (int i=0;i<CUP_SIDES;i++) {
            hull[i] = m.transformPosition(TableMeshes.rim(i,0.5f,0.5f));
            hull[i+CUP_SIDES] = m.transformPosition(TableMeshes.rim(i,0.414f,-0.5f));
        }
        return hull;
    }

    // Independent world-space separation test for a box and a tapered eight-sided cup.
    private static boolean separated(Vector3f[] a, Vector3f[] b) {
        Vector3f[] ea = {new Vector3f(a[1]).sub(a[0]), new Vector3f(a[2]).sub(a[0]), new Vector3f(a[4]).sub(a[0])};
        var eb = new java.util.ArrayList<Vector3f>();
        java.util.List<Vector3f> axes = new java.util.ArrayList<>(java.util.List.of(ea));
        axes.add(new Vector3f(b[1]).sub(b[0]).cross(new Vector3f(b[2]).sub(b[0])));
        for (int i=0; i<CUP_SIDES; i++) {
            Vector3f side = new Vector3f(b[CUP_SIDES+i]).sub(b[i]);
            Vector3f rim = new Vector3f(b[(i+1)%CUP_SIDES]).sub(b[i]);
            eb.add(side);
            eb.add(rim);
            axes.add(new Vector3f(rim).cross(side));
        }
        for (Vector3f x : ea) {
            for (Vector3f y : eb) {
                axes.add(new Vector3f(x).cross(y));
            }
        }
        for (Vector3f axis : axes) {
            if (axis.lengthSquared() < 1e-10f) {
                continue;
            }
            float aMin = Float.MAX_VALUE, aMax = -Float.MAX_VALUE, bMin = Float.MAX_VALUE, bMax = -Float.MAX_VALUE;
            for (Vector3f p : a) {
                aMin = Math.min(aMin, p.dot(axis));
                aMax = Math.max(aMax, p.dot(axis));
            }
            for (Vector3f p : b) {
                bMin = Math.min(bMin, p.dot(axis));
                bMax = Math.max(bMax, p.dot(axis));
            }
            if (aMax <= bMin || bMax <= aMin) {
                return true;
            }
        }
        return false;
    }

    // The arm has the agreed proportions, never rolls about its length (palm side down, other sides level),
    // and its shoulder end lies out of frame.
    private static void check(Matrix4f m, Vector3f cam, Vector3f f, Vector3f u, String where) {
        Vector3f shoulder = m.transformPosition(new Vector3f(-6 / 16f, 0, 0));
        Vector3f fist = m.transformPosition(new Vector3f(-6 / 16f, 12 / 16f, 0));
        // 3/4 of the arm's width and 1.5 times its length.
        assertTrue(Math.abs(m.transformDirection(new Vector3f(1, 0, 0)).length() - 0.75f) < 1e-4, where + ": width");
        assertTrue(Math.abs(fist.distance(shoulder) - 0.75f * 1.5f) < 1e-4, where + ": length");
        assertTrue(Math.abs(m.transformDirection(new Vector3f(0, 0, 1)).normalize().y) < 1e-4, where + ": the arm is rolled");
        assertTrue(m.transformDirection(new Vector3f(1, 0, 0)).y < 0, where + ": the palm does not face the board");

        // The shoulder end face is out of frame when all four of its corners lie beyond the same edge of the frame.
        Vector3f[] face = new Vector3f[4];
        for (int i = 0; i < 4; i++) {
            face[i] = m.transformPosition(new Vector3f((i & 1) == 0 ? -8 / 16f : -4 / 16f, 0, (i & 2) == 0 ? -2 / 16f : 2 / 16f)).sub(cam);
        }
        boolean[] beyond = {true, true, true, true, true}; // behind the camera, past right, left, top, bottom
        for (Vector3f c : face) {
            float d = c.dot(f), a = c.x, b = c.dot(u);
            beyond[0] &= d < 0.05f;
            beyond[1] &= a > TAN * ASPECT * d;
            beyond[2] &= a < -TAN * ASPECT * d;
            beyond[3] &= b > TAN * d;
            beyond[4] &= b < -TAN * d;
        }
        assertTrue(beyond[0] || beyond[1] || beyond[2] || beyond[3] || beyond[4], where + ": the end of the arm is on screen");
    }
}
