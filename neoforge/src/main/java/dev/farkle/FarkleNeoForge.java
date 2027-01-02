package dev.farkle;

import dev.farkle.client.FarkleClient;
import dev.farkle.compat.EasyNpc;
import dev.farkle.compat.PouchSlot;
import dev.farkle.table.Letters;
import dev.farkle.table.TableNet;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.LootTableLoadEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.util.function.BiConsumer;

/** Starts the mod on NeoForge, on servers as well as in the game. */
@Mod(FarkleMod.ID)
public final class FarkleNeoForge {
    /** Only the same versions can talk to each other. */
    private static final String NETWORK = "6";

    public FarkleNeoForge(IEventBus modBus, ModContainer container) {
        FarkleConfig.load(FMLPaths.CONFIGDIR.get());
        if (FMLEnvironment.getDist().isClient()) FarkleNeoForgeClient.start(container);
        modBus.addListener(FarkleNeoForge::register);
        modBus.addListener(FarkleNeoForge::addToCreativeTab);
        modBus.addListener(FarkleNeoForge::registerMessages);
        modBus.addListener(FarkleNeoForge::addPacks);
        NeoForge.EVENT_BUS.addListener(FarkleNeoForge::addDice);
        NeoForge.EVENT_BUS.addListener(FarkleNeoForge::welcome);
        TableNet.toPlayer = PacketDistributor::sendToPlayer;
        EasyNpc.register();
        PouchSlot.find();
        modBus.addListener((FMLCommonSetupEvent event) ->
                event.enqueueWork(() -> PouchSlot.keepInHand(FarkleMod.POUCHES.values())));
    }

    private static void register(RegisterEvent event) {
        event.register(Registries.BLOCK, helper -> FarkleMod.registerBlocks(helper::register));
        event.register(Registries.ITEM, helper -> FarkleMod.registerItems(helper::register));
        event.register(Registries.BLOCK_ENTITY_TYPE, helper -> FarkleMod.registerBlockEntities(helper::register));
    }

    private static void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) FarkleMod.items().forEach(event::accept);
    }

    private static void addPacks(AddPackFindersEvent event) {
        // Players turn the textures on among the resource packs of the game.
        for (String pack : FarkleMod.TEXTURE_PACKS) {
            event.addPackFinders(FarkleMod.id("resourcepacks/" + pack), PackType.CLIENT_RESOURCES,
                    Component.translatable("farkle.pack." + pack), PackSource.BUILT_IN, false, Pack.Position.TOP);
        }
        // Trinkets knows no conditions: with Curios or Accessories, which have the slot too, there would be two of them.
        var mods = ModList.get();
        if (mods.isLoaded("trinkets_updated") && !mods.isLoaded("curios") && !mods.isLoaded("accessories")) {
            event.addPackFinders(FarkleMod.id("resourcepacks/trinkets"), PackType.SERVER_DATA,
                    Component.translatable("farkle.pack.trinkets"), PackSource.BUILT_IN, true, Pack.Position.TOP);
        }
    }

    private static void addDice(LootTableLoadEvent event) {
        DiceLoot.add(event.getName(), pool -> event.getTable().addPool(pool.name("farkle_dice").build()));
    }

    private static void welcome(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) Letters.deliver(player);
    }

    private static void registerMessages(RegisterPayloadHandlersEvent event) {
        TableNet.register(new Messages(event.registrar(NETWORK)));
    }

    private record Messages(PayloadRegistrar registrar) implements TableNet.Channel {
        @Override
        public <T extends CustomPacketPayload> void toServer(CustomPacketPayload.Type<T> type, StreamCodec<ByteBuf, T> codec,
                                                             BiConsumer<ServerPlayer, T> receiver) {
            registrar.playToServer(type, codec, (news, context) -> receiver.accept((ServerPlayer) context.player(), news));
        }

        @Override
        public <T extends CustomPacketPayload> void toClient(CustomPacketPayload.Type<T> type, StreamCodec<ByteBuf, T> codec) {
            registrar.playToClient(type, codec, (news, context) -> FarkleClient.receive(news));
        }
    }
}
