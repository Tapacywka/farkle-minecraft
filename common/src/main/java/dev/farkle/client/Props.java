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
import net.minecraft.util.FastColor;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.EnumMap;
import java.util.Map;

/** Draws the things one plays with: dice, cups, pouches, the stool and the viewer's own arms. */
public final class Props {
    private static final ResourceLocation CUP = texture("entity/leather_beaker"), GHOST_CUP = texture("entity/ghost_cup");
    private static final ResourceLocation GHOST_DIE = texture("entity/ghost_die"), POUCH = texture("entity/pouch_leather");
    private static final ResourceLocation SHADOW = texture("entity/contact"), WOOD = texture("block/tavern_frame");
    private static final Map<DieKind, ResourceLocation> DICE = new EnumMap<>(DieKind.class);

    static {
        for (DieKind kind : DieKind.values()) {
            DICE.put(kind, texture("entity/" + (kind == DieKind.ORDINARY ? "carved_die" : kind.id())));
        }
    }

    private Props() {
    }

    /**
     * Whose cup and dice these are. Those of the stranger have their own colours, and come and go with their owner.
     *
     * @param shown how much of them is here, 0..1
     */
    record Make(boolean ghostly, float shown) {
        static final Make SOLID = new Make(false, 1);

        private void draw(Mesh mesh, ResourceLocation texture, PoseStack pose, MultiBufferSource buffers, int light,
                int overlay) {
            var type = shown < 1 ? RenderType.entityTranslucent(texture) : RenderType.entityCutout(texture);
            mesh.draw(pose.last(), buffers.getBuffer(type), light, overlay,
                    FastColor.ARGB32.color(Math.round(255 * shown), 0xFFFFFF));
        }
    }

    private static ResourceLocation texture(String path) {
        return FarkleMod.id("textures/" + path + ".png");
    }

    static ResourceLocation dieTexture(DieKind kind) {
        return DICE.get(kind);
    }

    /** A die of one block, or as large as the pose makes it. */
    public static void die(DieKind kind, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Make.SOLID.draw(TableMeshes.DIE, dieTexture(kind), pose, buffers, light, overlay);
    }

    static void die(DieKind kind, PoseStack pose, MultiBufferSource buffers, int light) {
        die(kind, pose, buffers, light, OverlayTexture.NO_OVERLAY);
    }

    /** A die with this edge, at a place relative to the pose. */
    static void die(DieKind kind, Make make, Vec3 at, Quaternionf turn, float size, PoseStack pose, MultiBufferSource buffers,
            int light) {
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(turn);
        pose.scale(size, size, size);
        make.draw(TableMeshes.DIE, make.ghostly ? GHOST_DIE : dieTexture(kind), pose, buffers, light, OverlayTexture.NO_OVERLAY);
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
        Make.SOLID.draw(mesh, POUCH, pose, buffers, light, overlay);
    }

    /** A cup at this side of the table with the first of these dice in it. */
    static void cup(TableSide side, Matrix4f cup, @Nullable PackedDie[] dice, int count, Make make,
                    PoseStack pose, MultiBufferSource buffers, int light) {
        shadow(pose, buffers, side.at(cup.getTranslation(new Vector3f())), CupThrow.CUP_W, light, side.surface(), make);
        pose.pushPose();
        pose.translate(side.middle().x, side.middle().y, side.middle().z);
        pose.mulPose(side.turn());
        pose.mulPose(cup);
        cup(dice, count, make, pose, buffers, light);
        pose.popPose();
    }

    static void cup(TableSide side, Matrix4f cup, @Nullable PackedDie[] dice, PoseStack pose, MultiBufferSource buffers,
            int light) {
        cup(side, cup, dice, dice == null ? 0 : dice.length, Make.SOLID, pose, buffers, light);
    }

    /** The same with the middle of the cup at the origin of the pose, and without a shadow. */
    static void cup(@Nullable PackedDie[] dice, int count, Make make, PoseStack pose, MultiBufferSource buffers, int light) {
        for (int i = 0; i < count; i++) {
            Vec3 rest = new Vec3(CupLoad.rest(i, dice.length));
            die(dice[i].kind(), make, rest, dice[i].rotation(), Board.DIE, pose, buffers, light);
        }
        cup(make, pose, buffers, light);
    }

    static void cup(Make make, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.scale(CupThrow.CUP_W, CupThrow.CUP_H, CupThrow.CUP_W);
        make.draw(TableMeshes.CUP, make.ghostly ? GHOST_CUP : CUP, pose, buffers, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    static void stool(PoseStack pose, MultiBufferSource buffers, int light) {
        Make.SOLID.draw(TableMeshes.STOOL, WOOD, pose, buffers, light, OverlayTexture.NO_OVERLAY);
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
    static void shadow(PoseStack pose, MultiBufferSource buffers, Vec3 at, float size, int light, float floor, Make make) {
        float height = Math.max(0, (float) at.y - floor - size / 2);
        int alpha = Math.round(245 * make.shown * Math.max(0, 1 - height * 2.4f));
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

    static void shadow(PoseStack pose, MultiBufferSource buffers, Vec3 at, float size, int light, float floor) {
        shadow(pose, buffers, at, size, light, floor, Make.SOLID);
    }
}
