package dev.farkle;

import dev.farkle.compat.EasyNpc;
import dev.farkle.table.TableNet;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.CreativeModeTabs;

public class FarkleFabric implements ModInitializer {

    @Override
    public void onInitialize() {
        FarkleMod.registerBlocks((id, block) -> Registry.register(BuiltInRegistries.BLOCK, id, block));
        FarkleMod.registerItems((id, item) -> Registry.register(BuiltInRegistries.ITEM, id, item));
        FarkleMod.registerBlockEntities((id, type) -> Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id, type));
        PayloadTypeRegistry.playC2S().register(TableNet.Request.TYPE, TableNet.Request.CODEC);
        PayloadTypeRegistry.playC2S().register(TableNet.Handle.TYPE, TableNet.Handle.CODEC);
        PayloadTypeRegistry.playC2S().register(TableNet.Inspect.TYPE, TableNet.Inspect.CODEC);
        PayloadTypeRegistry.playS2C().register(TableNet.Look.TYPE, TableNet.Look.CODEC);
        PayloadTypeRegistry.playS2C().register(TableNet.State.TYPE, TableNet.State.CODEC);
        PayloadTypeRegistry.playS2C().register(TableNet.Steps.TYPE, TableNet.Steps.CODEC);
        PayloadTypeRegistry.playS2C().register(TableNet.Around.TYPE, TableNet.Around.CODEC);
        PayloadTypeRegistry.playS2C().register(TableNet.Pick.TYPE, TableNet.Pick.CODEC);
        PayloadTypeRegistry.playS2C().register(TableNet.Watch.TYPE, TableNet.Watch.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(TableNet.Request.TYPE,
                (request, context) -> TableNet.receive(context.player(), request));
        ServerPlayNetworking.registerGlobalReceiver(TableNet.Handle.TYPE,
                (handle, context) -> TableNet.receive(context.player(), handle));
        ServerPlayNetworking.registerGlobalReceiver(TableNet.Inspect.TYPE,
                (inspect, context) -> TableNet.receive(context.player(), inspect));
        TableNet.toPlayer = ServerPlayNetworking::send;
        EasyNpc.register();
        LootTableEvents.MODIFY.register((key, table, source, registries) -> {
            if (source.isBuiltin()) DiceLoot.add(key.location(), table::withPool);
        });
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(entries -> {
            entries.accept(FarkleMod.DICE_TABLE_ITEM);
            entries.accept(FarkleMod.DICE_BOARD_ITEM);
            entries.accept(FarkleMod.POUCH);
            FarkleMod.DICE.values().forEach(entries::accept);
        });
    }
}
