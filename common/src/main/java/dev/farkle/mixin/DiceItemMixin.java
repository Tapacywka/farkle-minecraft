package dev.farkle.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.DicePouch;
import dev.farkle.FarkleMod;
import dev.farkle.client.DiceTableRenderer;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntityWithoutLevelRenderer.class)
abstract class DiceItemMixin {
    @Inject(method = "renderByItem", at = @At("HEAD"), cancellable = true)
    private void farkle$drawItem(ItemStack stack, ItemDisplayContext context, PoseStack pose,
                                  MultiBufferSource buffers, int light, int overlay, CallbackInfo ci) {
        var kind = DicePouch.kind(stack);
        if (kind == null && !stack.is(FarkleMod.POUCH)) return;
        // Vanilla has applied the item's display transform relative to the unit cube.
        pose.pushPose();
        pose.translate(.5, .5, .5);
        if (kind == null) DiceTableRenderer.bag(false, pose, buffers, light, overlay);
        else DiceTableRenderer.die(kind, pose, buffers, light, overlay);
        pose.popPose();
        ci.cancel();
    }
}
