package dev.farkle.mixin;

import dev.farkle.client.FarkleClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Clears the tables of the last world when the player enters another one or none. */
@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @Inject(method = "updateLevelInEngines(Lnet/minecraft/client/multiplayer/ClientLevel;Z)V", at = @At("HEAD"))
    private void farkle$forgetTables(CallbackInfo ci) {
        FarkleClient.forget();
    }
}
