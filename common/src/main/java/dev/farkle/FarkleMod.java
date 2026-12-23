package dev.farkle;

import dev.farkle.block.DiceBoardBlock;
import dev.farkle.block.DiceTableBlock;
import dev.farkle.block.DiceTableBlockEntity;
import dev.farkle.game.DieKind;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/** The content of the mod. Each loader calls the register methods in its own registration phase. */
public final class FarkleMod {
    public static final String ID = "farkle";
    public static final Logger LOG = LoggerFactory.getLogger("Farkle");
    public static Block DICE_TABLE;
    public static Item DICE_TABLE_ITEM;
    public static Block DICE_BOARD;
    public static Item DICE_BOARD_ITEM;
    public static Item POUCH;
    public static final Map<DieKind, Item> DICE = new EnumMap<>(DieKind.class);
    public static BlockEntityType<DiceTableBlockEntity> DICE_TABLE_ENTITY;

    private FarkleMod() {
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }

    /** Everything one can hold, in the order of the creative menu. */
    public static List<Item> items() {
        List<Item> items = new ArrayList<>(List.of(DICE_TABLE_ITEM, DICE_BOARD_ITEM, POUCH));
        items.addAll(DICE.values());
        return items;
    }

    // Called while the registries are open.
    public static void registerBlocks(BiConsumer<ResourceLocation, Block> registry) {
        DICE_TABLE = new DiceTableBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_PLANKS).noOcclusion());
        registry.accept(id("dice_table"), DICE_TABLE);
        DICE_BOARD = new DiceBoardBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_PLANKS).noOcclusion()
                .strength(.6f).pushReaction(PushReaction.DESTROY));
        registry.accept(id("dice_board"), DICE_BOARD);
    }

    public static void registerItems(BiConsumer<ResourceLocation, Item> registry) {
        DICE_TABLE_ITEM = new BlockItem(DICE_TABLE, new Item.Properties());
        registry.accept(id("dice_table"), DICE_TABLE_ITEM);
        DICE_BOARD_ITEM = new BlockItem(DICE_BOARD, new Item.Properties());
        registry.accept(id("dice_board"), DICE_BOARD_ITEM);
        POUCH = new DicePouch();
        registry.accept(id("dice_pouch"), POUCH);
        for (var kind : DieKind.values()) {
            if (kind == DieKind.ORDINARY) continue;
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
