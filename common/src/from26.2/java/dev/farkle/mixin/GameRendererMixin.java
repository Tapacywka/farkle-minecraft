package dev.farkle.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.farkle.client.FarkleClient;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The table hides the interface at once, but the hands are still on their way down. */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @ModifyExpressionValue(method = "renderItemInHand", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/state/gui/GuiRenderState;isHudHidden:Z"))
    private boolean farkle$lowerHands(boolean hidden) {
        return hidden && !FarkleClient.lowersHands();
    }
}
