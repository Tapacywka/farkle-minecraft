package dev.farkle.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.DicePouch;
import dev.farkle.client.Portrait;
import dev.farkle.client.PouchLook;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hands busy with the dice hold nothing else. What was in them is put down first. */
@Mixin(ItemInHandLayer.class)
abstract class HeldItemLayerMixin {
    @Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/ArmedEntityRenderState;FF)V",
            at = @At("HEAD"), cancellable = true)
    private void farkle$putAway(PoseStack pose, SubmitNodeCollector buffers, int light, ArmedEntityRenderState state, float headYaw,
                                float headPitch, CallbackInfo ci) {
        var portrait = Portrait.of(state);
        if (portrait == null) return;
        if (PouchLook.shows(portrait.stance)) PouchLook.render(portrait.stance.player(), pose, buffers, light);
        if (portrait.stance.taken() >= 1) ci.cancel();
    }

    @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
    private void farkle$lookInside(ArmedEntityRenderState state, ItemStackRenderState item, ItemStack stack, HumanoidArm arm,
                                   PoseStack pose, SubmitNodeCollector buffers, int light, CallbackInfo ci) {
        var portrait = Portrait.of(state);
        if (portrait != null && DicePouch.is(stack) && PouchLook.shows(portrait.stance)) ci.cancel();
    }

    @Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
    private void farkle$putDown(ArmedEntityRenderState state, ItemStackRenderState item, ItemStack stack, HumanoidArm arm,
                                PoseStack pose, SubmitNodeCollector buffers, int light, CallbackInfo ci) {
        var portrait = Portrait.of(state);
        if (portrait == null) return;
        float size = 1 - portrait.stance.taken();
        pose.scale(size, size, size);
    }
}
