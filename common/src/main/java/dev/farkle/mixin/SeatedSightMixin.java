package dev.farkle.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.farkle.client.PlayerReach;
import dev.farkle.client.Portrait;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A player seated across the table is drawn even when they really stand behind the viewer. */
@Mixin(EntityRenderer.class)
abstract class SeatedSightMixin {
    @ModifyReturnValue(method = "shouldRender", at = @At("RETURN"))
    private boolean farkle$seatInSight(boolean seen, @Local(argsOnly = true) Entity entity, @Local(argsOnly = true) Frustum frustum) {
        return seen || entity instanceof AbstractClientPlayer player && PlayerReach.inSight(player, frustum);
    }

    // Everybody of this world, whatever mod they come from. The shadow is worked out last and depends on it.
    @WrapOperation(method = "createRenderState(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;finalizeRenderState(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;)V"))
    private void farkle$takeSeat(EntityRenderer<?, ?> renderer, Entity entity, EntityRenderState state, Operation<Void> finish,
                                 @Local(argsOnly = true) float partialTick) {
        if (entity instanceof LivingEntity person) Portrait.take(renderer, person, state, partialTick);
        finish.call(renderer, entity, state);
    }
}
