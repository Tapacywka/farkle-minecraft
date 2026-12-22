package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;

/**
 * The leather of the dice pouch: one round piece that is gathered into a bag or lies spread on the table. From the
 * middle to the hem it always keeps its length; the width that is too much for a gathered ring goes into pleats.
 * In blocks, with the middle of its bottom at the origin and the owner towards +z.
 */
final class Leather {
    static final float RADIUS = .47f;
    /** Dice lie on the lining this high above the board. */
    static final float THICK = .008f;
    /** Where the cord runs through the leather, from the middle. */
    static final float CORD = .365f;
    private static final int SIDES = 32;
    private static final float STEP = .01f;
    private static final float[] RINGS = {0, .07f, .13f, .15f, .17f, .195f, .22f, .25f, .28f, .315f, .35f, CORD, .39f, .43f, RADIUS};
    // Rows of the leather texture for the rings: the dark bottom, the side, the seam below the hem.
    private static final float[] ROWS = {31, 27, 24, 22.5f, 21, 18, 15.5f, 13, 11, 9, 8, 7, 3.5f, 2, 0};
    // Slope of the leather at a distance from the middle, in degrees: 0 lies flat, 90 stands, more leans inwards.
    private static final float[][] TIED = {{.12f, 0}, {.17f, 84}, {.20f, 88}, {.23f, 122}, {.26f, 156}, {.35f, 161}, {.367f, 92}, {.39f, 52}, {RADIUS, 47}};
    private static final float[][] SACK = {{.12f, 0}, {.17f, 78}, {.33f, 84}, {.37f, 80}, {RADIUS, 66}};
    private static final float[][] FLAT = {{.365f, 0}, {.40f, 27}, {.44f, 30}, {RADIUS, 9}};

    /** 0 = tied up, 1 = spread out. */
    final float open;
    private final Vector3f[][] grid = new Vector3f[RINGS.length][SIDES];
    private static Leather last;

    Leather(float open) {
        this.open = open;
        for (int j = 0; j < SIDES; j++) {
            float angle = j * 2 * (float) Math.PI / SIDES;
            float own = own(angle, open);
            float[][] line = profile(RINGS, own);
            for (int k = 0; k < RINGS.length; k++) grid[k][j] = point(RINGS[k], line[k], angle, own, j);
        }
    }

    /** Most of the time a pouch lies still, so its last shape is kept. */
    static Leather shaped(float open) {
        if (last == null || last.open != open) last = new Leather(open);
        return last;
    }

    private static float slope(float[][] profile, float s) {
        if (s <= profile[0][0]) return profile[0][1];
        for (int i = 1; i < profile.length; i++) {
            if (s <= profile[i][0]) {
                float u = (s - profile[i-1][0]) / (profile[i][0] - profile[i-1][0]);
                return profile[i-1][1] + u * (profile[i][1] - profile[i-1][1]);
            }
        }
        return profile[profile.length-1][1];
    }

    private static float ease(float t, float a, float b) {
        return PouchMotion.ease(t, a, b);
    }

    /** Distance from the middle and height of the points of the leather that are this far away along it, in order. */
    private static float[][] profile(float[] distances, float open) {
        float[][] line = new float[distances.length][];
        float mouth = ease(open, 0, .5f), r = 0, y = 0, at = 0;
        for (int i = 0; i < distances.length; i++) {
            while (at < distances[i] - 1e-5f) {
                float step = Math.min(STEP, distances[i] - at), mid = at + step / 2;
                // The hem falls first, the crease around the bottom flattens last.
                float later = .16f * (1 - mid / RADIUS);
                float fall = ease(open, .24f + later, .84f + later);
                float angle = slope(TIED, mid) * (1 - mouth) + slope(SACK, mid) * mouth;
                angle = (angle * (1 - fall) + slope(FLAT, mid) * fall) * (float) Math.PI / 180;
                r += step * (float) Math.cos(angle);
                y += step * (float) Math.sin(angle);
                at += step;
            }
            line[i] = new float[]{r, y};
        }
        return line;
    }

    // The side towards the hands gives way before the far one.
    private static float own(float angle, float open) {
        float near = .5f + .5f * (float) Math.sin(angle);
        return Math.min(1, open + .36f * open * (1 - open) * (near - .4f));
    }

    private static Vector3f point(float s, float angle, float open, int j) {
        float own = own(angle, open);
        return point(s, profile(new float[]{s}, own)[0], angle, own, j);
    }

    private static Vector3f point(float s, float[] at, float angle, float own, int j) {
        float slack = (float) Math.sqrt(Math.max(0, s * s - at[0] * at[0]));
        // Around the neck and at the hem there is no room for the whole width: the leather lies in more, finer folds there.
        float room = at[0] * (s < CORD - .03f ? .3f : .17f);
        float pleat = Math.min(room, (float) Math.PI / SIDES * slack) * (1 + .22f * (float) Math.sin(3 * angle + 1));
        float r = at[0] + ((j & 1) == 0 ? pleat : -pleat);
        // Used leather never lies perfectly round or level at the hem.
        float edge = Math.max(0, s - .36f) / (RADIUS - .36f);
        r += edge * (.007f * (float) Math.sin(3 * angle + .7f) + .005f * (float) Math.sin(7 * angle));
        float y = at[1] + edge * own * (.008f * (float) Math.sin(5 * angle + 2) + .006f * (float) Math.sin(2 * angle));
        return new Vector3f((float) Math.cos(angle) * r, Math.max(.005f, y), (float) Math.sin(angle) * r);
    }

    /** A point of the hem, for the hand that holds it. */
    static Vector3f hem(float angle, float open) {
        return point(.45f, angle, open, 0);
    }

    /** The middle line of the leather without its pleats, along +x. */
    static Vector3f ring(float s, float open) {
        float[] at = profile(new float[]{s}, open)[0];
        return new Vector3f(at[0], Math.max(.005f, at[1]), 0);
    }

    /** The middle of the cord at the front, where its ends come out. */
    static Vector3f knot(float open) {
        return point(CORD, (float) Math.PI / 2, open, 0);
    }

    private static void face(PoseStack.Pose pose, VertexConsumer out, int light, int color, Vector3f normal,
                             Vector3f[] p, float[] u, float[] v) {
        for (int i = 0; i < 4; i++) {
            out.addVertex(pose, p[i].x, p[i].y, p[i].z).setColor(color).setUv(u[i], v[i])
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, normal.x, normal.y, normal.z);
        }
    }

    private static Vector3f normal(Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
        Vector3f n = new Vector3f(c).sub(a).cross(new Vector3f(d).sub(b));
        return n.lengthSquared() < 1e-12f ? n.set(0, 1, 0) : n.normalize();
    }

    /** The outside. */
    void drawSkin(PoseStack.Pose pose, VertexConsumer out, int light) {
        for (int k = 1; k < RINGS.length - 1; k++) {
            for (int j = 0; j < SIDES; j++) {
                Vector3f a = grid[k][j], b = grid[k+1][j], c = grid[k+1][(j+1) % SIDES], d = grid[k][(j+1) % SIDES];
                float u = j / (float) SIDES, w = (j + 1) / (float) SIDES;
                float low = ROWS[k] / 32, high = ROWS[k+1] / 32;
                face(pose, out, light, -1, normal(a, b, c, d), new Vector3f[]{a, b, c, d},
                        new float[]{u, u, w, w}, new float[]{low, high, high, low});
            }
        }
    }

    /** The inside, whose picture shows the whole round piece from above. */
    void drawLining(PoseStack.Pose pose, VertexConsumer out, int light) {
        for (int k = 0; k < RINGS.length - 1; k++) {
            for (int j = 0; j < SIDES; j++) {
                int i = (j + 1) % SIDES;
                Vector3f[] p = {grid[k][j], grid[k][i], grid[k+1][i], grid[k+1][j]};
                float a = j * 2 * (float) Math.PI / SIDES, b = (j + 1) * 2 * (float) Math.PI / SIDES;
                float in = .5f * RINGS[k] / RADIUS, over = .5f * RINGS[k+1] / RADIUS;
                face(pose, out, light, -1, normal(p[0], p[1], p[2], p[3]), p,
                        new float[]{.5f + in * (float) Math.cos(a), .5f + in * (float) Math.cos(b),
                                .5f + over * (float) Math.cos(b), .5f + over * (float) Math.cos(a)},
                        new float[]{.5f + in * (float) Math.sin(a), .5f + in * (float) Math.sin(b),
                                .5f + over * (float) Math.sin(b), .5f + over * (float) Math.sin(a)});
            }
        }
    }

    /**
     * The cord, threaded in and out of the leather, with its two ends.
     *
     * @param pull where the ends are drawn to from the knot
     */
    void drawCord(PoseStack.Pose pose, VertexConsumer out, int light, Vector3f pull) {
        int ring = 11;
        for (int j = 0; j < SIDES; j++) {
            int i = (j + 1) % SIDES;
            Vector3f a = grid[ring][j], b = grid[ring][i];
            Vector3f up = normal(grid[ring-1][j], grid[ring-1][i], grid[ring+1][i], grid[ring+1][j]);
            strand(pose, out, light, new Vector3f(a).fma(-.007f, up), new Vector3f(b).fma(-.007f, up), .0085f);
            if ((j & 1) == 0) strand(pose, out, light, new Vector3f(a).fma(.004f, up), new Vector3f(b).fma(.004f, up), .0075f);
        }
        Vector3f knot = knot(open);
        float r = (float) Math.hypot(knot.x, knot.z);
        Vector3f at = new Vector3f(knot.x, knot.y, knot.z).mul((r + .014f) / r, 1, (r + .014f) / r);
        float loose = ease(open, .1f, .55f);
        if (loose >= 1) return;
        strand(pose, out, light, new Vector3f(at).add(-.02f, 0, 0), new Vector3f(at).add(.02f, 0, 0), .019f * (1 - .5f * loose));
        for (int side : new int[]{-1, 1}) {
            // A free end hangs down over the belly of the bag, unless it is being pulled.
            float length = (side < 0 ? .11f : .14f) * (1 - loose);
            Vector3f hang = new Vector3f(side * .026f, -.62f * length, .36f * length + .012f);
            Vector3f end = new Vector3f(side * .042f, -length, .3f * length + .03f);
            float drawn = Math.min(1, pull.length() / .05f);
            hang.lerp(new Vector3f(pull).mul(.5f).add(side * .008f, 0, 0), drawn).add(at);
            end.lerp(new Vector3f(pull).add(side * .012f, 0, 0), drawn).add(at);
            strand(pose, out, light, at, hang, .008f);
            strand(pose, out, light, hang, end, .008f);
            tip(pose, out, light, hang, end);
        }
    }

    // A square strand between two points.
    private static void strand(PoseStack.Pose pose, VertexConsumer out, int light, Vector3f a, Vector3f b, float half) {
        rod(pose, out, light, a, b, half, 0xffedce91, .13f, .18f);
    }

    private static void tip(PoseStack.Pose pose, VertexConsumer out, int light, Vector3f from, Vector3f end) {
        Vector3f way = new Vector3f(end).sub(from);
        if (way.lengthSquared() < 1e-6f) return;
        rod(pose, out, light, end, new Vector3f(end).fma(.022f, way.normalize()), .011f, 0xff885335, .13f, .18f);
    }

    private static void rod(PoseStack.Pose pose, VertexConsumer out, int light, Vector3f a, Vector3f b, float half,
                            int color, float top, float bottom) {
        Vector3f way = new Vector3f(b).sub(a);
        if (way.lengthSquared() < 1e-8f) return;
        way.normalize();
        Vector3f x = Math.abs(way.y) > .9f ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
        x.fma(-x.dot(way), way).normalize();
        Vector3f z = new Vector3f(way).cross(x);
        Vector3f[] c = new Vector3f[8];
        for (int i = 0; i < 4; i++) {
            Vector3f off = new Vector3f(x).mul(((i + 1) & 2) == 0 ? half : -half).fma((i & 2) == 0 ? half : -half, z);
            c[i] = new Vector3f(a).add(off);
            c[i+4] = new Vector3f(b).add(off);
        }
        float[] u = {0, .09f, .09f, 0}, v = {bottom, bottom, top, top};
        for (int i = 0; i < 4; i++) {
            int n = (i + 1) & 3;
            Vector3f[] side = {c[i], c[n], c[n+4], c[i+4]};
            Vector3f out1 = normal(side[0], side[1], side[2], side[3]);
            Vector3f middle = new Vector3f(c[i]).add(c[n]).sub(a).sub(a);
            if (out1.dot(middle) < 0) {
                out1.negate();
                side = new Vector3f[]{c[n], c[i], c[i+4], c[n+4]};
            }
            face(pose, out, light, color, out1, side, u, v);
        }
        Vector3f back = new Vector3f(way).negate();
        cap(pose, out, light, color, back, c[0], c[1], c[2], c[3], u, v);
        cap(pose, out, light, color, way, c[4], c[5], c[6], c[7], u, v);
    }

    private static void cap(PoseStack.Pose pose, VertexConsumer out, int light, int color, Vector3f outward,
                            Vector3f a, Vector3f b, Vector3f c, Vector3f d, float[] u, float[] v) {
        boolean same = normal(a, b, c, d).dot(outward) > 0;
        face(pose, out, light, color, outward, same ? new Vector3f[]{a, b, c, d} : new Vector3f[]{b, a, d, c}, u, v);
    }
}
