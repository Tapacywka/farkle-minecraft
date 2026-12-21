package dev.farkle;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@Mod(Constants.MOD_ID)
public class FarkleNeoForge {

    public FarkleNeoForge(IEventBus modBus) {
        modBus.addListener(FarkleNeoForge::register);
        modBus.addListener(FarkleNeoForge::addToCreativeTab);
    }

    private static void register(RegisterEvent event) {
        event.register(Registries.BLOCK, helper -> FarkleMod.registerBlocks(helper::register));
        event.register(Registries.ITEM, helper -> FarkleMod.registerItems(helper::register));
        event.register(Registries.BLOCK_ENTITY_TYPE, helper -> FarkleMod.registerBlockEntities(helper::register));
    }

    private static void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(FarkleMod.DICE_TABLE_ITEM);
        }
    }
}
