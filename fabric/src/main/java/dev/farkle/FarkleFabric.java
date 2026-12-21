package dev.farkle;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.CreativeModeTabs;

public class FarkleFabric implements ModInitializer {

    @Override
    public void onInitialize() {
        FarkleMod.registerBlocks((id, block) -> Registry.register(BuiltInRegistries.BLOCK, id, block));
        FarkleMod.registerItems((id, item) -> Registry.register(BuiltInRegistries.ITEM, id, item));
        FarkleMod.registerBlockEntities((id, type) -> Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id, type));
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(entries -> entries.accept(FarkleMod.DICE_TABLE_ITEM));
    }
}
