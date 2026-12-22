package dev.farkle.gametest;

import dev.farkle.DicePouch;
import dev.farkle.FarkleMod;
import dev.farkle.game.DieKind;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;

import java.util.Arrays;
import java.util.List;

import static dev.farkle.game.DieKind.*;

/** A collection takes hours to find, so nothing the player does may lose or duplicate a die. */
public class PouchGameTest implements FabricGameTest {
    private static final List<DieKind> FIRST = List.of(LUCKY, WEIGHTED, LUCKY, PIE);
    private static final List<DieKind> SECOND = List.of(ODD, EVEN);

    private static ItemStack pouch(List<DieKind> dice) {
        var stack = new ItemStack(FarkleMod.POUCH);
        stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(
                dice.stream().map(kind -> new ItemStack(FarkleMod.DICE.get(kind))).toList()));
        return stack;
    }

    private static void holds(GameTestHelper helper, ItemStack stack, List<DieKind> dice, String when) {
        helper.assertTrue(stack.is(FarkleMod.POUCH), when + ": pouch missing, found " + stack);
        helper.assertValueEqual(DicePouch.contents(stack), dice, "contents " + when);
    }

    private static void shiftUse(ServerPlayer player) {
        player.setShiftKeyDown(true);
        FarkleMod.POUCH.use(player.level(), player, InteractionHand.MAIN_HAND);
        player.setShiftKeyDown(false);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void survivesLeavingAndJoining(GameTestHelper helper) {
        var player = TestPlayers.join(helper, "rejoin");
        player.getInventory().setItem(3, pouch(FIRST));
        player.getInventory().setItem(20, pouch(SECOND));
        player.setItemInHand(InteractionHand.OFF_HAND, pouch(List.of()));
        TestPlayers.leave(player);

        var back = TestPlayers.join(helper, player.getGameProfile());
        helper.assertTrue(back != player, "a new player object is expected");
        holds(helper, back.getInventory().getItem(3), FIRST, "after rejoining");
        holds(helper, back.getInventory().getItem(20), SECOND, "after rejoining, second pouch");
        holds(helper, back.getOffhandItem(), List.of(), "after rejoining, empty pouch");
        helper.assertValueEqual(DicePouch.atTable(back), FIRST, "the empty pouch in hand is skipped at the table");
        TestPlayers.leave(back);
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void survivesDeath(GameTestHelper helper) {
        var player = TestPlayers.join(helper, "mortal");
        player.getInventory().setItem(0, pouch(FIRST));
        player.getInventory().setItem(9, pouch(SECOND));
        player.die(player.damageSources().generic());

        var drops = TestPlayers.dropped(helper, FarkleMod.POUCH);
        helper.assertValueEqual(drops.size(), 2, "dropped pouches");
        var alive = player.server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
        helper.assertValueEqual(alive.getInventory().countItem(FarkleMod.POUCH), 0, "pouches kept without the game rule");
        TestPlayers.stand(helper, alive);
        for (var drop : drops) {
            drop.setNoPickUpDelay();
            drop.playerTouch(alive);
        }
        var found = alive.getInventory().items.stream().filter(s -> s.is(FarkleMod.POUCH)).map(DicePouch::contents).toList();
        helper.assertTrue(found.size() == 2 && found.contains(FIRST) && found.contains(SECOND),
                "after picking the pouches up: " + found);
        TestPlayers.leave(alive);
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void fullInventoryKeepsTheDie(GameTestHelper helper) {
        var player = TestPlayers.join(helper, "hoarder");
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.items.size(); i++) inventory.items.set(i, new ItemStack(Items.DIRT, 64));
        inventory.selected = 0;
        inventory.setItem(0, pouch(FIRST));
        shiftUse(player);
        holds(helper, player.getMainHandItem(), FIRST, "with a full inventory");

        // The last die is a pie die: a partly filled stack of those still has room.
        inventory.setItem(5, new ItemStack(FarkleMod.DICE.get(PIE), 63));
        shiftUse(player);
        holds(helper, player.getMainHandItem(), FIRST.subList(0, 3), "after topping up a stack");
        helper.assertValueEqual(inventory.getItem(5).getCount(), 64, "stack size");
        shiftUse(player);
        holds(helper, player.getMainHandItem(), FIRST.subList(0, 3), "with the stack full again");
        TestPlayers.leave(player);
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pouchesStaySeparate(GameTestHelper helper) {
        var player = TestPlayers.join(helper, "collector");
        var inventory = player.getInventory();
        inventory.selected = 0;
        inventory.setItem(0, pouch(FIRST));
        inventory.setItem(1, pouch(SECOND));
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(FarkleMod.DICE.get(FAVOURABLE), 2));
        shiftUse(player);
        holds(helper, inventory.getItem(0), List.of(LUCKY, WEIGHTED, LUCKY, PIE, FAVOURABLE), "after storing");
        holds(helper, inventory.getItem(1), SECOND, "in the untouched pouch");
        helper.assertValueEqual(player.getOffhandItem().getCount(), 1, "dice left in the other hand");
        helper.assertFalse(ItemStack.isSameItemSameComponents(inventory.getItem(0), inventory.getItem(1)),
                "different pouches must not merge");
        inventory.selected = 1;
        helper.assertValueEqual(DicePouch.atTable(player), SECOND, "the pouch in hand comes first");
        TestPlayers.leave(player);
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void fullPouchRefusesAnotherDie(GameTestHelper helper) {
        var player = TestPlayers.join(helper, "packer");
        var kinds = new DieKind[DicePouch.CAPACITY];
        Arrays.fill(kinds, EVEN);
        player.getInventory().selected = 0;
        player.getInventory().setItem(0, pouch(List.of(kinds)));
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(FarkleMod.DICE.get(WEIGHTED)));
        shiftUse(player);
        holds(helper, player.getMainHandItem(), List.of(kinds), "when full");
        helper.assertValueEqual(player.getOffhandItem().getCount(), 1, "the refused die");
        TestPlayers.leave(player);
        helper.succeed();
    }
}
