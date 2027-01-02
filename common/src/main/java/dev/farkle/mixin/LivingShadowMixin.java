package dev.farkle.mixin;

import dev.farkle.client.Portrait;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The game draws shadows where the player really is, away from one drawn at the table. */
@Mixin(LivingEntityRenderer.class)
abstract class LivingShadowMixin {
    @Inject(method = "getShadowRadius(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)F", at = @At("RETURN"),
            cancellable = true)
    private void farkle$fadeShadow(LivingEntityRenderState state, CallbackInfoReturnable<Float> cir) {
        var portrait = Portrait.of(state);
        if (portrait != null) cir.setReturnValue(cir.getReturnValue() * (1 - portrait.stance.moved()));
    }
}
