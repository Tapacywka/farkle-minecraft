package dev.farkle.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.client.PlayerReach;
import dev.farkle.client.SeatedModel;
import dev.farkle.client.WornLimbs;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.CapeLayer;
import net.minecraft.client.renderer.entity.layers.ElytraLayer;
import net.minecraft.client.renderer.entity.layers.ParrotOnShoulderLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.layers.StuckInBodyLayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** What is worn by a seated player bends with them. */
@Mixin(LivingEntityRenderer.class)
abstract class SeatedLayersMixin {
    @WrapOperation(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/layers/RenderLayer;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/Entity;FFFFFF)V"))
    private void farkle$bend(RenderLayer<?, ?> layer, PoseStack pose, MultiBufferSource buffers, int light, Entity entity,
                             float swing, float swingAmount, float partialTick, float age, float headYaw, float headPitch,
                             Operation<Void> draw) {
        var stance = PlayerReach.of(entity);
        boolean seated = stance != null;
        if (seated && layer instanceof StuckInBodyLayer<?, ?>) return; // no arrows in a seated body
        boolean back = seated && (layer instanceof CapeLayer || layer instanceof ElytraLayer<?, ?>
                || layer instanceof ParrotOnShoulderLayer<?>);
        if (seated) SeatedModel.keep(layer.getParentModel(), stance);
        // Before the pose is turned for what hangs on the back.
        MultiBufferSource worn = seated ? WornLimbs.bend(buffers, pose.last(), stance) : buffers;
        pose.pushPose();
        if (back && layer.getParentModel() instanceof HumanoidModel<?> model) model.body.translateAndRotate(pose);
        draw.call(layer, pose, worn, light, entity, swing, swingAmount, partialTick, age, headYaw, headPitch);
        pose.popPose();
    }
}
