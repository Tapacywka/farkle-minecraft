package dev.farkle.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.client.PlayerReach;
import dev.farkle.client.SeatedModel;
import dev.farkle.client.Stance;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Turns the body of somebody of this world to the table and gives it the size the seat is made for. */
@Mixin(LivingEntityRenderer.class)
abstract class SeatedBodyMixin {
    @Unique private static final String farkle$RENDER =
            "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
    @Shadow protected EntityModel<?> model;
    /** The pose before anything is done to it, and where the body looks without a table. */
    @Unique private PoseStack.Pose farkle$ground;
    @Unique private float farkle$yaw;

    @Unique
    private static Stance farkle$stance(LivingEntity entity) {
        return entity instanceof AbstractClientPlayer ? null : PlayerReach.of(entity);
    }

    @Inject(method = farkle$RENDER, at = @At("HEAD"))
    private void farkle$remember(LivingEntity entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers,
            int light, CallbackInfo ci) {
        farkle$ground = farkle$stance(entity) == null ? null : pose.last().copy();
    }

    @WrapOperation(method = farkle$RENDER, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;setupRotations(Lnet/minecraft/world/entity/LivingEntity;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V"))
    private void farkle$faceTable(LivingEntityRenderer<?, ?> self, LivingEntity entity, PoseStack pose, float bob, float bodyYaw,
                                  float partialTick, float scale, Operation<Void> turn) {
        var stance = farkle$stance(entity);
        farkle$yaw = bodyYaw;
        turn.call(self, entity, pose, bob, stance == null ? bodyYaw : stance.bodyYaw(bodyYaw), partialTick, scale);
    }

    // After every mod has had its say about the size and the pose.
    @Inject(method = farkle$RENDER, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;isBodyVisible(Lnet/minecraft/world/entity/LivingEntity;)Z"))
    private void farkle$settle(LivingEntity entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers,
    int light, CallbackInfo ci) {
        var stance = farkle$stance(entity);
        if (stance == null || farkle$ground == null || !(model instanceof PlayerModel<?> body)) return;
        stance.settle(farkle$ground, pose.last(), farkle$yaw);
        SeatedModel.poseAgain(body, stance);
    }
}
