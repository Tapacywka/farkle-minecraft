package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Bends whatever is worn on arms and legs together with them. Armour of any kind takes the places of its parts from
 * the player's model, which knows nothing about elbows and knees. So the limbs of the model are put far away, each to
 * a place of its own; whatever is drawn there afterwards belongs to that limb, is cut at the joint and brought back.
 */
public final class WornLimbs {
    /** In pixels. Nothing else on a player is that far from them. */
    private static final float FAR = 2048;
    /** Along a limb, from the start of its bend to the joint. */
    private static final float HALF = 5 / 16f;

    private WornLimbs() {
    }

    // In the order of the bends: right arm, left arm, right leg, left leg.
    private static Vector3f place(int limb) {
        float way = limb % 2 == 0 ? FAR : -FAR;
        return limb < 2 ? new Vector3f(way, 0, 0) : new Vector3f(0, 0, way);
    }

    static void mark(HumanoidModel<?> model) {
        ModelPart[] limbs = {model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
        for (int i = 0; i < limbs.length; i++) {
            Vector3f at = place(i);
            limbs[i].setPos(at.x, at.y, at.z);
            limbs[i].setRotation(0, 0, 0);
            limbs[i].xScale = limbs[i].yScale = limbs[i].zScale = 1;
        }
    }

    /** @param pose that of the player's model */
    public static MultiBufferSource bend(MultiBufferSource buffers, PoseStack.Pose pose, PlayerReach.Stance stance) {
        BentLimb.Bend[] bends = PlayerReach.bends(stance);
        float middle = PlayerReach.slim(stance) ? .5f / 16 : 1 / 16f;
        Matrix4f model = new Matrix4f(pose.pose()), back = new Matrix4f(model).invert();
        return type -> {
            VertexConsumer out = buffers.getBuffer(type);
            return type.mode() == VertexFormat.Mode.QUADS ? new Sleeves(out, model, back, bends, middle) : out;
        };
    }

    /** A corner in the space of the model, or of the limb it belongs to: down along it from the start of its bend. */
    private record Corner(Vector3f at, Vector3f normal, int color, float u, float v, int u1, int v1, int u2, int v2) {
        Corner towards(Corner o, float t) {
            return new Corner(new Vector3f(at).lerp(o.at, t), new Vector3f(normal).lerp(o.normal, t), color,
                    u + (o.u - u) * t, v + (o.v - v) * t, u1, v1, u2, v2);
        }
    }

    static final class Sleeves implements VertexConsumer {
        private final VertexConsumer out;
        private final Matrix4f model, back;
        private final BentLimb.Bend[] bends;
        private final float middle;
        private final List<Corner> quad = new ArrayList<>(4);
        private float x, y, z, u, v;
        private int color = -1, u1, v1 = 10, u2, v2;

        Sleeves(VertexConsumer out, Matrix4f model, Matrix4f back, BentLimb.Bend[] bends, float middle) {
            this.out = out;
            this.model = model;
            this.back = back;
            this.bends = bends;
            this.middle = middle;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            this.x = x;
            this.y = y;
            this.z = z;
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            color = alpha << 24 | red << 16 | green << 8 | blue;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            this.u = u;
            this.v = v;
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            u1 = u;
            v1 = v;
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            u2 = u;
            v2 = v;
            return this;
        }

        /** Always the last thing that is said about a corner. */
        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            quad.add(new Corner(new Vector3f(this.x, this.y, this.z), new Vector3f(x, y, z), color, u, v, u1, v1, u2, v2));
            if (quad.size() == 4) {
                draw(List.copyOf(quad));
                quad.clear();
            }
            return this;
        }

        private void draw(List<Corner> face) {
            Vector3f near = back.transformPosition(face.getFirst().at, new Vector3f());
            float far = FAR / 32;
            int limb = near.x > far ? 0 : near.x < -far ? 1 : near.z > far ? 2 : near.z < -far ? 3 : -1;
            if (limb < 0) {
                face.forEach(this::emit);
                return;
            }
            // The middle of an arm is beside its pivot, and all bends start one pixel below the top.
            Vector3f start = place(limb).div(16).add(limb < 2 ? limb == 0 ? -middle : middle : 0, limb < 2 ? -1 / 16f : 1 / 16f, 0);
            List<Corner> local = face.stream().map(c -> new Corner(back.transformPosition(c.at, new Vector3f()).sub(start),
                    back.transformDirection(c.normal, new Vector3f()).normalize(), c.color, c.u, c.v, c.u1, c.v1, c.u2, c.v2)).toList();
            half(local, bends[limb], true);
            half(local, bends[limb], false);
        }

        // The part of a face on one side of the joint, as quads.
        private void half(List<Corner> face, BentLimb.Bend bend, boolean upper) {
            List<Corner> cut = new ArrayList<>(6);
            for (int i = 0; i < face.size(); i++) {
                Corner a = face.get(i), b = face.get((i + 1) % face.size());
                float from = (upper ? HALF - a.at.y : a.at.y - HALF), to = (upper ? HALF - b.at.y : b.at.y - HALF);
                if (from >= 0) cut.add(a);
                if (from > 1e-5f && to < -1e-5f || from < -1e-5f && to > 1e-5f) cut.add(a.towards(b, from / (from - to)));
            }
            if (cut.size() < 3 || cut.stream().allMatch(c -> Math.abs(c.at.y - HALF) < 1e-5f) && !upper) return;
            for (int i = 1; i + 1 < cut.size(); i += 2) {
                Corner[] four = {cut.getFirst(), cut.get(i), cut.get(i + 1), cut.get(Math.min(i + 2, cut.size() - 1))};
                for (Corner c : four) emit(worn(c, bend, upper));
            }
        }

        private Corner worn(Corner c, BentLimb.Bend bend, boolean upper) {
            boolean joint = Math.abs(c.at.y - HALF) < 1e-5f;
            Quaternionf turn = upper ? bend.upper() : bend.lower();
            Vector3f p = new Vector3f(c.at.x, joint ? 0 : upper ? c.at.y : c.at.y - HALF, c.at.z)
                    .rotate(joint ? bend.middle() : turn).add(joint || !upper ? bend.joint() : bend.start());
            return new Corner(model.transformPosition(p), model.transformDirection(new Vector3f(c.normal).rotate(turn)).normalize(),
                    c.color, c.u, c.v, c.u1, c.v1, c.u2, c.v2);
        }

        private void emit(Corner c) {
            out.addVertex(c.at.x, c.at.y, c.at.z).setColor(c.color).setUv(c.u, c.v).setUv1(c.u1, c.v1).setUv2(c.u2, c.v2)
                    .setNormal(c.normal.x, c.normal.y, c.normal.z);
        }
    }
}
