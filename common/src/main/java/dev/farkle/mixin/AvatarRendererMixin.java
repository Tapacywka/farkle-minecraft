package dev.farkle.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.farkle.client.Belt;
import dev.farkle.client.Portrait;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Players have a belt for their pouch, and at a table they face the board. */
@Mixin(AvatarRenderer.class)
abstract class AvatarRendererMixin extends LivingEntityRenderer<AbstractClientPlayer, AvatarRenderState, PlayerModel> {
    private AvatarRendererMixin(EntityRendererProvider.Context context, PlayerModel model, float shadow) {
        super(context, model, shadow);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void farkle$belt(EntityRendererProvider.Context context, boolean slim, CallbackInfo ci) {
        addLayer(new Belt(this));
    }

    // In place of the tilts for swimming, gliding and the like.
    @Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
            at = @At("HEAD"), cancellable = true)
    private void farkle$faceTable(AvatarRenderState state, PoseStack pose, float bodyYaw, float scale, CallbackInfo ci) {
        var portrait = Portrait.of(state);
        if (portrait == null || !(portrait.stance.player() instanceof AbstractClientPlayer)) return;
        pose.last().rotate(Axis.YP.rotationDegrees(180 - portrait.stance.bodyYaw(bodyYaw)));
        ci.cancel();
    }
}
