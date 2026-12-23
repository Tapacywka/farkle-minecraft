package dev.farkle.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.client.FarkleScreen;
import dev.farkle.client.PlayerReach;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A player seated across the table is drawn even when they really stand behind the viewer. Names above those who sit at
 * a table are hidden with the rest of the interface while the viewer plays, whatever another mod thinks of that.
 */
@Mixin(EntityRenderer.class)
abstract class SeatedSightMixin {
    @Inject(method = "renderNameTag", at = @At("HEAD"), cancellable = true)
    private void farkle$hideName(Entity entity, Component name, PoseStack pose, MultiBufferSource buffers, int light, float partialTick, CallbackInfo ci) {
        if (Minecraft.getInstance().screen instanceof FarkleScreen && PlayerReach.of(entity) != null) ci.cancel();
    }

    @Inject(method = "shouldRender", at = @At("RETURN"), cancellable = true)
    private void farkle$seatInSight(Entity entity, Frustum frustum, double x, double y, double z, CallbackInfoReturnable<Boolean> ci) {
        if (!ci.getReturnValue() && entity instanceof AbstractClientPlayer player && PlayerReach.inSight(player, frustum)) {
            ci.setReturnValue(true);
        }
    }
}
