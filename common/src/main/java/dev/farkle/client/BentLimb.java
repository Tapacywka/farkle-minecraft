package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** One continuous vanilla limb strip. The two halves share all four joint vertices. */
record BentLimb(int u, int v, int width, float extra, int height, int across) {
    BentLimb(int u, int v, int width, float extra, int height) {
        this(u, v, width, extra, height, 64);
    }

    // Coordinates in model space, after converting the player's table-space axes.
    record Bend(Vector3f start, Vector3f joint, Vector3f end,
                Quaternionf upper, Quaternionf middle, Quaternionf lower) {
        static Bend between(Vector3f pivot, Vector3f a, Vector3f b) {
            Quaternionf upper = new Quaternionf().rotationTo(0, 1, 0, a.x, a.y, a.z);
            // The first frame is carried across the bend.
            Quaternionf lower = new Quaternionf().rotationTo(a, b).mul(upper);
            return new Bend(pivot, new Vector3f(pivot).fma(5 / 16f, a),
                    new Vector3f(pivot).fma(5 / 16f, a).fma(5 / 16f, b),
                    upper, new Quaternionf(upper).slerp(lower, .5f), lower);
        }
    }

    private Vector3f[] ring(Vector3f at, Quaternionf rotation, float y, boolean mirror) {
        float x = (width * .5f + extra) / 16 * (mirror ? -1 : 1);
        float z = (2 + extra) / 16;
        Vector3f[] corners = {new Vector3f(-x, y, -z), new Vector3f(-x, y, z),
                new Vector3f(x, y, z), new Vector3f(x, y, -z) };
        for (var corner : corners) corner.rotate(rotation).add(at);
        return corners;
    }

    void draw(Bend bend, boolean mirror, PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int color) {
        Vector3f[] top = ring(bend.start, bend.upper, -(1 + extra) / 16, mirror);
        Vector3f[] mid = ring(bend.joint, bend.middle, 0, mirror);
        Vector3f[] bottom = ring(bend.end, bend.lower, (1 + extra) / 16, mirror);
        var mesh = new Surface(pose, out, light, overlay, color, mirror, height, across);
        mesh.quad(top[2], top[1], top[0], top[3], u + 4, v, u + 4 + width, v + 4);
        mesh.quad(bottom[3], bottom[0], bottom[1], bottom[2], u + 4 + width, v + 4, u + 4 + 2 * width, v);
        // West, north, east, south in the order of the unfolded Minecraft texture.
        int x = u;
        for (int i = 0; i < 4; i++) {
            int a = (4 - i) % 4, b = (a + 1) % 4;
            int next = x + (i % 2 == 0 ? 4 : width);
            mesh.quad(top[a], top[b], mid[b], mid[a], x, v + 4, next, v + 10);
            mesh.quad(mid[a], mid[b], bottom[b], bottom[a], x, v + 10, next, v + 16);
            x = next;
        }
    }

    private record Surface(PoseStack.Pose pose, VertexConsumer out, int light, int overlay,
                           int color, boolean mirror, int height, int across) {
        void quad(Vector3f a, Vector3f b, Vector3f c, Vector3f d, int u, int v, int right, int bottom) {
            Vector3f n = new Vector3f(c).sub(a).cross(new Vector3f(d).sub(b)).normalize();
            if (mirror) {
                n.negate();
                point(d, right, bottom, n); point(c, u, bottom, n); point(b, u, v, n); point(a, right, v, n);
            } else {
                point(a, right, v, n); point(b, u, v, n); point(c, u, bottom, n); point(d, right, bottom, n);
            }
        }

        void point(Vector3f p, int x, int y, Vector3f normal) {
            out.addVertex(pose, p).setColor(color).setUv(x / (float) across, y / (float) height)
                    .setOverlay(overlay).setLight(light).setNormal(pose, normal.x, normal.y, normal.z);
        }
    }
}
