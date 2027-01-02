package dev.farkle;

import dev.farkle.compat.EasyNpc;
import dev.farkle.compat.PouchSlot;
import dev.farkle.table.Letters;
import dev.farkle.table.TableNet;
import io.netty.buffer.ByteBuf;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTabs;

import java.util.function.BiConsumer;

/** Starts the mod on Fabric, on servers as well as in the game. */
public final class FarkleFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        FarkleConfig.load(FabricLoader.getInstance().getConfigDir());
        FarkleMod.registerBlocks((id, block) -> Registry.register(BuiltInRegistries.BLOCK, id, block));
        FarkleMod.registerItems((id, item) -> Registry.register(BuiltInRegistries.ITEM, id, item));
        FarkleMod.registerBlockEntities((id, type) -> Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id, type));
        TableNet.register(new Messages());
        TableNet.toPlayer = ServerPlayNetworking::send;
        EasyNpc.register();
        PouchSlot.find();
        PouchSlot.keepInHand(FarkleMod.POUCHES.values());
        // Trinkets knows no conditions: with Accessories, which has the slot itself, there would be two of them.
        var loader = FabricLoader.getInstance();
        if (loader.isModLoaded("trinkets_updated") && !loader.isModLoaded("accessories")) {
            ResourceLoader.registerBuiltinPack(FarkleMod.id("trinkets"),
                    loader.getModContainer(FarkleMod.ID).orElseThrow(), Component.translatable("farkle.pack.trinkets"),
                    PackActivationType.ALWAYS_ENABLED);
        }
        ServerPlayConnectionEvents.JOIN.register((connection, sender, server) -> Letters.deliver(connection.player));
        LootTableEvents.MODIFY.register((key, table, source, registries) -> {
            if (source.isBuiltin()) DiceLoot.add(key.identifier(), table::withPool);
        });
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS)
                .register(entries -> FarkleMod.items().forEach(entries::accept));
    }

    private static final class Messages implements TableNet.Channel {
        @Override
        public <T extends CustomPacketPayload> void toServer(CustomPacketPayload.Type<T> type, StreamCodec<ByteBuf, T> codec,
                                                             BiConsumer<ServerPlayer, T> receiver) {
            PayloadTypeRegistry.serverboundPlay().register(type, codec);
            ServerPlayNetworking.registerGlobalReceiver(type, (news, context) -> receiver.accept(context.player(), news));
        }

        @Override
        public <T extends CustomPacketPayload> void toClient(CustomPacketPayload.Type<T> type, StreamCodec<ByteBuf, T> codec) {
            PayloadTypeRegistry.clientboundPlay().register(type, codec);
        }
    }
}
