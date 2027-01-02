package dev.farkle.mixin;

import dev.farkle.client.Portrait;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** The picture the game takes of somebody has room for how they sit at a table. */
@Mixin(EntityRenderState.class)
abstract class EntityPictureMixin implements Portrait.Frame {
    @Unique private @Nullable Portrait farkle$portrait;

    @Override
    public @Nullable Portrait farkle$portrait() {
        return farkle$portrait;
    }

    @Override
    public void farkle$portrait(@Nullable Portrait portrait) {
        farkle$portrait = portrait;
    }
}
