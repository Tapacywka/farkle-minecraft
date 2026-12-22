package dev.farkle;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.CreativeModeTabs;

public class FarkleFabric implements ModInitializer {

    @Override
    public void onInitialize() {
        FarkleMod.registerBlocks((id, block) -> Registry.register(BuiltInRegistries.BLOCK, id, block));
        FarkleMod.registerItems((id, item) -> Registry.register(BuiltInRegistries.ITEM, id, item));
        FarkleMod.registerBlockEntities((id, type) -> Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id, type));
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
