package dev.farkle.client;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.farkle.FarkleMod;
import dev.farkle.block.DiceTableBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Draws the dice of the game in progress on top of its table, and the first-person arm with the dice cup. */
public class DiceTableRenderer implements BlockEntityRenderer<DiceTableBlockEntity> {

    private static final ResourceLocation DIE_TEXTURE = FarkleMod.id("textures/entity/carved_die.png");
    private static final ResourceLocation CUP_TEXTURE = FarkleMod.id("textures/entity/leather_beaker.png");
    private static final ResourceLocation SHADOW = FarkleMod.id("textures/entity/contact.png");

    public DiceTableRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(DiceTableBlockEntity table, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        FarkleSession session = FarkleClient.at(table);
        if (session == null || table.getLevel() == null) {
            return;
        }

        int topLight = LevelRenderer.getLightColor(table.getLevel(), table.getBlockPos().above());
        // The level renderer puts the view rotation in the model-view matrix; the pose only holds the block offset.
        Matrix4f toClip = new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix());
        long now = session.frameTime();
        for (int i = 0; i < 6; i++) {
            FarkleSession.Die die = session.dice[i];
            if (!session.isVisible(i, now)) {
                die.screenR = 0;
                continue;
            }
            Vec3 p = session.position(i, now);
            pose.pushPose();
            shadow(pose, buffers, p, FarkleSession.DIE, topLight);
            if (session.game.selected[i]) {
                Vector4f rest = toClip.transform(pose.last().pose().transform(new Vector4f(
                        (float)die.rest.x, (float)die.rest.y, (float)die.rest.z, 1)));
                Window window = Minecraft.getInstance().getWindow();
                die.restX = (rest.x / rest.w + 1) * 0.5f * window.getGuiScaledWidth();
                die.restY = (1 - rest.y / rest.w) * 0.5f * window.getGuiScaledHeight();
            }
            pose.translate(p.x, p.y, p.z);
            project(toClip, pose, die);
            pose.mulPose(session.rotation(i, now));
            pose.scale(FarkleSession.DIE, FarkleSession.DIE, FarkleSession.DIE);
            TableMeshes.DIE.draw(pose.last(), buffers.getBuffer(RenderType.entityCutout(DIE_TEXTURE)), topLight, overlay);
            pose.popPose();
        }
        Matrix4f cup = session.cup(now);
        float t = session.throwTime(now);
        boolean throwing = cup != null && t >= 0;
        Matrix4f left = throwing ? CupThrow.leftArm(t) : session.pickingArm(true, now);
        Matrix4f right = throwing ? CupThrow.arm(t) : session.pickingArm(false, now);
        if (throwing || left != null || right != null) {
            renderHands(session, cup, left, right, pose, buffers, topLight);
        }
    }

    // Cup and forearm are posed in table space (see CupThrow): origin at the middle of the table top.
    private static void renderHands(FarkleSession session, Matrix4f cup, Matrix4f left, Matrix4f arm,
                                    PoseStack pose, MultiBufferSource buffers, int light) {
        Minecraft mc = Minecraft.getInstance();
        if (cup != null) {
            Vector3f center = cup.getTranslation(new Vector3f());
            if (center.z < 0.9f) shadow(pose, buffers, session.fromTable(center), CupThrow.CUP_W, light);
        }
        Vec3 top = session.fromTable(new Vector3f());
        pose.pushPose();
        pose.translate(top.x, top.y, top.z);
        pose.mulPose(session.tableRotation());

        boolean slim = mc.player.getSkin().model() == PlayerSkin.Model.SLIM;
        if (left != null) {
            pose.pushPose();
            pose.mulPose(slim ? CupThrow.fitSlim(left, true) : left);
            ((PlayerRenderer) mc.getEntityRenderDispatcher().getRenderer(mc.player)).renderLeftHand(pose, buffers, light, mc.player);
            pose.popPose();
        }
        if (arm != null) {
            pose.pushPose();
            pose.mulPose(slim ? CupThrow.fitSlim(arm, false) : arm);
            ((PlayerRenderer) mc.getEntityRenderDispatcher().getRenderer(mc.player)).renderRightHand(pose, buffers, light, mc.player);
            pose.popPose();
        }

        if (cup != null) {
            pose.pushPose();
            pose.mulPose(cup);
            for (int layer = 0; layer < 2; layer++) {
                boolean upper = layer == 1;
                var rotation = session.loadRotation(upper, session.frameTime());
                if (rotation == null) continue;
                float t = session.throwTime(session.frameTime());
                pose.pushPose();
                pose.translate(0, CupThrow.loadHeight(upper, t), 0);
                pose.mulPose(rotation);
                pose.scale(FarkleSession.DIE, FarkleSession.DIE, FarkleSession.DIE);
                TableMeshes.DIE.draw(pose.last(), buffers.getBuffer(RenderType.entityCutout(DIE_TEXTURE)),
                        light, OverlayTexture.NO_OVERLAY);
                pose.popPose();
            }
            pose.scale(CupThrow.CUP_W, CupThrow.CUP_H, CupThrow.CUP_W);
            TableMeshes.CUP.draw(pose.last(), buffers.getBuffer(RenderType.entityCutout(CUP_TEXTURE)), light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        pose.popPose();
    }

    private static void project(Matrix4f toClip, PoseStack pose, FarkleSession.Die die) {
        Vector4f clip = toClip.transform(pose.last().pose().transform(new Vector4f(0, 0, 0, 1)));
        if (clip.w <= 0.01f) {
            die.screenR = 0;
            return;
        }
        Window window = Minecraft.getInstance().getWindow();
        die.screenX = (clip.x / clip.w * 0.5f + 0.5f) * window.getGuiScaledWidth();
        die.screenY = (0.5f - clip.y / clip.w * 0.5f) * window.getGuiScaledHeight();
        // m11 = 1 / tan(fov / 2): converts the die size at this depth to screen height
        die.screenR = Math.max(6, FarkleSession.DIE * RenderSystem.getProjectionMatrix().m11() / clip.w * 0.5f * window.getGuiScaledHeight());
    }

    private static void shadow(PoseStack pose, MultiBufferSource buffers, Vec3 p, float size, int light) {
        float height = Math.max(0, (float)p.y - 1 - size/2);
        int alpha = Math.round(245 * Math.max(0, 1 - height * 2.4f));
        if (alpha == 0) return;
        float r = size * 0.96f + height * 0.12f;
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucent(SHADOW));
        for (int i=0; i<4; i++) {
            int u = i/2, v = (i ^ u) & 1;
            out.addVertex(pose.last(), (float)p.x + (2*u-1)*r, 1.002f, (float)p.z + (2*v-1)*r)
                    .setColor(255,255,255,alpha).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light).setNormal(pose.last(),0,1,0);
        }
    }
}
