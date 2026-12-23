package dev.farkle.mixin;

import dev.farkle.client.FarkleClient;
import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keys of the table do not reach the game right after its screen has closed, see TableKeys. */
@Mixin(KeyboardHandler.class)
abstract class KeyboardHandlerMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void farkle$filterTableKeys(long window, int key, int scan, int action, int mods, CallbackInfo ci) {
        if (FarkleClient.consumeKey(window, key, action)) ci.cancel();
    }
}
