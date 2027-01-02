package dev.farkle;

import dev.farkle.client.DiceTableRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Tells the game who draws the matches on the tables. */
@EventBusSubscriber(modid = FarkleMod.ID, value = Dist.CLIENT)
final class TableDrawing {
    private TableDrawing() {
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(FarkleMod.DICE_TABLE_ENTITY, DiceTableRenderer::new);
    }
}
