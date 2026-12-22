package dev.farkle.mixin;

import dev.farkle.client.FarkleScreen;
import dev.farkle.client.PouchScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
abstract class PouchHandsMixin {
    @Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void farkle$replaceHands(CallbackInfo ci) {
        var screen = Minecraft.getInstance().screen;
        if (screen instanceof PouchScreen || screen instanceof FarkleScreen) ci.cancel();
    }
}
