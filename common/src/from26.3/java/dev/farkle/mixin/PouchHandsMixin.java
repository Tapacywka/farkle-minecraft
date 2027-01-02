package dev.farkle.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.client.FarkleClient;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The hands of one who plays are drawn by the table and hold nothing else. What was in them is put down first. */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class PouchHandsMixin {
    @Inject(method = "submitHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void farkle$replaceHands(CallbackInfo ci, @Local(argsOnly = true) PoseStack pose) {
        float down = FarkleClient.handsGone();
        if (down >= 1) ci.cancel();
        else pose.translate(0, -.9f * down, 0);
    }
}
