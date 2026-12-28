package dev.farkle.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelReader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The shadow of the game itself, for somebody drawn away from where they are. Shaders that have a better one turn it off. */
@Mixin(EntityRenderDispatcher.class)
public interface EntityShadowMixin {
    @Invoker("renderShadow")
    static void farkle$draw(PoseStack pose, MultiBufferSource buffers, Entity entity, float weight, float partialTick,
                            LevelReader level, float radius) {
        throw new AssertionError();
    }
}
