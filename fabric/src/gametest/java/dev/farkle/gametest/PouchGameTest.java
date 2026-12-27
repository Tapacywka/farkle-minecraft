package dev.farkle.gametest;

import dev.farkle.DicePouch;
import dev.farkle.FarkleMod;
import dev.farkle.game.DieKind;
import dev.farkle.game.PouchKind;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static dev.farkle.game.DieKind.*;

/** Nothing the player does loses or duplicates a die. */
public class PouchGameTest implements FabricGameTest {
    private static final List<DieKind> FIRST = List.of(LUCKY, WEIGHTED, LUCKY, PIE);
    private static final List<DieKind> SECOND = List.of(ODD, EVEN);

    private static ItemStack pouch(List<DieKind> dice) {
        return pouch(PouchKind.PLAIN, dice);
    }

    private static ItemStack pouch(PouchKind make, List<DieKind> dice) {
        var stack = new ItemStack(FarkleMod.POUCHES.get(make));
        stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(
                dice.stream().map(kind -> new ItemStack(FarkleMod.DICE.get(kind))).toList()));
        return stack;
    }

    private static void holds(GameTestHelper helper, ItemStack stack, List<DieKind> dice, String when) {
        helper.assertTrue(DicePouch.is(stack), when + ": pouch missing, found " + stack);
        helper.assertValueEqual(DicePouch.contents(stack), dice, "contents " + when);
    }

    private static void shiftUse(ServerPlayer player) {
        player.setShiftKeyDown(true);
        player.getMainHandItem().use(player.level(), player, InteractionHand.MAIN_HAND);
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
        helper.assertValueEqual(DicePouch.atTable(back), List.of(), "the pouch in a hand comes first, also an empty one");
        back.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        helper.assertValueEqual(DicePouch.atTable(back), FIRST, "then the first one with dice in it");
        back.getInventory().setItem(1, pouch(PouchKind.END, List.of()));
        helper.assertValueEqual(DicePouch.make(back), PouchKind.PLAIN, "an empty one before that is skipped");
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
    public void dicePourFromOnePouchIntoTheOther(GameTestHelper helper) {
        var player = TestPlayers.join(helper, "mover");
        player.getInventory().selected = 0;
        player.setItemInHand(InteractionHand.MAIN_HAND, pouch(PouchKind.FOREST, List.of()));
        player.setItemInHand(InteractionHand.OFF_HAND, pouch(FIRST));
        shiftUse(player);
        holds(helper, player.getMainHandItem(), FIRST, "with all dice of the other one");
        holds(helper, player.getOffhandItem(), List.of(), "poured out");
        helper.assertValueEqual(DicePouch.make(player), PouchKind.FOREST, "the pouch at the table");

        // There is room for two more.
        var most = new ArrayList<>(Collections.nCopies(DicePouch.CAPACITY - 2, EVEN));
        player.setItemInHand(InteractionHand.MAIN_HAND, pouch(PouchKind.END, most));
        player.setItemInHand(InteractionHand.OFF_HAND, pouch(FIRST));
        for (int time = 0; time < 2; time++) {
            shiftUse(player);
            if (time == 0) most.addAll(FIRST.subList(0, 2));
            holds(helper, player.getMainHandItem(), most, "filled up");
            holds(helper, player.getOffhandItem(), FIRST.subList(2, 4), "with what does not fit");
        }

        // An empty pouch in the other hand is a hand that is taken: nothing comes out.
        player.setItemInHand(InteractionHand.OFF_HAND, pouch(List.of()));
        shiftUse(player);
        holds(helper, player.getOffhandItem(), List.of(), "still empty");
        helper.assertValueEqual(DicePouch.contents(player.getMainHandItem()).size()
                + player.getInventory().countItem(FarkleMod.DICE.get(LUCKY)) + player.getInventory().countItem(FarkleMod.DICE.get(WEIGHTED)),
                DicePouch.CAPACITY, "dice in all");
        TestPlayers.leave(player);
        helper.succeed();
    }

    /** Every set lies where it comes from, about as often as it should, and always empty. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void chestsHoldPouches(GameTestHelper helper) {
        var level = helper.getLevel();
        var params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, helper.absoluteVec(Vec3.ZERO))
                .create(LootContextParamSets.CHEST);
        Map.of("woodland_mansion", PouchKind.FOREST, "underwater_ruin_big", PouchKind.OCEAN, "nether_bridge", PouchKind.NETHER,
                "end_city_treasure", PouchKind.END).forEach((chest, make) -> {
            var table = level.getServer().reloadableRegistries().getLootTable(
                    ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.withDefaultNamespace("chests/" + chest)));
            int found = 0, chests = 2000;
            for (int i = 0; i < chests; i++) for (var stack : table.getRandomItems(params, i)) {
                if (!FarkleMod.items().contains(stack.getItem())) continue;
                helper.assertTrue(DicePouch.is(stack) && DicePouch.make(stack) == make, chest + " holds " + stack);
                holds(helper, stack, List.of(), "in " + chest);
                found++;
            }
            float usual = make == PouchKind.FOREST ? .15f : .1f;
            helper.assertTrue(Math.abs(found / (float) chests - usual) < .03f, found + " in " + chests + " times " + chest);
        });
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
