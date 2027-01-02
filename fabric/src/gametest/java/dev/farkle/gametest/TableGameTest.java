package dev.farkle.gametest;

import dev.farkle.FarkleMod;
import dev.farkle.block.DiceTableBlock;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;

import java.util.List;

public class TableGameTest {
    /** Facing south the clicked block is the north-east quarter, so the table spans x 3..4 and z 3..4. */
    static final BlockPos CLICKED = new BlockPos(4, 2, 3);
    static final BlockPos ORIGIN = new BlockPos(3, 2, 3);

    static BlockPos part(int corner) {
        return ORIGIN.offset(corner & 1, 0, corner >> 1);
    }

    static void floor(GameTestHelper helper, Block block) {
        for (int corner = 0; corner < 4; corner++) helper.setBlock(part(corner).below(), block);
    }

    static InteractionResult place(GameTestHelper helper, ServerPlayer player, Item item) {
        var stack = new ItemStack(item);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos on = helper.absolutePos(CLICKED.below());
        var hit = new BlockHitResult(Vec3.atCenterOf(on).add(0, .5, 0), Direction.UP, on, false);
        return ((BlockItem) item).place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit));
    }

    static void present(GameTestHelper helper, Block block, boolean expected) {
        for (int corner = 0; corner < 4; corner++) {
            helper.assertTrue(helper.getBlockState(part(corner)).is(block) == expected,
                    "corner " + corner + " should " + (expected ? "" : "not ") + "be there");
        }
    }

    /** Whatever corner somebody looks at, the same whole thing is outlined: its four parts and nothing else. */
    @GameTest public void everyCornerOutlinesTheWhole(GameTestHelper helper) {
        for (String name : List.of("dice_table", "dice_board")) {
            var block = (DiceTableBlock) BuiltInRegistries.BLOCK.getValue(FarkleMod.id(name));
            var all = Shapes.empty();
            for (int corner = 0; corner < 4; corner++) {
                var state = block.defaultBlockState().setValue(DiceTableBlock.CORNER, corner);
                all = Shapes.or(all, state.getShape(helper.getLevel(), BlockPos.ZERO).move(corner & 1, 0, corner >> 1));
            }
            for (int corner = 0; corner < 4; corner++) {
                var whole = block.whole(block.defaultBlockState().setValue(DiceTableBlock.CORNER, corner));
                helper.assertFalse(Shapes.joinIsNotEmpty(all, whole.move(corner & 1, 0, corner >> 1), BooleanOp.NOT_SAME),
                        name + ", corner " + corner);
            }
        }
        helper.succeed();
    }

    static void breakEveryCorner(GameTestHelper helper, Block block, Item item) {
        var player = TestPlayers.join(helper, "breaker");
        floor(helper, Blocks.STONE);
        for (GameType mode : new GameType[]{GameType.SURVIVAL, GameType.CREATIVE}) {
            for (int corner = 0; corner < 4; corner++) {
                String when = mode.getName() + ", corner " + corner;
                player.setGameMode(mode);
                helper.assertTrue(place(helper, player, item).consumesAction(), "placed: " + when);
                present(helper, block, true);
                player.gameMode.destroyBlock(helper.absolutePos(part(corner)));
                present(helper, block, false);
                var drops = TestPlayers.dropped(helper, item);
                helper.assertValueEqual(drops.stream().mapToInt(d -> d.getItem().getCount()).sum(),
                        mode == GameType.SURVIVAL ? 1 : 0, "drops: " + when);
                drops.forEach(Entity::discard);
            }
        }
        TestPlayers.leave(player);
        helper.succeed();
    }

    @GameTest
    public void tableDropsOnceInSurvivalAndNeverInCreative(GameTestHelper helper) {
        breakEveryCorner(helper, FarkleMod.DICE_TABLE, FarkleMod.DICE_TABLE_ITEM);
    }

    @GameTest
    public void boardDropsOnceInSurvivalAndNeverInCreative(GameTestHelper helper) {
        breakEveryCorner(helper, FarkleMod.DICE_BOARD, FarkleMod.DICE_BOARD_ITEM);
    }

    @GameTest
    public void boardLiesOnFlatSurfacesOnly(GameTestHelper helper) {
        var player = TestPlayers.join(helper, "placer");
        for (Block good : new Block[]{Blocks.GRASS_BLOCK, Blocks.BARREL, Blocks.OAK_PLANKS}) {
            floor(helper, good);
            helper.setBlock(part(3), good == Blocks.GRASS_BLOCK ? Blocks.SHORT_GRASS : Blocks.AIR);
            helper.assertTrue(place(helper, player, FarkleMod.DICE_BOARD_ITEM).consumesAction(), "should lie on " + good);
            present(helper, FarkleMod.DICE_BOARD, true);
            helper.getLevel().removeBlock(helper.absolutePos(ORIGIN), false);
            present(helper, FarkleMod.DICE_BOARD, false);
        }
        for (Block bad : new Block[]{Blocks.AIR, Blocks.OAK_SLAB, Blocks.CHEST}) {
            floor(helper, Blocks.STONE);
            helper.setBlock(part(2).below(), bad);
            helper.assertFalse(place(helper, player, FarkleMod.DICE_BOARD_ITEM).consumesAction(), "should not lie on " + bad);
            present(helper, FarkleMod.DICE_BOARD, false);
        }
        helper.assertValueEqual(TestPlayers.dropped(helper, FarkleMod.DICE_BOARD_ITEM).size(), 0, "stray boards");
        TestPlayers.leave(player);
        helper.succeed();
    }

    @GameTest
    public void boardFallsWithAnyLostSupport(GameTestHelper helper) {
        var player = TestPlayers.join(helper, "digger");
        for (int corner = 0; corner < 4; corner++) {
            floor(helper, Blocks.BARREL);
            place(helper, player, FarkleMod.DICE_BOARD_ITEM);
            helper.getLevel().removeBlock(helper.absolutePos(part(corner).below()), false);
            present(helper, FarkleMod.DICE_BOARD, false);
            var drops = TestPlayers.dropped(helper, FarkleMod.DICE_BOARD_ITEM);
            helper.assertValueEqual(drops.size(), 1, "boards dropped, corner " + corner);
            drops.forEach(Entity::discard);
        }
        TestPlayers.leave(player);
        helper.succeed();
    }

    private static void sneakClick(GameTestHelper helper, ServerPlayer player, int corner) {
        BlockPos at = helper.absolutePos(part(corner));
        player.setShiftKeyDown(true);
        player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
        player.setShiftKeyDown(false);
    }

    @GameTest
    public void boardCanBeTakenAlong(GameTestHelper helper) {
        var player = TestPlayers.join(helper, "traveller");
        floor(helper, Blocks.STONE);
        var inventory = player.getInventory();
        for (int corner = 0; corner < 4; corner++) {
            place(helper, player, FarkleMod.DICE_BOARD_ITEM);
            inventory.clearContent();
            if (corner == 0) {
                player.setGameMode(GameType.ADVENTURE);
                sneakClick(helper, player, corner);
                present(helper, FarkleMod.DICE_BOARD, true);
                player.setGameMode(GameType.SURVIVAL);
            }
            sneakClick(helper, player, corner);
            present(helper, FarkleMod.DICE_BOARD, false);
            helper.assertValueEqual(inventory.countItem(FarkleMod.DICE_BOARD_ITEM), 1, "boards taken, corner " + corner);
        }
        TestPlayers.leave(player);
        helper.succeed();
    }

    @GameTest
    public void recipesStayDistinct(GameTestHelper helper) {
        var c = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("green_carpet")));
        var p = new ItemStack(Items.BIRCH_PLANKS);
        var s = new ItemStack(Items.STICK);
        var none = ItemStack.EMPTY;
        crafts(helper, FarkleMod.DICE_BOARD_ITEM, c, c, c, p, p, p, none, none, none);
        crafts(helper, FarkleMod.DICE_TABLE_ITEM, c, c, c, p, p, p, s, none, s);
        helper.succeed();
    }

    private static void crafts(GameTestHelper helper, Item result, ItemStack... grid) {
        var input = CraftingInput.of(3, 3, List.of(grid));
        var level = helper.getLevel();
        var made = level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, level)
                .map(r -> r.value().assemble(input)).orElse(ItemStack.EMPTY);
        helper.assertTrue(made.is(result) && made.getCount() == 1, "crafted " + made + " instead of " + result);
    }
}
