package dev.farkle.mixin;

import dev.farkle.client.PlayerReach;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A player seated across the table is drawn even when they really stand behind the viewer. */
@Mixin(EntityRenderer.class)
abstract class SeatedSightMixin {
    @Inject(method = "shouldRender", at = @At("RETURN"), cancellable = true)
    private void farkle$seatInSight(Entity entity, Frustum frustum, double x, double y, double z, CallbackInfoReturnable<Boolean> ci) {
        if (!ci.getReturnValue() && entity instanceof AbstractClientPlayer player && PlayerReach.inSight(player, frustum)) {
            ci.setReturnValue(true);
        }
    }
}
