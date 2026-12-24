package dev.farkle.client;

import org.joml.Vector3f;

/** The shapes of the things on and at a table, each in units of its own. */
final class TableMeshes {
    /** What is cut from each corner of a die. */
    static final float CUT = 1 / 16f;
    static final Mesh DIE = die();

    /** The cup and the pouch have as many sides, and their leather is laid out in the same way: 56 pixels around. */
    static final int SIDES = 8;
    static final int AROUND = 56;
    // One corner coordinate is inset, keeping the four main sides slightly wider.
    private static final float[] RIM_X = {1, .5f, -.5f, -1, -1, -.5f, .5f, 1};
    static final Mesh CUP = cup();

    /** The rail for the feet, and the top of the seat, above the floor. */
    static final float FOOT_REST = .286f, STOOL_SEAT = 9 / 16f;
    /** Drawn under a player at a table. Its origin is on the floor below the seat, the table is towards -z. */
    static final Mesh STOOL = stool();

    private TableMeshes() {
    }

    // --- the die ---

    // Each face is an octagon with just one texel cut from each corner.
    private static Vector3f point(int axis, int sign, float u, float v) {
        return new Vector3f().setComponent(axis, sign * .5f).setComponent((axis + 1) % 3, u).setComponent((axis + 2) % 3, v);
    }

    private static Mesh die() {
        Mesh mesh = new Mesh();
        int[] slots = {2, 3, 0, 5, 1, 4};
        float a = .5f, b = a - CUT;
        float[] x = {-b, b, a, a, b, -b, -a, -a};
        float[] y = {-a, -a, -b, b, a, a, b, -b};
        // Three coplanar quads per face, with continuous UVs across the joins.
        int[] indices = {0, 1, 2, 3, 0, 3, 4, 5, 0, 5, 6, 7};
        for (int i = 0; i < 6; i++) {
            int axis = i / 2, sign = 1 - 2 * (i % 2);
            Vector3f normal = new Vector3f().setComponent(axis, sign);
            for (int n : indices) mesh.corner(point(axis, sign, sign * x[n], y[n]), normal, (slots[i] + a + x[n]) / 6, a - y[n]);
        }
        for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2) for (int sz = -1; sz <= 1; sz += 2) {
            Vector3f p = new Vector3f(sx * b, sy * a, sz * a), q = new Vector3f(sx * a, sy * b, sz * a),
                    r = new Vector3f(sx * a, sy * a, sz * b);
            mesh.upright(new Vector3f[]{p, q, r, r}, .005f, .03f, .005f, .03f, -1, p);
        }
        return mesh;
    }

    // --- the cup ---

    static Vector3f rim(int i, float r, float y) {
        return new Vector3f(RIM_X[i % SIDES] * r, y, RIM_X[(i + 6) % SIDES] * r);
    }

    /** Where a side begins and ends in the texture, seen from within. Narrow and wide sides take turns. */
    static float[] inside(int side) {
        float from = side / 2 * 14 + side % 2 * 6;
        return new float[]{from / AROUND, (from + (side % 2 == 0 ? 6 : 8)) / AROUND};
    }

    /** The same seen from outside, where the sides follow each other the other way round. */
    static float[] outside(int side) {
        float[] u = inside((SIDES - side) % SIDES);
        return new float[]{u[1], u[0]};
    }

    /** One side of a ring: its lower and upper edge, both given in the order of the rim. */
    static void side(Mesh mesh, Vector3f[] low, Vector3f[] high, int i, float[] u, float vLow, float vHigh, int color,
            Vector3f outward) {
        int j = (i + 1) % SIDES;
        mesh.face(new Vector3f[]{low[i], low[j], high[j], high[i]}, new float[]{u[0], u[1], u[1], u[0]},
                new float[]{vLow, vLow, vHigh, vHigh}, color, outward);
    }

    /** One of the wedges that close a ring. */
    static void wedge(Mesh mesh, Vector3f[] ring, Vector3f middle, int i, float[] u, float vRing, float vMiddle, int color,
            Vector3f outward) {
        float half = (u[0] + u[1]) / 2;
        mesh.face(new Vector3f[]{ring[i], ring[(i + 1) % SIDES], middle, middle}, new float[]{u[0], u[1], half, half},
                new float[]{vRing, vRing, vMiddle, vMiddle}, color, outward);
    }

    static Vector3f[] ring(float r, float y) {
        Vector3f[] ring = new Vector3f[SIDES];
        for (int i = 0; i < SIDES; i++) ring[i] = rim(i, r, y);
        return ring;
    }

    private static Mesh cup() {
        Mesh mesh = new Mesh();
        Vector3f[] rim = ring(.5f, .5f), foot = ring(.414f, -.5f);
        Vector3f[] mouth = ring(.445f, .5f), bottom = ring(CupLoad.BASE_RADIUS, -.43f);
        Vector3f up = new Vector3f(0, 1, 0), down = new Vector3f(0, -1, 0);
        for (int i = 0; i < SIDES; i++) {
            float[] out = outside(i), in = inside(i);
            Vector3f away = new Vector3f(rim[i]).add(rim[(i + 1) % SIDES]).mul(1, 0, 1);
            side(mesh, foot, rim, i, out, .5f, 0, -1, away);
            side(mesh, bottom, mouth, i, in, 1, .5f, -1, new Vector3f(away).negate());
            side(mesh, rim, mouth, i, out, .03f, 0, -1, up);
            wedge(mesh, foot, new Vector3f(0, -.5f, 0), i, out, .81f, .84f, -1, down);
            wedge(mesh, bottom, new Vector3f(0, -.43f, 0), i, in, .81f, .84f, 0xFFBDA694, up);
        }
        return mesh;
    }

    // --- the stool ---

    private static Mesh stool() {
        Mesh mesh = new Mesh();
        float leg = 2 / 16f, spread = 2.6f / 16;
        wood(mesh, 0, STOOL_SEAT - 1 / 16f, 0, 7.6f / 16, 2 / 16f, 7 / 16f, 0xffe8d9cd);
        for (int x : new int[]{-1, 1}) {
            for (int z : new int[]{-1, 1}) {
                wood(mesh, x * spread, (STOOL_SEAT - leg) / 2, z * spread * .9f, leg, STOOL_SEAT - leg, leg, -1);
            }
            wood(mesh, x * spread, .17f, 0, 1.2f / 16, 1.2f / 16, 3.2f / 16, 0xffd8c8bc);
            wood(mesh, x * spread, FOOT_REST - .03f, -.215f, 1.2f / 16, 1.2f / 16, 1.6f / 16, 0xffd8c8bc);
        }
        wood(mesh, 0, .17f, spread * .9f, 3.4f / 16, 1.2f / 16, 1.2f / 16, 0xffd8c8bc);
        // The brass-bound rail under the feet.
        bar(mesh, 0, FOOT_REST - .034f, -.262f, 7.4f / 16, 1.1f / 16, 1.2f / 16, 0, 8, true, -1);
        return mesh;
    }

    // Dark table wood. The pieces are cut from different places of it.
    private static void wood(Mesh mesh, float x, float y, float z, float w, float h, float d, int tint) {
        bar(mesh, x, y, z, w, h, d, Math.floorMod(Math.round((x * 3 + z * 5 + y) * 64), 24), 32, false, tint);
    }

    /**
     * A bar with the same pixels as the table, 32 to the block, whose grain follows the longer edge of every face.
     *
     * @param u    where it is cut from the texture of the frame, in pixels
     * @param flat whether the grain lies there, instead of standing upright
     */
    private static void bar(Mesh mesh, float x, float y, float z, float w, float h, float d, int u, int v, boolean flat,
            int tint) {
        float[] size = {w, h, d};
        for (int axis = 0; axis < 3; axis++) for (int sign : new int[]{-1, 1}) {
            float wide = size[(axis + 1) % 3], high = size[(axis + 2) % 3];
            boolean turn = flat ? wide < high : wide > high;
            Vector3f[] corners = new Vector3f[4];
            for (int i = 0; i < 4; i++) {
                int k = turn ? (i + 3) % 4 : i;
                corners[i] = point(axis, sign, k == 0 || k == 3 ? -.5f : .5f, k < 2 ? -.5f : .5f).mul(w, h, d).add(x, y, z);
            }
            float across = turn ? high : wide, down = turn ? wide : high;
            mesh.upright(corners, u / 64f, v / 64f, u / 64f + across / 2, v / 64f + down / 2, tint,
                    new Vector3f().setComponent(axis, sign));
        }
    }
}
