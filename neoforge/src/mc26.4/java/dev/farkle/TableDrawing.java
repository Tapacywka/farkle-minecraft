package dev.farkle;

import dev.farkle.block.DiceTableBlockEntity;
import dev.farkle.client.DiceTableRenderer;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/** Tells the game who draws the matches on the tables. */
@EventBusSubscriber(modid = FarkleMod.ID, value = Dist.CLIENT)
final class TableDrawing {
    private TableDrawing() {
    }

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        BlockEntityRendererProvider<DiceTableBlockEntity, DiceTableRenderer.Picture> drawing = DiceTableRenderer::new;
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, FarkleMod.id("dice_table"), () -> drawing);
    }
}
