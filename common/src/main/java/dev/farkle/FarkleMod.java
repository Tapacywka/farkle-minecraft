package dev.farkle;

import dev.farkle.block.DiceTableBlock;
import dev.farkle.block.DiceTableBlockEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;

import java.util.function.BiConsumer;

/** Content shared by both loaders. Each loader calls the register methods in its own registration phase. */
public final class FarkleMod {

    public static Block DICE_TABLE;
    public static Item DICE_TABLE_ITEM;
    public static BlockEntityType<DiceTableBlockEntity> DICE_TABLE_ENTITY;

    private FarkleMod() {
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, path);
    }

    // Objects are created here, not in static fields: NeoForge only allows it while its registries are open.
    public static void registerBlocks(BiConsumer<ResourceLocation, Block> registry) {
        DICE_TABLE = new DiceTableBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_PLANKS).noOcclusion());
        registry.accept(id("dice_table"), DICE_TABLE);
    }

    public static void registerItems(BiConsumer<ResourceLocation, Item> registry) {
        DICE_TABLE_ITEM = new BlockItem(DICE_TABLE, new Item.Properties());
        registry.accept(id("dice_table"), DICE_TABLE_ITEM);
    }

    public static void registerBlockEntities(BiConsumer<ResourceLocation, BlockEntityType<?>> registry) {
        DICE_TABLE_ENTITY = BlockEntityType.Builder.of(DiceTableBlockEntity::new, DICE_TABLE).build(null);
        registry.accept(id("dice_table"), DICE_TABLE_ENTITY);
    }
}
