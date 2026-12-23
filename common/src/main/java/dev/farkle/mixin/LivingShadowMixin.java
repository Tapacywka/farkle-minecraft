package dev.farkle.mixin;

import dev.farkle.client.PlayerReach;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The game draws shadows where the player really is, away from one drawn at the table. */
@Mixin(LivingEntityRenderer.class)
abstract class LivingShadowMixin {
    @Inject(method = "getShadowRadius(Lnet/minecraft/world/entity/LivingEntity;)F", at = @At("RETURN"), cancellable = true)
    private void farkle$fadeShadow(LivingEntity entity, CallbackInfoReturnable<Float> cir) {
        var stance = PlayerReach.of(entity);
        if (stance != null) cir.setReturnValue(cir.getReturnValue() * (1 - stance.moved()));
    }
}
