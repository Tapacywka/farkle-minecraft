package dev.farkle;

import dev.farkle.block.DiceBoardBlock;
import dev.farkle.block.DiceTableBlock;
import dev.farkle.block.DiceTableBlockEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

import java.util.function.BiConsumer;

/** Content shared by both loaders. Each loader calls the register methods in its own registration phase. */
public final class FarkleMod {

    public static Block DICE_TABLE;
    public static Item DICE_TABLE_ITEM;
    public static Block DICE_BOARD;
    public static Item DICE_BOARD_ITEM;
    public static Item POUCH;
    public static final java.util.Map<dev.farkle.game.DieKind, Item> DICE =
            new java.util.EnumMap<>(dev.farkle.game.DieKind.class);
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
        DICE_BOARD = new DiceBoardBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_PLANKS).noOcclusion()
                .strength(0.6f).pushReaction(PushReaction.DESTROY));
        registry.accept(id("dice_board"), DICE_BOARD);
    }

    public static void registerItems(BiConsumer<ResourceLocation, Item> registry) {
        DICE_TABLE_ITEM = new BlockItem(DICE_TABLE, new Item.Properties());
        registry.accept(id("dice_table"), DICE_TABLE_ITEM);
        DICE_BOARD_ITEM = new BlockItem(DICE_BOARD, new Item.Properties());
        registry.accept(id("dice_board"), DICE_BOARD_ITEM);
        POUCH = new DicePouch();
        registry.accept(id("dice_pouch"), POUCH);
        for (var kind : dev.farkle.game.DieKind.values()) {
            if (kind == dev.farkle.game.DieKind.ORDINARY) continue;
            Item die = new Item(new Item.Properties());
            DICE.put(kind, die);
            registry.accept(id(kind.id()), die);
        }
    }

    public static void registerBlockEntities(BiConsumer<ResourceLocation, BlockEntityType<?>> registry) {
        DICE_TABLE_ENTITY = BlockEntityType.Builder.of(DiceTableBlockEntity::new, DICE_TABLE, DICE_BOARD).build(null);
        registry.accept(id("dice_table"), DICE_TABLE_ENTITY);
    }
}
