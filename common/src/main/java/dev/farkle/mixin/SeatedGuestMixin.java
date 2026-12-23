package dev.farkle.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.client.PlayerReach;
import dev.farkle.client.SeatedModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** The drawing of somebody of this world moves to the table like that of a player, whatever mod they come from. */
@Mixin(EntityRenderDispatcher.class)
abstract class SeatedGuestMixin {
    @Unique private static final String farkle$RENDER =
            "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
    @Unique private Vec3 farkle$standing = Vec3.ZERO;

    @WrapOperation(method = farkle$RENDER, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;getRenderOffset(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 farkle$stepUp(EntityRenderer<?> renderer, Entity entity, float partialTick, Operation<Vec3> offset) {
        Vec3 standing = offset.call(renderer, entity, partialTick);
        if (entity instanceof AbstractClientPlayer || !(entity instanceof LivingEntity body) || !SeatedModel.fits(renderer)) {
            return standing;
        }
        farkle$standing = standing;
        var stance = PlayerReach.prepare(body, partialTick);
        return stance == null ? standing : stance.offset(standing, partialTick);
    }

    @WrapOperation(method = farkle$RENDER, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;render(Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private void farkle$sit(EntityRenderer<?> renderer, Entity entity, float yaw, float partialTick, PoseStack pose,
                            MultiBufferSource buffers, int light, Operation<Void> draw) {
        var stance = entity instanceof AbstractClientPlayer ? null : PlayerReach.of(entity);
        draw.call(renderer, entity, yaw, partialTick, pose, buffers, stance == null ? light : stance.light(light));
        if (stance != null) stance.drawStool(pose, buffers, farkle$standing, partialTick);
    }
}
