package dev.farkle.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.client.Portrait;
import dev.farkle.client.SeatedModel;
import dev.farkle.client.WornCollector;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.ParrotOnShoulderLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.layers.StuckInBodyLayer;
import net.minecraft.client.renderer.entity.layers.WingsLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** What is worn by a seated player bends with them. */
@Mixin(LivingEntityRenderer.class)
abstract class SeatedLayersMixin {
    @WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/layers/RenderLayer;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/EntityRenderState;FF)V"))
    private void farkle$bend(RenderLayer<?, ?> layer, PoseStack pose, SubmitNodeCollector buffers, int light, EntityRenderState state,
                             float headYaw, float headPitch, Operation<Void> draw) {
        var portrait = Portrait.of(state);
        if (portrait == null || !(layer.getParentModel() instanceof PlayerModel body) || !(state instanceof AvatarRenderState person)) {
            draw.call(layer, pose, buffers, light, state, headYaw, headPitch);
            return;
        }
        if (layer instanceof StuckInBodyLayer<?, ?>) return; // no arrows in a seated body
        // Before the pose is turned for what hangs on the back.
        SubmitNodeCollector worn = WornCollector.of(buffers, pose.last(), portrait, body, person);
        SeatedModel.keep(body, portrait.stance);
        pose.pushPose();
        // A cape hangs on a body of its own, which is bent like this one.
        if (layer instanceof WingsLayer<?, ?> || layer instanceof ParrotOnShoulderLayer) body.body.translateAndRotate(pose);
        draw.call(layer, pose, worn, light, state, headYaw, headPitch);
        pose.popPose();
    }
}
