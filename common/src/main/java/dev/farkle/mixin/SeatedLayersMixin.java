package dev.farkle.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.client.PlayerReach;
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

/** What hangs on the back of a seated player bends with it; the game attaches it to an upright body. */
@Mixin(LivingEntityRenderer.class)
abstract class SeatedLayersMixin {
    @WrapOperation(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/layers/RenderLayer;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/Entity;FFFFFF)V"))
    private void farkle$bend(RenderLayer<?, ?> layer, PoseStack pose, MultiBufferSource buffers, int light, Entity entity,
                             float swing, float swingAmount, float partialTick, float age, float headYaw, float headPitch,
                             Operation<Void> draw) {
        boolean seated = PlayerReach.of(entity) != null;
        if (seated && layer instanceof StuckInBodyLayer<?, ?>) return; // arrows would stick where a standing limb is
        boolean back = seated && (layer instanceof CapeLayer || layer instanceof ElytraLayer<?, ?>
                || layer instanceof ParrotOnShoulderLayer<?>);
        pose.pushPose();
        if (back && layer.getParentModel() instanceof HumanoidModel<?> model) model.body.translateAndRotate(pose);
        draw.call(layer, pose, buffers, light, entity, swing, swingAmount, partialTick, age, headYaw, headPitch);
        pose.popPose();
    }
}
