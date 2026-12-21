package dev.farkle.mixin;

import dev.farkle.client.FarkleClient;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {

    // Fixed FOV at the table (world only; useFovSetting is false for the hand pass).
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void farkle$zoomOnTable(Camera camera, float partialTick, boolean useFovSetting, CallbackInfoReturnable<Double> cir) {
        if (useFovSetting) {
            cir.setReturnValue(FarkleClient.zoom(cir.getReturnValueD()));
        }
    }
}
