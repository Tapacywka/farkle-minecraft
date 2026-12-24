package dev.farkle.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.client.PlayerReach;
import dev.farkle.client.PouchLook;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hands busy with the dice hold nothing else. */
@Mixin(ItemInHandLayer.class)
abstract class HeldItemLayerMixin {
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At("HEAD"), cancellable = true)
    private void farkle$putAway(PoseStack pose, MultiBufferSource buffers, int light, LivingEntity entity, float swing,
                                float swingAmount, float partialTick, float age, float headYaw, float headPitch,
                                CallbackInfo ci) {
        var stance = PlayerReach.of(entity);
        if (stance == null) return;
        if (entity instanceof AbstractClientPlayer player && PouchLook.shows(player)) {
            PouchLook.render(player, pose, buffers, light);
        }
        if (stance.taken() >= 1) ci.cancel();
    }
}
