package dev.farkle.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.farkle.client.Belt;
import dev.farkle.client.PlayerReach;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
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
abstract class PlayerRendererMixin extends LivingEntityRenderer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private PlayerRendererMixin(EntityRendererProvider.Context context, PlayerModel<AbstractClientPlayer> model, float shadow) {
        super(context, model, shadow);
    }

    @Unique private static final String farkle$RENDER =
            "render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
    @Unique private Vec3 farkle$standing = Vec3.ZERO;
    @Unique private static final String farkle$ROTATIONS =
            "setupRotations(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V";

    @Inject(method = "<init>", at = @At("RETURN"))
    private void farkle$belt(EntityRendererProvider.Context context, boolean slim, CallbackInfo ci) {
        addLayer(new Belt(this));
    }

    @Inject(method = farkle$RENDER, at = @At("RETURN"))
    private void farkle$stool(AbstractClientPlayer player, float yaw, float partialTick,
            PoseStack pose, MultiBufferSource buffers,
            int light, CallbackInfo ci) {
        var stance = PlayerReach.of(player);
        if (stance != null) stance.drawSeat(pose, buffers, light, farkle$standing, partialTick);
    }

    @Inject(method = "getRenderOffset(Lnet/minecraft/client/player/AbstractClientPlayer;F)Lnet/minecraft/world/phys/Vec3;",
            at = @At("RETURN"), cancellable = true)
    private void farkle$stepUp(AbstractClientPlayer player, float partialTick, CallbackInfoReturnable<Vec3> cir) {
        var stance = PlayerReach.prepare(player);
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
