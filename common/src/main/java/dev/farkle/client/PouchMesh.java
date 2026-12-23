package dev.farkle.client;

import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

import static dev.farkle.client.TableMeshes.SIDES;

/**
 * The dice pouch: of the same leather as the cup and with as many sides, a round belly and a neck with a cord. In blocks,
 * its bottom at the origin.
 */
final class PouchMesh {
    // From the bottom to the hem: how far out, how high; and the row of the texture there, whose lower half is the inside.
    private static final float[][] KNOTTED = {{.082f, 0}, {.132f, .034f}, {.15f, .095f}, {.128f, .16f}, {.05f, .205f},
            {.088f, .262f}};
    private static final float[][] LOOSE = {{.082f, 0}, {.13f, .034f}, {.146f, .095f}, {.143f, .162f}, {.122f, .212f},
            {.136f, .262f}};
    private static final float[][] EMPTY = {{.07f, 0}, {.112f, .03f}, {.122f, .1f}, {.12f, .17f}, {.108f, .222f}, {.126f, .275f}};
    private static final float[] ROWS = {24, 20, 14, 8, 4, 0};
    private static final float INSIDE = 32, SIZE = 64;
    static final int NECK = 4, HEM = 5;
    private static final float THICK = .008f;

    static final Mesh TIED = of(0, 0), OPEN = of(1, 0);
    private static Mesh last = TIED;
    private static float lastLoose, lastEmpty;

    private PouchMesh() {
    }

    /**
     * The mesh for this shape. The last one is kept.
     *
     * @param loose 0 = tied, 1 = the mouth is open
     * @param empty how limp it hangs, 0..1
     */
    static Mesh shaped(float loose, float empty) {
        if (lastLoose != loose || lastEmpty != empty) {
            last = of(loose, empty);
            lastLoose = loose;
            lastEmpty = empty;
        }
        return last;
    }

    /** How far out the leather is at one of its rings, the bottom being the first and the hem the last, and how high. */
    static float[] ring(int k, float loose, float empty) {
        return new float[]{Mth.lerp(empty, Mth.lerp(loose, KNOTTED[k][0], LOOSE[k][0]), EMPTY[k][0]),
                Mth.lerp(empty, Mth.lerp(loose, KNOTTED[k][1], LOOSE[k][1]), EMPTY[k][1])};
    }

    private static Mesh of(float loose, float empty) {
        Mesh mesh = new Mesh();
        Vector3f[][] out = new Vector3f[ROWS.length][SIDES], in = new Vector3f[ROWS.length][SIDES];
        for (int k = 0; k < ROWS.length; k++) {
            float r = ring(k, loose, empty)[0], y = ring(k, loose, empty)[1];
            for (int i = 0; i < SIDES; i++) {
                // The gathered hem stands in folds, the open one is a little uneven.
                boolean even = (i & 1) == 0;
                float fold = k < HEM ? 1 : Mth.lerp(loose, even ? .82f : 1.12f, even ? .97f : 1.03f);
                float drop = k < HEM ? 0 : even ? -.012f : .004f;
                out[k][i] = TableMeshes.rim(i, r * fold, y + drop);
                in[k][i] = TableMeshes.rim(i, Math.max(.01f, r * fold - THICK), Math.max(THICK, y + drop));
            }
        }
        Vector3f up = new Vector3f(0, 1, 0), down = new Vector3f(0, -1, 0);
        for (int i = 0; i < SIDES; i++) {
            float[] outside = pixels(TableMeshes.outside(i)), inside = pixels(TableMeshes.inside(i));
            for (int k = 0; k < HEM; k++) {
                int j = (i + 1) % SIDES, shade = Math.round(255 * (.42f + .11f * k));
                Vector3f away = new Vector3f(out[k][i]).add(out[k][j]).add(out[k + 1][i]).add(out[k + 1][j]).mul(1, 0, 1);
                TableMeshes.side(mesh, out[k], out[k + 1], i, outside, ROWS[k] / SIZE, ROWS[k + 1] / SIZE, -1, away);
                TableMeshes.side(mesh, in[k], in[k + 1], i, inside, (INSIDE + ROWS[k]) / SIZE, (INSIDE + ROWS[k + 1]) / SIZE,
                        FastColor.ARGB32.color(255, shade, shade, shade), away.negate());
            }
            TableMeshes.side(mesh, out[HEM], in[HEM], i, outside, 1 / SIZE, 0, -1, up);
            TableMeshes.wedge(mesh, out[0], new Vector3f(), i, outside, 24 / SIZE, 27 / SIZE, -1, down);
            TableMeshes.wedge(mesh, in[0], new Vector3f(0, THICK, 0), i, inside, 56 / SIZE, 59 / SIZE, 0xff6a6a6a, up);
        }
        cord(mesh, ring(NECK, loose, empty), 1 - loose);
        return mesh;
    }

    private static float[] pixels(float[] around) {
        return new float[]{around[0] * TableMeshes.AROUND / SIZE, around[1] * TableMeshes.AROUND / SIZE};
    }

    // Around the neck, with its knot and two ends. When it is drawn tight they stand further off.
    private static void cord(Mesh mesh, float[] neck, float tight) {
        float r = neck[0] + .007f, y = neck[1];
        for (int i = 0; i < SIDES; i++) strand(mesh, TableMeshes.rim(i, r, y), TableMeshes.rim(i + 1, r, y), .0085f);
        Vector3f knot = new Vector3f(0, y, r + .006f);
        strand(mesh, new Vector3f(knot).add(-.014f, 0, 0), new Vector3f(knot).add(.014f, 0, 0), .014f);
        for (int side : new int[]{-1, 1}) {
            Vector3f bend = new Vector3f(knot).add(side * .024f, -.03f, .04f + .02f * tight);
            Vector3f end = new Vector3f(knot).add(side * .036f, side < 0 ? -.085f : -.11f, .062f + .035f * tight);
            strand(mesh, knot, bend, .0065f);
            strand(mesh, bend, end, .0065f);
            strand(mesh, end, new Vector3f(end).add(side * .002f, -.014f, .002f), .0105f);
        }
    }

    /** @param half half of its thickness */
    private static void strand(Mesh mesh, Vector3f a, Vector3f b, float half) {
        Vector3f way = new Vector3f(b).sub(a).normalize();
        Vector3f x = Math.abs(way.y) > .9f ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
        x.fma(-x.dot(way), way).normalize();
        Vector3f z = new Vector3f(way).cross(x);
        Vector3f from = new Vector3f(a).fma(-half * .7f, way), to = new Vector3f(b).fma(half * .7f, way);
        Vector3f[] near = new Vector3f[4], far = new Vector3f[4];
        for (int i = 0; i < 4; i++) {
            Vector3f off = new Vector3f(x).mul(((i + 1) & 2) == 0 ? half : -half).fma((i & 2) == 0 ? half : -half, z);
            near[i] = new Vector3f(from).add(off);
            far[i] = new Vector3f(to).add(off);
        }
        float left = 57 / SIZE, right = 63 / SIZE, top = 1 / SIZE, bottom = 4 / SIZE;
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) & 3;
            Vector3f away = new Vector3f(near[i]).add(near[j]).sub(from).sub(from);
            mesh.upright(new Vector3f[]{near[i], far[i], far[j], near[j]}, left, top, right, bottom, -1,
                    away); // twisted along it
        }
        mesh.upright(near, left, top, right, bottom, -1, new Vector3f(way).negate());
        mesh.upright(far, left, top, right, bottom, -1, way);
    }
}
