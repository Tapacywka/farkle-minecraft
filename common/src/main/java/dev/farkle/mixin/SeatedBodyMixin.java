package dev.farkle.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.client.BentModel;
import dev.farkle.client.Portrait;
import dev.farkle.client.Stance;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Whoever sits at a table bends their arms and legs. The body of somebody of this world is also turned to the table and gets
 * the size the seat is made for.
 */
@Mixin(LivingEntityRenderer.class)
abstract class SeatedBodyMixin {
    @Unique private static final String farkle$SUBMIT =
            "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V";
    /** The pose before anything is done to it, and where the body looks without a table. */
    @Unique private PoseStack.@Nullable Pose farkle$ground;
    @Unique private float farkle$yaw;

    @Unique
    private static @Nullable Stance farkle$guest(LivingEntityRenderState state) {
        var portrait = Portrait.of(state);
        return portrait == null || portrait.stance.player() instanceof AbstractClientPlayer ? null : portrait.stance;
    }

    @Inject(method = farkle$SUBMIT, at = @At("HEAD"))
    private void farkle$remember(LivingEntityRenderState state, PoseStack pose, SubmitNodeCollector buffers, CameraRenderState camera,
                                 CallbackInfo ci) {
        farkle$ground = farkle$guest(state) == null ? null : pose.last().copy();
    }

    @WrapOperation(method = farkle$SUBMIT, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;setupRotations(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V"))
    private void farkle$faceTable(LivingEntityRenderer<?, ?, ?> self, LivingEntityRenderState state, PoseStack pose, float bodyYaw,
                                  float scale, Operation<Void> turn) {
        var stance = farkle$guest(state);
        farkle$yaw = bodyYaw;
        turn.call(self, state, pose, stance == null ? bodyYaw : stance.bodyYaw(bodyYaw), scale);
    }

    // After every mod has had its say about the size and the pose.
    @Inject(method = farkle$SUBMIT, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;isBodyVisible(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)Z"))
    private void farkle$settle(LivingEntityRenderState state, PoseStack pose, SubmitNodeCollector buffers, CameraRenderState camera,
                               CallbackInfo ci) {
        var stance = farkle$guest(state);
        if (stance != null && farkle$ground != null) stance.settle(farkle$ground, pose.last(), farkle$yaw);
    }

    @ModifyArg(method = farkle$SUBMIT, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel"),
            index = 0)
    private Model<?> farkle$bend(Model<?> model, @Local(argsOnly = true) LivingEntityRenderState state) {
        var portrait = Portrait.of(state);
        return portrait != null && model instanceof PlayerModel body && state instanceof AvatarRenderState person
                ? BentModel.body(body, person, portrait) : model;
    }
}
