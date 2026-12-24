package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.farkle.FarkleMod;
import dev.farkle.game.DieKind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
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

import java.util.EnumMap;
import java.util.Map;

/** Draws the things one plays with: dice, cups, pouches, the stool and the viewer's own arms. */
public final class Props {
    private static final ResourceLocation SHADOW = texture("entity/contact"), STOOL = texture("entity/stool"),
            CUP = texture("entity/cup"), POUCH = texture("entity/pouch");
    private static final Map<DieKind, ResourceLocation> DICE = new EnumMap<>(DieKind.class);

    static {
        for (DieKind kind : DieKind.values()) DICE.put(kind, texture("entity/" + kind.id()));
    }

    private Props() {
    }

    private static void draw(Mesh mesh, ResourceLocation texture, PoseStack pose, MultiBufferSource buffers, int light,
            int overlay) {
        mesh.draw(pose.last(), buffers.getBuffer(RenderType.entityCutout(texture)), light, overlay);
    }

    private static ResourceLocation texture(String path) {
        return FarkleMod.id("textures/" + path + ".png");
    }

    static ResourceLocation dieTexture(DieKind kind) {
        return DICE.get(kind);
    }

    /** A die of one block, or as large as the pose makes it. */
    public static void die(DieKind kind, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        draw(TableMeshes.DIE, dieTexture(kind), pose, buffers, light, overlay);
    }

    static void die(DieKind kind, PoseStack pose, MultiBufferSource buffers, int light) {
        die(kind, pose, buffers, light, OverlayTexture.NO_OVERLAY);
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
     * The pouch as a thing, in a cube of one block around the origin.
     *
     * @param open with its neck loose, for the hand that takes dice out of it
     */
    public static void pouch(boolean open, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        pose.pushPose();
        pose.translate(0, -.45, 0);
        pose.scale(3.3f, 3.3f, 3.3f);
        pouch(open ? PouchMesh.OPEN : PouchMesh.TIED, pose, buffers, light, overlay);
        pose.popPose();
    }

    static void pouch(Mesh mesh, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        draw(mesh, POUCH, pose, buffers, light, overlay);
    }

    /** A cup at this side of the table with the first of these dice in it. */
    static void cup(TableSide side, Matrix4f cup, @Nullable PackedDie[] dice, int count, PoseStack pose,
            MultiBufferSource buffers, int light) {
        shadow(pose, buffers, side.at(cup.getTranslation(new Vector3f())), CupThrow.CUP_W, light, side.surface());
        pose.pushPose();
        pose.translate(side.middle().x, side.middle().y, side.middle().z);
        pose.mulPose(side.turn());
        pose.mulPose(cup);
        cup(dice, count, pose, buffers, light);
        pose.popPose();
    }

    static void cup(TableSide side, Matrix4f cup, @Nullable PackedDie[] dice, PoseStack pose, MultiBufferSource buffers,
            int light) {
        cup(side, cup, dice, dice == null ? 0 : dice.length, pose, buffers, light);
    }

    /** The same with the middle of the cup at the origin of the pose, and without a shadow. */
    static void cup(@Nullable PackedDie[] dice, int count, PoseStack pose, MultiBufferSource buffers, int light) {
        for (int i = 0; i < count; i++) {
            Vec3 rest = new Vec3(CupLoad.rest(i, dice.length));
            die(dice[i].kind(), rest, dice[i].rotation(), Board.DIE, pose, buffers, light);
        }
        cup(pose, buffers, light);
    }

    static void cup(PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.scale(CupThrow.CUP_W, CupThrow.CUP_H, CupThrow.CUP_W);
        draw(TableMeshes.CUP, CUP, pose, buffers, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    static void stool(PoseStack pose, MultiBufferSource buffers, int light) {
        draw(TableMeshes.STOOL, STOOL, pose, buffers, light, OverlayTexture.NO_OVERLAY);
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
