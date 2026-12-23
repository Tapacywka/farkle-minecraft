package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/** The dice pouch: of the same leather as the cup and with as many sides, a round belly and a neck with a cord. In blocks, its bottom at the origin. */
final class Sack {
    private static final int SIDES = TableMeshes.CUP_SIDES;
    // From the bottom to the hem: how far out, how high; and the row of the texture there.
    private static final float[][] TIED = {{.082f, 0}, {.132f, .034f}, {.150f, .095f}, {.128f, .160f}, {.050f, .205f}, {.088f, .262f}};
    private static final float[][] LOOSE = {{.082f, 0}, {.130f, .034f}, {.146f, .095f}, {.143f, .162f}, {.122f, .212f}, {.136f, .262f}};
    private static final float[][] EMPTY = {{.070f, 0}, {.112f, .030f}, {.122f, .100f}, {.120f, .170f}, {.108f, .222f}, {.126f, .275f}};
    private static final float[] ROWS = {24, 20, 14, 8, 4, 0};
    private static final int NECK = 4, HEM = 5;
    private final Vector3f[][] out = new Vector3f[ROWS.length][SIDES], in = new Vector3f[ROWS.length][SIDES];
    private final float loose, empty;
    private static Sack last;

    /** @param loose 0 = tied, 1 = the mouth is open  @param empty how limp it hangs, 0..1 */
    Sack(float loose, float empty) {
        this.loose = loose;
        this.empty = empty;
        for (int k = 0; k < ROWS.length; k++) {
            float r = Mth.lerp(empty, Mth.lerp(loose, TIED[k][0], LOOSE[k][0]), EMPTY[k][0]), y = Mth.lerp(empty, Mth.lerp(loose, TIED[k][1], LOOSE[k][1]), EMPTY[k][1]);
            for (int i = 0; i < SIDES; i++) {
                // The gathered hem stands in folds, the open one is a little uneven.
                float fold = k == HEM ? Mth.lerp(loose, (i & 1) == 0 ? .82f : 1.12f, (i & 1) == 0 ? .97f : 1.03f) : 1;
                float drop = k == HEM ? (i & 1) == 0 ? -.012f : .004f : 0;
                out[k][i] = TableMeshes.rim(i, r * fold, y + drop);
                in[k][i] = TableMeshes.rim(i, Math.max(.01f, r * fold - .008f), Math.max(.008f, y + drop));
            }
        }
    }

    /** Most of the time a pouch keeps its shape, so the last one is kept. */
    static Sack shaped(float loose, float empty) {
        if (last == null || last.loose != loose || last.empty != empty) last = new Sack(loose, empty);
        return last;
    }

    /** How far out the leather is at this height, or less than nothing above the hem and under the bottom. */
    static float wide(float y, float loose, float empty) {
        for (int k = 0; k < HEM; k++) {
            float low = Mth.lerp(empty, Mth.lerp(loose, TIED[k][1], LOOSE[k][1]), EMPTY[k][1]), high = Mth.lerp(empty, Mth.lerp(loose, TIED[k + 1][1], LOOSE[k + 1][1]), EMPTY[k + 1][1]);
            if (y < low || y > high) continue;
            return Mth.lerp((y - low) / (high - low), Mth.lerp(empty, Mth.lerp(loose, TIED[k][0], LOOSE[k][0]), EMPTY[k][0]), Mth.lerp(empty, Mth.lerp(loose, TIED[k + 1][0], LOOSE[k + 1][0]), EMPTY[k + 1][0]));
        }
        return -1;
    }

    /** How far out the cord runs around the neck, and how high. */
    static float[] neck(float loose, float empty) {
        return new float[]{Mth.lerp(empty, Mth.lerp(loose, TIED[NECK][0], LOOSE[NECK][0]), EMPTY[NECK][0]), Mth.lerp(empty, Mth.lerp(loose, TIED[NECK][1], LOOSE[NECK][1]), EMPTY[NECK][1])};
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer vc, int light, int overlay, Vector3f[] p, float[] u, float[] v, int color, Vector3f outward) {
        Vector3f n = new Vector3f(p[2]).sub(p[0]).cross(new Vector3f(p[3]).sub(p[1]));
        if (n.lengthSquared() < 1e-12f) return;
        boolean turn = n.normalize().dot(outward) < 0;
        if (turn) n.negate();
        for (int i = 0; i < 4; i++) {
            int k = turn ? 3 - i : i;
            vc.addVertex(pose, p[k].x, p[k].y, p[k].z).setColor(color).setUv(u[k] / 64, v[k] / 64).setOverlay(overlay).setLight(light).setNormal(pose, n.x, n.y, n.z);
        }
    }

    void draw(PoseStack.Pose pose, VertexConsumer vc, int light, int overlay) {
        for (int i = 0; i < SIDES; i++) {
            int j = (i + 1) % SIDES;
            float a = i / 2 * 14 + i % 2 * 6, b = a + (i % 2 == 0 ? 6 : 8);
            for (int k = 0; k < HEM; k++) {
                Vector3f side = new Vector3f(out[k][i]).add(out[k][j]).add(out[k + 1][i]).add(out[k + 1][j]).mul(1, 0, 1);
                quad(pose, vc, light, overlay, new Vector3f[]{out[k][i], out[k][j], out[k + 1][j], out[k + 1][i]}, new float[]{a, b, b, a}, new float[]{ROWS[k], ROWS[k], ROWS[k + 1], ROWS[k + 1]}, -1, side);
                int shade = Math.round(255 * (.42f + .11f * k));
                quad(pose, vc, light, overlay, new Vector3f[]{in[k][i], in[k][j], in[k + 1][j], in[k + 1][i]}, new float[]{a, b, b, a}, new float[]{32 + ROWS[k], 32 + ROWS[k], 32 + ROWS[k + 1], 32 + ROWS[k + 1]},
                        FastColor.ARGB32.color(255, shade, shade, shade), new Vector3f(side).negate());
            }
            quad(pose, vc, light, overlay, new Vector3f[]{out[HEM][i], out[HEM][j], in[HEM][j], in[HEM][i]}, new float[]{a, b, b, a}, new float[]{0, 0, 1, 1}, -1, new Vector3f(0, 1, 0));
            Vector3f low = new Vector3f(), floor = new Vector3f(0, .008f, 0);
            quad(pose, vc, light, overlay, new Vector3f[]{out[0][i], out[0][j], low, low}, new float[]{a, b, b, a}, new float[]{24, 24, 27, 27}, -1, new Vector3f(0, -1, 0));
            quad(pose, vc, light, overlay, new Vector3f[]{in[0][i], in[0][j], floor, floor}, new float[]{a, b, b, a}, new float[]{56, 56, 59, 59}, 0xff6a6a6a, new Vector3f(0, 1, 0));
        }
        // The cord with its knot and two ends.
        float[] neck = neck(loose, empty);
        float r = neck[0] + .007f, y = neck[1];
        for (int i = 0; i < SIDES; i++) strand(pose, vc, light, overlay, TableMeshes.rim(i, r, y), TableMeshes.rim(i + 1, r, y), .0085f);
        Vector3f knot = new Vector3f(0, y, r + .006f);
        strand(pose, vc, light, overlay, new Vector3f(knot).add(-.014f, 0, 0), new Vector3f(knot).add(.014f, 0, 0), .014f);
        for (int side : new int[]{-1, 1}) {
            Vector3f bend = new Vector3f(knot).add(side * .024f, -.030f, .040f + .02f * (1 - loose)), end = new Vector3f(knot).add(side * .036f, side < 0 ? -.085f : -.110f, .062f + .035f * (1 - loose));
            strand(pose, vc, light, overlay, knot, bend, .0065f);
            strand(pose, vc, light, overlay, bend, end, .0065f);
            strand(pose, vc, light, overlay, end, new Vector3f(end).add(side * .002f, -.014f, .002f), .0105f);
        }
    }

    private static void strand(PoseStack.Pose pose, VertexConsumer vc, int light, int overlay, Vector3f a, Vector3f b, float half) {
        Vector3f way = new Vector3f(b).sub(a).normalize();
        Vector3f x = Math.abs(way.y) > .9f ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
        x.fma(-x.dot(way), way).normalize();
        Vector3f z = new Vector3f(way).cross(x), from = new Vector3f(a).fma(-half * .7f, way), to = new Vector3f(b).fma(half * .7f, way);
        var c = new Vector3f[8];
        for (int i = 0; i < 4; i++) {
            Vector3f off = new Vector3f(x).mul(((i + 1) & 2) == 0 ? half : -half).fma((i & 2) == 0 ? half : -half, z);
            c[i] = new Vector3f(from).add(off);
            c[i + 4] = new Vector3f(to).add(off);
        }
        float[] u = {57, 57, 63, 63}, v = {1, 4, 4, 1};
        for (int i = 0; i < 4; i++) {
            int n = (i + 1) & 3;
            quad(pose, vc, light, overlay, new Vector3f[]{c[i], c[n], c[n + 4], c[i + 4]}, u, v, -1, new Vector3f(c[i]).add(c[n]).sub(from).sub(from));
        }
        quad(pose, vc, light, overlay, new Vector3f[]{c[0], c[1], c[2], c[3]}, u, v, -1, new Vector3f(way).negate());
        quad(pose, vc, light, overlay, new Vector3f[]{c[4], c[5], c[6], c[7]}, u, v, -1, way);
    }
}
