package dev.farkle;

import dev.farkle.client.DiceTableRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;

/** Tells the game who draws the matches on the tables. */
final class TableDrawing {
    private TableDrawing() {
    }

    static void register() {
        BlockEntityRenderers.register(FarkleMod.DICE_TABLE_ENTITY, DiceTableRenderer::new);
    }
}
