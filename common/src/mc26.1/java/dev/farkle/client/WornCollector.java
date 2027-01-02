package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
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
            boolean seeThrough, int lightCoords, double distanceToCameraSq, CameraRenderState camera) {
        out.submitNameTag(held(poseStack), nameTagAttachment, offset, name, seeThrough, lightCoords, distanceToCameraSq,
                camera);
    }

    @Override
    public void submitText(PoseStack poseStack, float x, float y, FormattedCharSequence string, boolean dropShadow,
            Font.DisplayMode displayMode, int lightCoords, int color, int backgroundColor, int outlineColor) {
        out.submitText(held(poseStack), x, y, string, dropShadow, displayMode, lightCoords, color, backgroundColor,
                outlineColor);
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
            int overlayCoords, int tintedColor, @Nullable TextureAtlasSprite sprite, int outlineColor,
            ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay) {
        if (holds(poseStack)) out.submitModel(model, state, held(poseStack), renderType, lightCoords, overlayCoords,
                tintedColor, sprite, outlineColor, crumblingOverlay);
        else out.submitModel(bend(model, state, renderType), state, poseStack, renderType, lightCoords, overlayCoords,
                tintedColor, sprite, outlineColor, crumblingOverlay);
    }

    @Override
    public void submitModelPart(ModelPart modelPart, PoseStack poseStack, RenderType renderType, int lightCoords,
            int overlayCoords, @Nullable TextureAtlasSprite sprite, boolean sheeted, boolean hasFoil, int tintedColor,
            ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay, int outlineColor) {
        if (holds(poseStack) || sheeted || hasFoil) {
            out.submitModelPart(modelPart, held(poseStack), renderType, lightCoords, overlayCoords, sprite, sheeted, hasFoil,
                    tintedColor, crumblingOverlay, outlineColor);
            return;
        }
        submitModel(new Model.Simple(modelPart, texture -> renderType), Unit.INSTANCE, poseStack, renderType, lightCoords,
                overlayCoords, tintedColor, sprite, outlineColor, crumblingOverlay);
    }

    @Override
    public void submitMovingBlock(PoseStack poseStack, MovingBlockRenderState movingBlockRenderState) {
        out.submitMovingBlock(held(poseStack), movingBlockRenderState);
    }

    @Override
    public void submitBlockModel(PoseStack poseStack, RenderType renderType, List<BlockStateModelPart> parts,
            int[] tintLayers, int lightCoords, int overlayCoords, int outlineColor) {
        out.submitBlockModel(held(poseStack), renderType, parts, tintLayers, lightCoords, overlayCoords, outlineColor);
    }

    @Override
    public void submitBreakingBlockModel(PoseStack poseStack, BlockStateModel model, long seed, int progress) {
        out.submitBreakingBlockModel(held(poseStack), model, seed, progress);
    }

    @Override
    public void submitItem(PoseStack poseStack, ItemDisplayContext displayContext, int lightCoords, int overlayCoords,
            int outlineColor, int[] tintLayers, List<BakedQuad> quads, ItemStackRenderState.FoilType foilType) {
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
    public void submitParticleGroup(SubmitNodeCollector.ParticleGroupRenderer particleGroupRenderer) {
        out.submitParticleGroup(particleGroupRenderer);
    }
}
