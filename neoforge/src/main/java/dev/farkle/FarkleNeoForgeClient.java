package dev.farkle;

import dev.farkle.client.DiceTableRenderer;
import dev.farkle.client.SettingsScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/** What only the game itself needs on NeoForge. */
@EventBusSubscriber(modid = FarkleMod.ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class FarkleNeoForgeClient {
    /** Puts the settings behind the button in the list of mods. */
    static void offerSettings(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) -> new SettingsScreen(parent));
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(FarkleMod.DICE_TABLE_ENTITY, DiceTableRenderer::new);
    }
}
