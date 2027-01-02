package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.farkle.client.LimbHalves.Corner;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Bends whatever is worn on arms and legs together with them. The limbs of the model are put far away, each to a place of its
 * own; whatever is drawn there afterwards belongs to that limb, is cut in two stiff halves like it and brought back.
 */
public abstract class WornLimbs {
    /** In pixels. Nothing else on a player is that far from them. */
    private static final float FAR = 2048;

    private final Portrait portrait;
    private final Matrix4f model, back;
    private final SeatedModel.Limbs limbs;

    /** @param pose that of the player's model */
    WornLimbs(PoseStack.Pose pose, Portrait portrait, SeatedModel.Limbs limbs) {
        this.portrait = portrait;
        this.limbs = limbs;
        model = new Matrix4f(pose.pose());
        back = new Matrix4f(model).invert();
    }

    WornLimbs(WornLimbs same) {
        portrait = same.portrait;
        limbs = same.limbs;
        model = same.model;
        back = same.back;
    }

    // In the order of the bends: right arm, left arm, right leg, left leg.
    private static Vector3f place(int limb) {
        float way = limb % 2 == 0 ? FAR : -FAR;
        return limb < 2 ? new Vector3f(way, 0, 0) : new Vector3f(0, 0, way);
    }

    static boolean marked(HumanoidModel<?> model) {
        return model.rightArm.x == FAR;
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

    private static float middle(boolean slim) {
        return slim ? .5f / 16 : 1 / 16f;
    }

    // The limb that something at this place of the model belongs to, or -1.
    private static int limb(Vector3f at) {
        float far = FAR / 32;
        return at.x > far ? 0 : at.x < -far ? 1 : at.z > far ? 2 : at.z < -far ? 3 : -1;
    }

    // Where a limb starts there. The middle of an arm is beside its pivot, and all bends start one pixel below the top.
    private static Vector3f start(int limb, float middle) {
        return place(limb).div(16).add(limb < 2 ? limb == 0 ? -middle : middle : 0, limb < 2 ? -1 / 16f : 1 / 16f, 0);
    }

    /** What is drawn into this is bent and then drawn into that. */
    VertexConsumer bend(VertexConsumer out) {
        return new Sleeves(out, model, back, limbs.bends(), middle(limbs.slim()));
    }

    /** The same for a whole model. One made of anything but quads stays as it is. */
    <S> Model<? super S> bend(Model<? super S> worn, S state, RenderType type) {
        return Game.quads(type) ? BentModel.worn(worn, state, portrait, this) : worn;
    }

    SubmitNodeCollector.CustomGeometryRenderer bend(SubmitNodeCollector.CustomGeometryRenderer worn, RenderType type) {
        return Game.quads(type) ? (pose, out) -> worn.render(pose, bend(out)) : worn;
    }

    /** Whether something begins on a limb. Then it is stiff itself: a thing in the hand. */
    boolean holds(PoseStack pose) {
        return limb(origin(pose)) >= 0;
    }

    private Vector3f origin(PoseStack pose) {
        return back.transformPosition(pose.last().pose().getTranslation(new Vector3f()));
    }

    /** Takes it along with the lower half of that limb. */
    PoseStack held(PoseStack pose) {
        int limb = limb(origin(pose));
        if (limb < 0) return pose;
        BentLimb.Bend bend = limbs.bends()[limb];
        Matrix4f way = new Matrix4f(model).translate(bend.joint()).rotate(new Quaternionf(bend.lower()))
                .translate(0, -BentLimb.Bend.HALF, 0).translate(start(limb, middle(limbs.slim())).negate()).mul(back);
        PoseStack held = new PoseStack();
        held.last().set(pose.last());
        held.last().mulPose(new Matrix4f(pose.last().pose()).invert().mul(way).mul(pose.last().pose()));
        return held;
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
        public VertexConsumer setColor(int color) {
            this.color = color;
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }

        /** Only things that break have it, and nobody breaks what somebody wears. */
        public VertexConsumer setUv3(float u, float v) {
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
            int limb = limb(back.transformPosition(face.getFirst().at(), new Vector3f()));
            if (limb < 0) {
                face.forEach(c -> emit(c, c.at(), c.normal()));
                return;
            }
            Vector3f start = start(limb, middle);
            List<Corner> local = face.stream().map(c -> new Corner(back.transformPosition(c.at(), new Vector3f()).sub(start),
                    back.transformDirection(c.normal(), new Vector3f()).normalize(), c.color(), c.u(), c.v(), c.u1(), c.v1(),
                    c.u2(), c.v2())).toList();
            LimbHalves.bend(local, bends[limb], false, (c, at, normal, above) -> emit(c, model.transformPosition(at),
                    model.transformDirection(normal).normalize()));
        }

        private void emit(Corner c, Vector3f at, Vector3f normal) {
            out.addVertex(at.x, at.y, at.z).setColor(c.color()).setUv(c.u(), c.v()).setUv1(c.u1(), c.v1())
                    .setUv2(c.u2(), c.v2()).setNormal(normal.x, normal.y, normal.z);
        }
    }
}
