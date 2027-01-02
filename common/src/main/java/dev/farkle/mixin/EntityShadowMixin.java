package dev.farkle.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Works out the shadow of the game itself, for somebody drawn away from where they are. */
@Mixin(EntityRenderer.class)
public interface EntityShadowMixin {
    @Invoker("extractShadow")
    void farkle$shade(EntityRenderState picture, Minecraft game, Level level);
}
