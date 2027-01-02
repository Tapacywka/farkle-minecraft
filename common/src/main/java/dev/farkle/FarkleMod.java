package dev.farkle;

import dev.farkle.block.DiceBoardBlock;
import dev.farkle.block.DiceTableBlock;
import dev.farkle.block.DiceTableBlockEntity;
import dev.farkle.game.DieKind;
import dev.farkle.game.PouchKind;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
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
import java.util.Set;
import java.util.function.BiConsumer;

/** The content of the mod. Each loader calls the register methods in its own registration phase. */
public final class FarkleMod {
    public static final String ID = "farkle";
    public static final Logger LOG = LoggerFactory.getLogger("Farkle");
    /** Textures with finer and with larger pixels, for those who like them better than the ones of the game. */
    public static final List<String> TEXTURE_PACKS = List.of("32x", "8x");
    public static Block DICE_TABLE;
    public static Item DICE_TABLE_ITEM;
    public static Block DICE_BOARD;
    public static Item DICE_BOARD_ITEM;
    /** The ordinary one of all the pouches. */
    public static Item POUCH;
    public static final Map<PouchKind, Item> POUCHES = new EnumMap<>(PouchKind.class);
    public static final Map<DieKind, Item> DICE = new EnumMap<>(DieKind.class);
    public static BlockEntityType<DiceTableBlockEntity> DICE_TABLE_ENTITY;

    private FarkleMod() {
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(ID, path);
    }

    /** Everything one can hold, in the order of the creative menu. */
    public static List<Item> items() {
        List<Item> items = new ArrayList<>(List.of(DICE_TABLE_ITEM, DICE_BOARD_ITEM));
        items.addAll(POUCHES.values());
        items.addAll(DICE.values());
        return items;
    }

    // Called while the registries are open.
    public static void registerBlocks(BiConsumer<Identifier, Block> registry) {
        DICE_TABLE = new DiceTableBlock(planks("dice_table"));
        registry.accept(id("dice_table"), DICE_TABLE);
        DICE_BOARD = new DiceBoardBlock(planks("dice_board").strength(.6f).pushReaction(PushReaction.DESTROY));
        registry.accept(id("dice_board"), DICE_BOARD);
    }

    private static BlockBehaviour.Properties planks(String name) {
        return BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_PLANKS).setId(ResourceKey.create(Registries.BLOCK, id(name))).noOcclusion();
    }

    private static Item.Properties item(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name)));
    }

    public static void registerItems(BiConsumer<Identifier, Item> registry) {
        DICE_TABLE_ITEM = new BlockItem(DICE_TABLE, item("dice_table").useBlockDescriptionPrefix());
        registry.accept(id("dice_table"), DICE_TABLE_ITEM);
        DICE_BOARD_ITEM = new BlockItem(DICE_BOARD, item("dice_board").useBlockDescriptionPrefix());
        registry.accept(id("dice_board"), DICE_BOARD_ITEM);
        for (var kind : PouchKind.values()) {
            Item pouch = new DicePouch(kind, item(kind.id()));
            POUCHES.put(kind, pouch);
            registry.accept(id(kind.id()), pouch);
        }
        POUCH = POUCHES.get(PouchKind.PLAIN);
        for (var kind : DieKind.values()) {
            if (kind == DieKind.ORDINARY) continue;
            Item die = new Item(item(kind.id()));
            DICE.put(kind, die);
            registry.accept(id(kind.id()), die);
        }
    }

    public static void registerBlockEntities(BiConsumer<Identifier, BlockEntityType<?>> registry) {
        DICE_TABLE_ENTITY = new BlockEntityType<>(DiceTableBlockEntity::new, Set.of(DICE_TABLE, DICE_BOARD));
        registry.accept(id("dice_table"), DICE_TABLE_ENTITY);
    }
}
