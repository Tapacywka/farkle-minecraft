package dev.farkle;

import dev.farkle.block.DiceTableBlockEntity;
import dev.farkle.client.DiceTableRenderer;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Registry;

/** Tells the game who draws the matches on the tables. */
final class TableDrawing {
    private TableDrawing() {
    }

    static void register() {
        BlockEntityRendererProvider<DiceTableBlockEntity, DiceTableRenderer.Picture> drawing = DiceTableRenderer::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, FarkleMod.id("dice_table"), drawing);
    }
}
