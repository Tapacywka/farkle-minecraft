package dev.farkle.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.farkle.client.FarkleClient;
import dev.farkle.client.FarkleScreen;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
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

    // The table hides the interface at once, but the hands are still on their way down.
    @ModifyExpressionValue(method = "renderItemInHand",
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/Options;hideGui:Z"))
    private boolean farkle$lowerHands(boolean hidden) {
        return hidden && !(Minecraft.getInstance().screen instanceof FarkleScreen && FarkleClient.handsDown() < 1);
    }
}
