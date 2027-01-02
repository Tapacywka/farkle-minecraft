package dev.farkle.mixin;

import net.minecraft.client.model.player.PlayerModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Tells how wide the arms of a model are. */
@Mixin(PlayerModel.class)
public interface PlayerModelMixin {
    @Accessor("slim")
    boolean farkle$slim();
}
