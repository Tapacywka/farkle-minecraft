package dev.farkle.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.farkle.client.PlayerReach;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Only the drawing of a seated player moves to the table. */
@Mixin(PlayerRenderer.class)
abstract class PlayerRendererMixin {
    @Unique private static final String farkle$RENDER =
            "render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
    @Unique private Vec3 farkle$standing = Vec3.ZERO;
    @Unique private static final String farkle$ROTATIONS =
            "setupRotations(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V";

    @Inject(method = farkle$RENDER, at = @At("RETURN"))
    private void farkle$stool(AbstractClientPlayer player, float yaw, float partialTick,
            PoseStack pose, MultiBufferSource buffers,
            int light, CallbackInfo ci) {
        var stance = PlayerReach.of(player);
        if (stance != null) stance.drawStool(pose, buffers, farkle$standing, partialTick);
    }

    @Inject(method = "getRenderOffset(Lnet/minecraft/client/player/AbstractClientPlayer;F)Lnet/minecraft/world/phys/Vec3;",
            at = @At("RETURN"), cancellable = true)
    private void farkle$stepUp(AbstractClientPlayer player, float partialTick, CallbackInfoReturnable<Vec3> cir) {
        var stance = PlayerReach.prepare(player, partialTick);
        farkle$standing = cir.getReturnValue();
        if (stance != null) cir.setReturnValue(stance.offset(farkle$standing, partialTick));
    }

    // In place of the tilts for swimming, gliding and the like.
    @Inject(method = farkle$ROTATIONS, at = @At("HEAD"), cancellable = true)
    private void farkle$faceTable(AbstractClientPlayer player, PoseStack pose, float bob,
            float bodyYaw, float partialTick, float scale, CallbackInfo ci) {
        var stance = PlayerReach.of(player);
        if (stance == null) return;
        pose.mulPose(Axis.YP.rotationDegrees(180 - stance.bodyYaw(bodyYaw)));
        ci.cancel();
    }

    @ModifyVariable(method = farkle$RENDER, at = @At("HEAD"), argsOnly = true)
    private int farkle$lightAtTable(int light, AbstractClientPlayer player) {
        var stance = PlayerReach.of(player);
        return stance == null ? light : stance.light(light);
    }
}
