package dev.farkle;

import dev.farkle.client.HandPicture;
import dev.farkle.client.HandPictures;
import dev.farkle.client.SettingsScreen;
import dev.farkle.compat.ModelFeatures;
import dev.farkle.table.TableNet;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterPictureInPictureRenderersEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** What only the game itself needs on NeoForge. */
@EventBusSubscriber(modid = FarkleMod.ID, value = Dist.CLIENT)
public final class FarkleNeoForgeClient {
    private FarkleNeoForgeClient() {
    }

    static void start(ModContainer container) {
        // The settings are behind the button in the list of mods.
        container.registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) -> new SettingsScreen(parent));
        TableNet.toServer = news -> ClientPacketDistributor.sendToServer(news);
    }

    @SubscribeEvent
    public static void setUp(FMLClientSetupEvent event) {
        event.enqueueWork(ModelFeatures::register);
    }

    @SubscribeEvent
    public static void registerPictures(RegisterPictureInPictureRenderersEvent event) {
        event.register(HandPicture.class, HandPictures::new);
    }
}
