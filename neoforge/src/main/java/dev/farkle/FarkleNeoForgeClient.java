package dev.farkle;

import dev.farkle.client.DiceTableRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** What only the game itself needs on NeoForge. */
@EventBusSubscriber(modid = FarkleMod.ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class FarkleNeoForgeClient {
    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(FarkleMod.DICE_TABLE_ENTITY, DiceTableRenderer::new);
    }
}
