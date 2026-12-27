package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.farkle.FarkleMod;
import dev.farkle.game.DieKind;
import dev.farkle.game.PouchKind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Draws the things one plays with: dice, cups, pouches, the stool and the viewer's own arms. */
public final class Props {
    private static final ResourceLocation SHADOW = FarkleMod.id("textures/entity/contact.png"),
            FEET = ResourceLocation.withDefaultNamespace("textures/misc/shadow.png");
    /** The height of the seat of a stool, and how much of its cube that is. */
    static final float SEAT = 9 / 16f, STOOL = SEAT * 16 / 19;
    /** How far the peg on its side stands out. */
    private static final float PEG = 5 * STOOL / 16;

    private Props() {
    }

    /** A model that is this much larger than it is made, with this point of its cube at the origin of the pose. */
    private static void draw(ResourceLocation model, float scale, float height, PoseStack pose, MultiBufferSource buffers,
            int light) {
        pose.pushPose();
        pose.scale(scale, scale, scale);
        pose.translate(-.5f, -height, -.5f);
        TableModels.draw(model, pose, buffers, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    /** A die of one block, or as large as the pose makes it. */
    static void die(DieKind kind, PoseStack pose, MultiBufferSource buffers, int light) {
        draw(TableModels.die(kind), 1, .5f, pose, buffers, light);
    }

    /** A die with this edge, at a place relative to the pose. */
    static void die(DieKind kind, Vec3 at, Quaternionf turn, float size, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(turn);
        pose.scale(size, size, size);
        die(kind, pose, buffers, light);
        pose.popPose();
    }

    /**
     * The pouch as large as on the table, its bottom at the origin of the pose.
     *
     * @param loose 0 = tied, 1 = its mouth is open
     */
    static void pouch(PouchKind make, float loose, PoseStack pose, MultiBufferSource buffers, int light) {
        var set = TableModels.SETS.get(make);
        draw(loose < .25f ? set.tied() : loose < .75f ? set.loose() : set.open(), PouchMotion.HEM, 0, pose, buffers, light);
    }

    /** The pouch as somebody holds it who looks into it, around the origin of the pose. */
    static void heldPouch(PouchKind make, float loose, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.translate(0, -PouchGrip.DEEP, 0);
        pose.scale(PouchGrip.LARGE, PouchGrip.LARGE, PouchGrip.LARGE);
        pouch(make, loose, pose, buffers, light);
        pose.popPose();
    }

    /** A cup at this side of the table with the first of these dice in it. */
    static void cup(PouchKind make, TableSide side, Matrix4f cup, @Nullable PackedDie[] dice, int count, PoseStack pose,
            MultiBufferSource buffers, int light) {
        shadow(pose, buffers, side.at(cup.getTranslation(new Vector3f())), CupThrow.CUP_W * cup.getScale(new Vector3f()).x, light,
                side.surface());
        pose.pushPose();
        side.enter(pose);
        pose.mulPose(cup);
        cup(make, dice, count, pose, buffers, light);
        pose.popPose();
    }

    /** A cup in its place on the board, with this part of its size. */
    static void standingCup(PouchKind make, TableSide side, @Nullable PackedDie[] dice, float size, PoseStack pose,
            MultiBufferSource buffers, int light) {
        if (size <= 0) return;
        Matrix4f cup = CupCycle.parked().translate(0, (size - 1) * CupThrow.CUP_H / 2, 0).scale(size);
        cup(make, side, cup, dice, dice == null ? 0 : dice.length, pose, buffers, light);
    }

    /** The same with the middle of the cup at the origin of the pose, and without a shadow. */
    static void cup(PouchKind make, @Nullable PackedDie[] dice, int count, PoseStack pose, MultiBufferSource buffers, int light) {
        for (int i = 0; i < count; i++) {
            Vec3 rest = new Vec3(CupLoad.rest(i, dice.length));
            die(dice[i].kind(), rest, dice[i].rotation(), Board.DIE, pose, buffers, light);
        }
        cup(make, pose, buffers, light);
    }

    static void cup(PouchKind make, PoseStack pose, MultiBufferSource buffers, int light) {
        draw(TableModels.SETS.get(make).cup(), CupThrow.CUP_H, .5f, pose, buffers, light);
    }

    /** The stool of a player at a table, whose place on the floor is the origin of the pose. The table is towards -z. */
    static void stool(PoseStack pose, MultiBufferSource buffers, int light) {
        draw(TableModels.STOOL, STOOL, 0, pose, buffers, light);
    }

    /** What a pouch with its cord at this place hangs on, from where the stool is drawn. */
    static void peg(Vector3f pouch, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.translate(-STOOL / 2 - PEG / 2, pouch.y + .72f * PouchMotion.SMALL * PouchMotion.HEM + 1, pouch.z - PlayerReach.STOOL);
        draw(TableModels.PEG, STOOL, .5f, pose, buffers, light);
        pose.popPose();
    }

    /** The same in the table space of the viewer. */
    static void arms(TableSide side, @Nullable Matrix4f left, @Nullable Matrix4f right, PoseStack pose, MultiBufferSource buffers,
            int light) {
        pose.pushPose();
        side.enter(pose);
        arms(left, right, pose, buffers, light);
        pose.popPose();
    }

    /** The viewer's own arms, each unless it is null. */
    static void arms(@Nullable Matrix4f left, @Nullable Matrix4f right, PoseStack pose, MultiBufferSource buffers, int light) {
        if (left == null && right == null) return;
        AbstractClientPlayer player = Minecraft.getInstance().player;
        var renderer = (PlayerRenderer) Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player);
        boolean slim = player.getSkin().model() == PlayerSkin.Model.SLIM;
        if (left != null) {
            pose.pushPose();
            pose.mulPose(slim ? CupThrow.fitSlim(left, true) : left);
            renderer.renderLeftHand(pose, buffers, light, player);
            pose.popPose();
        }
        if (right != null) {
            pose.pushPose();
            pose.mulPose(slim ? CupThrow.fitSlim(right, false) : right);
            renderer.renderRightHand(pose, buffers, light, player);
            pose.popPose();
        }
    }

    /** The shadow the game gives to people, around the origin of the pose. */
    static void footShadow(PoseStack pose, MultiBufferSource buffers, float radius, float alpha) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityShadow(FEET));
        for (int i = 0; i < 4; i++) {
            int u = i / 2, v = (i ^ u) & 1;
            out.addVertex(pose.last(), (2 * u - 1) * radius, .012f, (2 * v - 1) * radius).setColor(1, 1, 1, alpha).setUv(u, v)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(), 0, 1, 0);
        }
    }

    /** A soft dark spot on the board below something. The higher that is, the larger and fainter. */
    static void shadow(PoseStack pose, MultiBufferSource buffers, Vec3 at, float size, int light, float floor) {
        float height = Math.max(0, (float) at.y - floor - size / 2);
        int alpha = Math.round(245 * Math.max(0, 1 - height * 2.4f));
        if (alpha == 0) return;
        float r = size * .96f + height * .12f;
        // This type writes no depth: shadows in one plane blend.
        VertexConsumer out = buffers.getBuffer(RenderType.entityShadow(SHADOW));
        for (int i = 0; i < 4; i++) {
            int u = i / 2, v = (i ^ u) & 1;
            out.addVertex(pose.last(), (float) at.x + (2 * u - 1) * r, floor + .002f, (float) at.z + (2 * v - 1) * r)
                    .setColor(0, 0, 0, alpha).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light).setNormal(pose.last(), 0, 1, 0);
        }
    }
}
