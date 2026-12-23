package dev.farkle.client;

import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static dev.farkle.client.TableMeshes.SIDES;

/** First-person throw in table space (+x right, +y up, +z towards the player). */
final class CupThrow {
    /** The seated camera: just behind the near edge, looking down at the middle of the table. */
    static final Vector3f SEAT = new Vector3f(0, .95f, 1.55f);
    static final float SEAT_PITCH = 29;
    static final float DURATION = 2.9f; // seconds
    static final float CUP_W = .278f;
    static final float CUP_H = .375f;
    // Direction changes of the two-handed shake, then the one-handed flip.
    static final float SHAKE_UP = .17f;
    static final float SHAKE_BACK = .285f;
    static final float SECOND_UP = .39f;
    static final float SECOND_BACK = .485f;
    static final float FLIP = .63f;
    /** The upturned cup hits the table. */
    static final float SLAM = .81f;
    static final float SWEEP = .91f;
    static final float TURN = 1.22f;
    /** The cup starts to rise off the dice: they are let out from under it. */
    static final float REVEAL = 1.44f;
    /** The rim has now lifted clear of the board. */
    static final float SPILL_START = 1.505f;
    /** Where the upturned cup stands just before it is lifted (its centre): the dice lie around here. */
    static final Vector3f SPILL = new Vector3f(.14f, CUP_H / 2, .375f);
    static final float SET_DOWN = 1.96f;
    static final float RELEASE = 2.38f;
    // The player's own arm model (12 px long, 4 px square), slimmed to 3/4 and stretched 1.5 times along its length.
    static final float ARM_WIDTH = .75f;
    static final float ARM_STRETCH = 1.5f;
    static final float ARM_LENGTH = .75f * ARM_STRETCH;

    // The forearm comes from here: to the right of and behind the seated camera, about at eye level.
    private static final Vector3f ANCHOR = new Vector3f(1.85f, 1.05f, 2.04f);
    /** Cup standing in the near-right corner of the table (its centre). */
    static final Vector3f REST = new Vector3f(.64f, CUP_H / 2, .64f);
    private static final float ARM_HALF = ARM_WIDTH * 2 / 16f;

    // Seconds since the start of the throw. Cup poses drive both the grip and the dice release.
    private record Key(float t, Vector3f center, float pitch, float roll, boolean stop) {
        Key(float t, float x, float y, float z, float pitch, float roll) {
            this(t, new Vector3f(x, y, z), pitch, roll, false);
        }
    }

    private static final Key[] KEYS = {
            new Key(0, new Vector3f(-.06f, .345f, 1.43f), 12, 21, true),
            new Key(SHAKE_UP, -.012f, .505f, 1.08f, 12, 28),
            new Key(SHAKE_BACK, -.057f, .369f, 1.135f, 21, 17),
            new Key(SECOND_UP, .064f, .518f, 1.01f, 10, 34),
            new Key(SECOND_BACK, .182f, .415f, 1.045f, 20, 43),
            new Key(.59f, .43f, .508f, .79f, 12, 87),
            new Key(FLIP, .47f, .525f, .67f, 6, 112),
            new Key(.72f, .405f, .365f, .455f, 1, 154),
            new Key(.785f, .32f, .232f, .36f, 0, 177),
            new Key(SLAM, new Vector3f(.305f, CUP_H / 2, .35f), 0, 180, true),
            new Key(SWEEP, .31f, CUP_H / 2, .36f, 0, 180),
            new Key(1.08f, .35f, CUP_H / 2, .46f, 0, 180),
            new Key(TURN, .315f, CUP_H / 2, .51f, 0, 180),
            new Key(1.36f, .186f, CUP_H / 2, .452f, 0, 180),
            new Key(REVEAL, SPILL, 0, 180, true),
            new Key(SPILL_START, .155f, .353f, .365f, 1, 172),
            new Key(1.59f, .382f, .529f, .32f, 9, 104),
            new Key(1.68f, .591f, .59f, .395f, 18, 50),
            new Key(1.765f, .68f, .494f, .488f, 16, 20),
            new Key(1.89f, .653f, .255f, .61f, 3, 5),
            new Key(SET_DOWN, REST, 0, 0, true)
    };
    // The grip is solved in cup-local coordinates against the tapered eight-sided hull.
    private static final Vector3f[] HULL = new Vector3f[SIDES * 2];
    private static final Vector3f[] WALLS = new Vector3f[SIDES];
    private static final Vector3f[] RAILS = new Vector3f[SIDES];
    private static final Vector3f[] RIM = new Vector3f[SIDES];

    static {
        for (int i = 0; i < SIDES; i++) {
            HULL[i] = TableMeshes.rim(i, .5f, .5f).mul(CUP_W, CUP_H, CUP_W);
            HULL[i + SIDES] = TableMeshes.rim(i, .414f, -.5f).mul(CUP_W, CUP_H, CUP_W);
        }
        for (int i = 0; i < SIDES; i++) {
            RAILS[i] = new Vector3f(HULL[i]).sub(HULL[i + SIDES]);
            RIM[i] = new Vector3f(HULL[(i + 1) % SIDES]).sub(HULL[i]);
            WALLS[i] = new Vector3f(RAILS[i]).cross(RIM[i]).normalize();
        }
    }

    private CupThrow() {
    }

    // The throw of a freshly filled cup, which is in view already.
    static Matrix4f reloaded(float t) {
        float u = 1 - Ease.smooth(t, 0, SHAKE_UP);
        return cup(t).translateLocal(.035f * u, .047f * u, -.313f * u);
    }

    static Matrix4f cup(float t) {
        if (t < 0) return new Matrix4f().translate(REST);
        if (t >= SET_DOWN) {
            // The cup goes over the rail and below the frame.
            float lift = Ease.smooth(t, RELEASE, RELEASE + .16f);
            float back = Ease.smooth(t, RELEASE + .09f, DURATION);
            return new Matrix4f().translate(REST).translate(.08f * back, .12f * lift, back);
        }
        // The wrist traces a small arc while the inverted rim stays on the wood.
        float twist = -.32f * Ease.smooth(t, .77f, 1.16f) + .48f * Ease.smooth(t, 1.16f, 1.47f)
                - .16f * Ease.smooth(t, 1.47f, SET_DOWN);
        return new Matrix4f().translate(center(t)).rotate(tilt(t)).rotateY(twist);
    }

    static Matrix4f holdingArm(Matrix4f cup, float t) {
        Vector3f center = cup.getTranslation(new Vector3f());
        float press = Ease.smooth(t, .48f, .83f) - Ease.smooth(t, 1.4f, 1.77f);
        float sweep = Ease.smooth(t, .88f, 1.34f) - Ease.smooth(t, 1.44f, 1.72f);
        // The elbow trails the cup, then drops as the player relaxes the grip.
        Vector3f dir = new Vector3f(t > RELEASE ? REST : center).sub(ANCHOR)
                .add(.67f * (1 - press) - .25f * sweep, .18f * press, -.2f * sweep).normalize();
        Vector3f fist = grip(cup, dir, gripRay(t));
        return armTo(fist, dir);
    }

    static Vector3f gripRay(float t) {
        float curl = Ease.smooth(t, .57f, 1.23f) - Ease.smooth(t, 1.38f, 1.74f);
        return new Vector3f(1 - .84f * curl, .15f + .12f * curl, .78f + .72f * curl);
    }

    // An approaching wrist stays outside the leather and the raised rim.
    static void clearRim(Matrix4f cup, Vector3f dir, Vector3f wrist) {
        Vector3f delta = new Vector3f(wrist).sub(cup.getTranslation(new Vector3f()));
        if (delta.lengthSquared() < 1e-8f) delta.set(-1, 0, 0);
        Vector3f contact = grip(cup, dir, delta.normalize());
        if (delta.dot(contact) > delta.dot(wrist)) wrist.set(contact);
    }

    private static Vector3f grip(Matrix4f cup, Vector3f dir, Vector3f ray) {
        Quaternionf inv = cup.getNormalizedRotation(new Quaternionf()).conjugate();
        Vector3f localRay = inv.transform(new Vector3f(ray));
        Quaternionf rotation = inv.mul(armRotation(dir));
        Vector3f[] half = {
                rotation.transform(new Vector3f(ARM_HALF, 0, 0)),
                rotation.transform(new Vector3f(0, ARM_LENGTH / 2, 0)),
                rotation.transform(new Vector3f(0, 0, ARM_HALF))
        };
        Vector3f axis = new Vector3f();
        float d = clearance(axis.set(0, 1, 0), half, localRay);
        for (Vector3f edge : half) {
            d = Math.min(d, clearance(edge, half, localRay));
            for (int i = 0; i < SIDES; i++) {
                d = Math.min(d, clearance(edge.cross(RAILS[i], axis), half, localRay));
                if (i < SIDES / 2) d = Math.min(d, clearance(edge.cross(RIM[i], axis), half, localRay));
            }
        }
        for (Vector3f face : WALLS) d = Math.min(d, clearance(face, half, localRay));
        return cup.getTranslation(new Vector3f()).fma(d + .0004f, ray);
    }

    private static float clearance(Vector3f axis, Vector3f[] half, Vector3f ray) {
        float speed = axis.dot(ray);
        if (Math.abs(speed) < 1e-7f) return Float.POSITIVE_INFINITY;
        float sign = Math.signum(speed);
        float extent = 0;
        for (Vector3f p : HULL) extent = Math.max(extent, sign * p.dot(axis));
        // The hand origin lies on its end face, half an arm length from the box centre.
        extent += sign * axis.dot(half[1]);
        for (Vector3f edge : half) extent += Math.abs(edge.dot(axis));
        return extent / Math.abs(speed);
    }

    // The left hand briefly steadies the cup at the bottom of the frame, then falls away.
    static Matrix4f leftArm(float t) {
        if (t < 0 || t >= .62f) return null;
        return supportingArm(cup(Math.min(t, .39f)), t);
    }

    static Matrix4f supportingArm(Matrix4f cup, float t) {
        float drop = Ease.smooth(t, .365f, .62f);
        Vector3f dir = cup.getTranslation(new Vector3f()).sub(-1.3f, .82f, 2.12f).normalize();
        Vector3f fist = grip(cup, dir, new Vector3f(-1, .61f, .15f));
        fist.add(-.23f * drop, -.3f * drop, .28f * drop);
        // Left arm pivot is at +6 px, with the palm on the opposite face.
        return armTo(fist, dir).translate(-6 / 16f, 0, 0).rotateY(Mth.PI).translate(-6 / 16f, 0, 0);
    }

    // A small forward lean follows the descending cup and settles as the hand withdraws.
    static float lean(float t) {
        return Ease.smooth(t, .39f, .98f) - Ease.smooth(t, 1.53f, 2.82f);
    }

    // Fits the three-pixel arm of slim skins, centred at +/-5.5, to the contact box of the wide one.
    static Matrix4f fitSlim(Matrix4f arm, boolean left) {
        float side = left ? 1 : -1;
        return arm.translate(side * 6 / 16f, 0, 0).scale(4 / 3f, 1, 1).translate(-side * 5.5f / 16f, 0, 0);
    }

    static Matrix4f reach(Vector3f hand, Vector3f direction, boolean left) {
        Matrix4f arm = armTo(hand, direction);
        return left ? arm.translate(-6 / 16f, 0, 0).rotateY(Mth.PI).translate(-6 / 16f, 0, 0) : arm;
    }

    // renderRightHand draws the arm from (-6, 0, 0) px down +y to the fist at (-6, 12, 0) px: point that along
    // the given unit direction, with the fist at the hand.
    private static Matrix4f armTo(Vector3f hand, Vector3f dir) {
        Vector3f shoulder = new Vector3f(hand).sub(new Vector3f(dir).mul(ARM_LENGTH));
        return new Matrix4f().translate(shoulder)
                .rotate(armRotation(dir))
                .scale(ARM_WIDTH, ARM_STRETCH, ARM_WIDTH)
                .translate(6 / 16f, 0, 0);
    }

    /**
     * Turns the arm model's length (+y) along `dir` without ever rolling it about that length: its palm side
     * (+x, the inner side of a right arm) faces straight down as far as the direction allows and its other sides stay level.
     */
    static Quaternionf armRotation(Vector3f dir) {
        Vector3f y = new Vector3f(dir).normalize();
        Vector3f x = new Vector3f(y).mul(y.y).add(0, -1, 0).normalize(); // straight down, made square to the arm
        Vector3f z = new Vector3f(x).cross(y);
        return new Quaternionf().setFromNormalized(new Matrix3f(x, y, z));
    }

    // Hermite spline through the keys. The hand stops only at keys marked so.
    private static Vector3f center(float t) {
        int i = segment(t);
        float dt = KEYS[i + 1].t - KEYS[i].t;
        float u = Mth.clamp((t - KEYS[i].t) / dt, 0, 1);
        Vector3f m0 = tangent(i), m1 = tangent(i + 1);
        float h00 = 2 * u * u * u - 3 * u * u + 1, h10 = u * u * u - 2 * u * u + u, h01 = -2 * u * u * u + 3 * u * u,
                h11 = u * u * u - u * u;
        Vector3f h = new Vector3f(KEYS[i].center).mul(h00)
                .add(new Vector3f(m0).mul(h10 * dt))
                .add(new Vector3f(KEYS[i + 1].center).mul(h01))
                .add(new Vector3f(m1).mul(h11 * dt));
        return h;
    }

    private static Quaternionf tilt(float t) {
        int i = segment(t);
        float dt = KEYS[i + 1].t - KEYS[i].t;
        float u = Mth.clamp((t - KEYS[i].t) / dt, 0, 1);
        float pitch = hermite(KEYS[i].pitch, KEYS[i + 1].pitch, angleTangent(i, true) * dt, angleTangent(i + 1, true) * dt, u);
        float roll = hermite(KEYS[i].roll, KEYS[i + 1].roll, angleTangent(i, false) * dt, angleTangent(i + 1, false) * dt, u);
        return new Quaternionf().rotateZ(roll * Mth.DEG_TO_RAD).rotateX(pitch * Mth.DEG_TO_RAD);
    }

    private static Vector3f tangent(int i) {
        if (KEYS[i].stop) return new Vector3f();
        Vector3f before = KEYS[i - 1].center, at = KEYS[i].center, after = KEYS[i + 1].center;
        Vector3f velocity = new Vector3f(after).sub(before).div(KEYS[i + 1].t - KEYS[i - 1].t);
        // Each axis reverses on its key.
        for (int axis = 0; axis < 3; axis++) {
            if ((at.get(axis) - before.get(axis)) * (after.get(axis) - at.get(axis)) <= 0)
                velocity.setComponent(axis, 0);
        }
        return velocity;
    }

    private static float angleTangent(int i, boolean pitch) {
        if (KEYS[i].stop) return 0;
        float before = pitch ? KEYS[i - 1].pitch : KEYS[i - 1].roll, after = pitch ? KEYS[i + 1].pitch : KEYS[i + 1].roll;
        return (after - before) / (KEYS[i + 1].t - KEYS[i - 1].t);
    }

    private static float hermite(float a, float b, float ma, float mb, float u) {
        return (2 * u * u * u - 3 * u * u + 1) * a + (u * u * u - 2 * u * u + u) * ma + (-2 * u * u * u + 3 * u * u) * b
                + (u * u * u - u * u) * mb;
    }

    private static int segment(float t) {
        for (int i = 0; i < KEYS.length - 2; i++) {
            if (t < KEYS[i + 1].t) return i;
        }
        return KEYS.length - 2;
    }
}
