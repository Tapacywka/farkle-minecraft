package dev.farkle.mixin;

import dev.farkle.client.Belt;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** What hangs on the belt of a player swings with every tick, whether it is seen or not. */
@Mixin(AbstractClientPlayer.class)
abstract class AbstractClientPlayerMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void farkle$swing(CallbackInfo ci) {
        Belt.tick((AbstractClientPlayer) (Object) this);
    }
}
