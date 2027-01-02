package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.gizmos.DrawableGizmoPrimitives;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** Takes everything that is worn by somebody at a table and hands it on as they wear it there. */
public final class WornCollector extends WornLimbs implements SubmitNodeCollector {
    private final SubmitNodeCollector all;
    private final OrderedSubmitNodeCollector out;

    private WornCollector(SubmitNodeCollector all, OrderedSubmitNodeCollector out, PoseStack.Pose pose, Portrait portrait,
            SeatedModel.Limbs limbs) {
        super(pose, portrait, limbs);
        this.all = all;
        this.out = out;
    }

    private WornCollector(SubmitNodeCollector all, OrderedSubmitNodeCollector out, WornLimbs same) {
        super(same);
        this.all = all;
        this.out = out;
    }

    /** @param pose that of the player's model */
    public static SubmitNodeCollector of(SubmitNodeCollector all, PoseStack.Pose pose, Portrait portrait, PlayerModel model,
            AvatarRenderState state) {
        return new WornCollector(all, all, pose, portrait, portrait.limbs(model, state));
    }

    @Override
    public OrderedSubmitNodeCollector order(int order) {
        return new WornCollector(all, all.order(order), this);
    }

    @Override
    public void submitShadow(PoseStack poseStack, float radius, List<EntityRenderState.ShadowPiece> pieces) {
        out.submitShadow(held(poseStack), radius, pieces);
    }

    @Override
    public void submitNameTag(PoseStack poseStack, @Nullable Vec3 nameTagAttachment, int offset, Component name,
            boolean seeThrough, int lightCoords, CameraRenderState camera) {
        out.submitNameTag(held(poseStack), nameTagAttachment, offset, name, seeThrough, lightCoords, camera);
    }

    @Override
    public void submitText(PoseStack poseStack, float x, float y, FormattedCharSequence string, boolean dropShadow,
            Font.DisplayMode displayMode, int lightCoords, int color, int backgroundColor, int outlineColor) {
        out.submitText(held(poseStack), x, y, string, dropShadow, displayMode, lightCoords, color, backgroundColor,
                outlineColor);
    }

    @Override
    public void submitTextBackground(PoseStack poseStack, float x0, float y0, float x1, float y1, int color,
            Font.DisplayMode displayMode, int lightCoords) {
        out.submitTextBackground(held(poseStack), x0, y0, x1, y1, color, displayMode, lightCoords);
    }

    @Override
    public void submitFlame(PoseStack poseStack, EntityRenderState renderState, Quaternionf rotation) {
        out.submitFlame(held(poseStack), renderState, rotation);
    }

    @Override
    public void submitLeash(PoseStack poseStack, EntityRenderState.LeashState leashState) {
        out.submitLeash(held(poseStack), leashState);
    }

    @Override
    public <S> void submitModel(Model<? super S> model, S state, PoseStack poseStack, RenderType renderType, int lightCoords,
            int overlayCoords, int tintedColor, @Nullable UvMapping uvMapping, int outlineColor) {
        if (holds(poseStack)) out.submitModel(model, state, held(poseStack), renderType, lightCoords, overlayCoords,
                tintedColor, uvMapping, outlineColor);
        else out.submitModel(bend(model, state, renderType), state, poseStack, renderType, lightCoords, overlayCoords,
                tintedColor, uvMapping, outlineColor);
    }

    @Override
    public <S> void submitCrumblingOverlay(Model<? super S> model, S state, PoseStack poseStack, RenderType renderType,
            int lightCoords, int overlayCoords, int tintedColor, ModelFeatureRenderer.CrumblingOverlay crumblingOverlay) {
        out.submitCrumblingOverlay(model, state, held(poseStack), renderType, lightCoords, overlayCoords, tintedColor,
                crumblingOverlay);
    }

    @Override
    public void submitMovingBlock(PoseStack poseStack, MovingBlockRenderState movingBlockRenderState, int outlineColor) {
        out.submitMovingBlock(held(poseStack), movingBlockRenderState, outlineColor);
    }

    @Override
    public void submitBlockModel(PoseStack poseStack, RenderType renderType, List<BlockStateModelPart> parts,
            int[] tintLayers, int lightCoords, int overlayCoords, int outlineColor) {
        out.submitBlockModel(held(poseStack), renderType, parts, tintLayers, lightCoords, overlayCoords, outlineColor);
    }

    @Override
    public void submitBreakingBlockModel(PoseStack poseStack, List<BlockStateModelPart> parts, int progress,
            boolean isBlockTranslucent) {
        out.submitBreakingBlockModel(held(poseStack), parts, progress, isBlockTranslucent);
    }

    @Override
    public void submitShapeOutline(PoseStack poseStack, VoxelShape shape, RenderType renderType, int color, float width,
            boolean afterTerrain) {
        out.submitShapeOutline(held(poseStack), shape, renderType, color, width, afterTerrain);
    }

    @Override
    public void submitItem(PoseStack poseStack, ItemDisplayContext displayContext, int lightCoords, int overlayCoords,
            int outlineColor, int[] tintLayers, ItemQuads quads, ItemStackRenderState.FoilType foilType) {
        out.submitItem(held(poseStack), displayContext, lightCoords, overlayCoords, outlineColor, tintLayers, quads,
                foilType);
    }

    @Override
    public void submitCustomGeometry(PoseStack poseStack, RenderType renderType,
            SubmitNodeCollector.CustomGeometryRenderer customGeometryRenderer) {
        if (holds(poseStack)) out.submitCustomGeometry(held(poseStack), renderType, customGeometryRenderer);
        else out.submitCustomGeometry(poseStack, renderType, bend(customGeometryRenderer, renderType));
    }

    @Override
    public void submitQuadParticleGroup(QuadParticleRenderState particles) {
        out.submitQuadParticleGroup(particles);
    }

    @Override
    public void submitGizmoPrimitives(DrawableGizmoPrimitives.Group group, CameraRenderState camera, boolean onTop) {
        out.submitGizmoPrimitives(group, camera, onTop);
    }
}
