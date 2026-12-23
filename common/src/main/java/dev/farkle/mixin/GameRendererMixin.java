package dev.farkle.mixin;

import dev.farkle.client.FarkleClient;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The table is framed the same for everybody, whatever field of view they play with. */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    // For the world only: useFovSetting is false when the hand is drawn.
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void farkle$zoomOnTable(Camera camera, float partialTick, boolean useFovSetting, CallbackInfoReturnable<Double> cir) {
        if (useFovSetting) cir.setReturnValue(FarkleClient.zoom(cir.getReturnValueD()));
    }
}
