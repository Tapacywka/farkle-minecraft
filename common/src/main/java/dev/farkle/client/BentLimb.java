package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.farkle.client.LimbHalves.Corner;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** An arm or a leg of the game in two stiff halves with a hinge between them, so that no pixel of a skin is ever stretched. */
record BentLimb(int u, int v, int width, float extra, int height, int across) {
    BentLimb(int u, int v, int width, float extra, int height) {
        this(u, v, width, extra, height, 64);
    }

    /**
     * How a limb is bent, in the space of the model. Its own space has y down along it and z towards its back.
     *
     * @param start one pixel below its top
     * @param upper the turn of its upper half
     * @param outer the side of it that is the outer one of the bend, in its own space: along x or z
     * @param angle how far the lower half is turned away from that side, never below 0
     */
    record Bend(Vector3f start, Quaternionf upper, Vector3f outer, float angle) {
        /** From the start to the hinge, and from there to one pixel above the end. */
        static final float HALF = 5 / 16f;

        /**
         * @param along  the way of the upper half
         * @param facing where the outer side has to look, as far as the way along the limb allows
         */
        static Bend towards(Vector3f start, Vector3f along, Vector3f facing, Vector3f outer, float angle) {
            Vector3f y = new Vector3f(along).normalize(), side = new Vector3f(facing).fma(-y.dot(facing), y).normalize();
            Vector3f down = new Vector3f(0, 1, 0);
            Matrix3f there = new Matrix3f(side, y, new Vector3f(side).cross(y));
            Matrix3f here = new Matrix3f(outer, down, new Vector3f(outer).cross(down));
            return new Bend(start, there.mul(here.transpose()).getNormalizedRotation(new Quaternionf()), outer, angle);
        }

        /** The same limb on its way there from a straight one. */
        Bend from(Vector3f start, Quaternionf turn, float way) {
            return new Bend(new Vector3f(start).lerp(this.start, way), new Quaternionf(turn).slerp(upper, way), outer, angle
                    * way);
        }

        /** That of the hinge. */
        Vector3f axis() {
            return new Vector3f(outer).cross(0, 1, 0);
        }

        Quaternionf lower() {
            Vector3f axis = axis();
            return new Quaternionf(upper).rotateAxis(angle, axis.x, axis.y, axis.z);
        }

        Vector3f joint() {
            return new Vector3f(0, HALF, 0).rotate(upper).add(start);
        }

        Vector3f end() {
            return new Vector3f(0, HALF, 0).rotate(lower()).add(joint());
        }
    }

    void draw(Bend bend, boolean mirror, PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int color) {
        for (List<Corner> face : faces(mirror, light, overlay, color)) {
            LimbHalves.bend(face, bend, extra == 0, (corner, above) -> out.addVertex(pose, corner.at()).setColor(corner.color())
                    .setUv(corner.u(), corner.v()).setUv1(corner.u1(), corner.v1()).setUv2(corner.u2(), corner.v2())
                    .setNormal(pose, corner.normal().x, corner.normal().y, corner.normal().z));
        }
    }

    // Those of a straight limb of the game, seen from its start.
    List<List<Corner>> faces(boolean mirror, int light, int overlay, int color) {
        float x = (width * .5f + extra) / 16 * (mirror ? -1 : 1), z = (2 + extra) / 16, top = -(1 + extra) / 16,
                end = (11 + extra) / 16;
        Vector3f[] p = {new Vector3f(-x, top, -z), new Vector3f(-x, top, z), new Vector3f(x, top, z), new Vector3f(x, top, -z),
                new Vector3f(-x, end, -z), new Vector3f(-x, end, z), new Vector3f(x, end, z), new Vector3f(x, end, -z) };
        // The corners of a face, then the left, upper, right and lower edge of its place on the texture.
        int[][] faces = {{2, 1, 0, 3, 4, 0, 4 + width, 4}, {7, 4, 5, 6, 4 + width, 4, 4 + 2 * width, 0},
                {0, 1, 5, 4, 0, 4, 4, 16}, {3, 0, 4, 7, 4, 4, 4 + width, 16},
                {2, 3, 7, 6, 4 + width, 4, 8 + width, 16}, {1, 2, 6, 5, 8 + width, 4, 8 + 2 * width, 16}};
        List<List<Corner>> out = new ArrayList<>(6);
        for (int[] f : faces) {
            Vector3f a = p[f[0]], b = p[f[1]], c = p[f[2]];
            Vector3f normal = new Vector3f(c).sub(a).cross(new Vector3f(p[f[3]]).sub(b)).normalize(mirror ? -1 : 1);
            List<Corner> face = new ArrayList<>(4);
            for (int i = 0; i < 4; i++) {
                int k = mirror ? 3 - i : i;
                float right = k == 0 || k == 3 ? f[6] : f[4], down = k < 2 ? f[5] : f[7];
                face.add(new Corner(p[f[k]], normal, color, (u + right) / across, (v + down) / height,
                        overlay & 0xFFFF, overlay >> 16, light & 0xFFFF, light >> 16));
            }
            out.add(face);
        }
        return out;
    }
}
