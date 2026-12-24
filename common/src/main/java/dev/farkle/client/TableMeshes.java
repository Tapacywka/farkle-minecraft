package dev.farkle.client;

import org.joml.Vector3f;

/** The shapes of the things on and at a table, each in units of its own. */
final class TableMeshes {
    /** What is cut from each corner of a die. */
    static final float CUT = 1 / 16f;
    static final Mesh DIE = die();

    /** The cup and the pouch have as many sides, and these lie in the same way in their textures. */
    static final int SIDES = 8;
    /** How wide and high those textures are. */
    static final float SHEET = 64;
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
            mesh.upright(new Vector3f[]{p, q, r, r}, .005f, .03f, .005f, .03f, p);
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
        return new float[]{from / SHEET, (from + (side % 2 == 0 ? 6 : 8)) / SHEET};
    }

    /** The same seen from outside, where the sides follow each other the other way round. */
    static float[] outside(int side) {
        float[] u = inside((SIDES - side) % SIDES);
        return new float[]{u[1], u[0]};
    }

    /** One side of a ring: its lower and upper edge, both given in the order of the rim. */
    static void side(Mesh mesh, Vector3f[] low, Vector3f[] high, int i, float[] u, float vLow, float vHigh, Vector3f outward) {
        int j = (i + 1) % SIDES;
        mesh.face(new Vector3f[]{low[i], low[j], high[j], high[i]}, new float[]{u[0], u[1], u[1], u[0]},
                new float[]{vLow, vLow, vHigh, vHigh}, outward);
    }

    /** Closes a ring this wide with a flat piece, which is a square of the texture in pixels. */
    static void plate(Mesh mesh, Vector3f[] ring, float wide, int left, int top, int size, Vector3f outward) {
        for (int[] quad : new int[][]{{0, 1, 2, 3}, {0, 3, 4, 7}, {4, 5, 6, 7}}) {
            Vector3f[] corners = new Vector3f[4];
            float[] u = new float[4], v = new float[4];
            for (int i = 0; i < 4; i++) {
                corners[i] = ring[quad[i]];
                u[i] = (left + (corners[i].x / wide + .5f) * size) / SHEET;
                v[i] = (top + (corners[i].z / wide + .5f) * size) / SHEET;
            }
            mesh.face(corners, u, v, outward);
        }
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
            side(mesh, foot, rim, i, out, 16 / SHEET, 0, away);
            side(mesh, bottom, mouth, i, in, 32 / SHEET, 16 / SHEET, new Vector3f(away).negate());
            side(mesh, rim, mouth, i, out, 33 / SHEET, 32 / SHEET, up);
        }
        plate(mesh, foot, .828f, 0, 34, 12, down);
        plate(mesh, bottom, 2 * CupLoad.BASE_RADIUS, 12, 34, 12, up);
        return mesh;
    }

    // --- the stool ---

    private static Mesh stool() {
        Mesh mesh = new Mesh();
        float under = STOOL_SEAT * 16 - 2, rest = FOOT_REST * 16;
        box(mesh, -4, under, -4, 4, under + 2, 4, new int[][]{{0, 0}, {8, 0}, {0, 8}, {0, 10}, {8, 10}, {8, 8}});
        int[] outside = {0, 12}, end = {2, 12}, inside = {4, 12}, middle = {6, 12}, foot = {8, 12};
        for (int x : new int[]{-3, 3}) for (int z : new int[]{-3, 3}) {
            box(mesh, x - 1, 0, z - 1, x + 1, under, z + 1, new int[][]{null, foot, z < 0 ? end : middle, z < 0 ? middle : end,
                    x < 0 ? outside : inside, x < 0 ? inside : outside});
        }
        // The rail for the feet, on the side of the table.
        box(mesh, -4, rest - 1, -5, 4, rest, -4, new int[][]{{16, 0}, {16, 1}, {16, 2}, {16, 3}, {24, 0}, {24, 1}});
        return mesh;
    }

    /**
     * A box, with a pixel of its texture of 32 by 32 to each sixteenth of a block.
     *
     * @param faces where its top, underside, front, back, left and right side begin in the texture, or null where nobody
     *              sees them; the front looks towards -z
     */
    private static void box(Mesh mesh, float x, float y, float z, float X, float Y, float Z, int[][] faces) {
        float[][][] corners = {{{x, Y, z}, {x, Y, Z}, {X, Y, Z}, {X, Y, z}}, {{x, y, Z}, {x, y, z}, {X, y, z}, {X, y, Z}},
                {{X, Y, z}, {X, y, z}, {x, y, z}, {x, Y, z}}, {{x, Y, Z}, {x, y, Z}, {X, y, Z}, {X, Y, Z}},
                {{x, Y, z}, {x, y, z}, {x, y, Z}, {x, Y, Z}}, {{X, Y, Z}, {X, y, Z}, {X, y, z}, {X, Y, z}}};
        for (int i = 0; i < 6; i++) {
            if (faces[i] == null) continue;
            float wide = i < 4 ? X - x : Z - z, high = i < 2 ? Z - z : Y - y;
            Vector3f[] face = new Vector3f[4];
            for (int k = 0; k < 4; k++) face[k] = new Vector3f(corners[i][k]).div(16);
            float left = faces[i][0] / 32f, top = faces[i][1] / 32f, right = left + wide / 32, low = top + high / 32;
            int axis = i < 2 ? 1 : i < 4 ? 2 : 0;
            mesh.face(face, new float[]{left, left, right, right}, new float[]{top, low, low, top},
                    new Vector3f().setComponent(axis, i == 0 || i == 3 || i == 5 ? 1 : -1));
        }
    }
}
