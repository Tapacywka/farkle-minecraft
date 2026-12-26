package dev.farkle.table;

import dev.farkle.DicePouch;
import dev.farkle.FarkleMod;
import dev.farkle.game.DieKind;
import dev.farkle.game.Stake;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** What players pay for a match and what they get out of it. */
public final class Purse {
    private Purse() {
    }

    public static int emeralds(Player player) {
        return player.getInventory().countItem(Items.EMERALD);
    }

    /** The special dice the player could put on a table, each kind once. */
    public static List<DieKind> dice(Player player) {
        return DicePouch.atTable(player).stream().distinct().sorted().toList();
    }

    /** Whether the player has this on them. */
    public static boolean holds(Player player, Stake stake) {
        List<DieKind> pouch = DicePouch.atTable(player);
        return emeralds(player) >= stake.emeralds() && stake.dice().stream()
                .allMatch(kind -> Collections.frequency(pouch, kind) >= Collections.frequency(stake.dice(), kind));
    }

    /** Takes it from them. They have to have it. */
    public static void take(Player player, Stake stake) {
        if (stake.emeralds() > 0) {
            player.getInventory().clearOrCountMatchingItems(stack -> stack.is(Items.EMERALD), stake.emeralds(),
                    player.inventoryMenu.getCraftSlots());
        }
        stake.dice().forEach(kind -> DicePouch.take(player, kind));
    }

    /** Dice go into the pouch, and what does not fit into the pockets falls to the ground. */
    public static void give(Player player, Stake stake) {
        for (DieKind kind : stake.dice()) {
            if (!DicePouch.put(player, kind)) {
                player.getInventory().placeItemBackInInventory(new ItemStack(FarkleMod.DICE.get(kind)));
            }
        }
        for (ItemStack stack : emeralds(stake)) player.getInventory().placeItemBackInInventory(stack);
    }

    public static void drop(Level level, BlockPos at, Stake stake) {
        for (DieKind kind : stake.dice()) Block.popResource(level, at, new ItemStack(FarkleMod.DICE.get(kind)));
        for (ItemStack stack : emeralds(stake)) Block.popResource(level, at, stack);
    }

    /** All of it in words. */
    public static Component describe(Stake stake) {
        List<Component> parts = new ArrayList<>();
        if (stake.emeralds() > 0) parts.add(some(stake.emeralds(), Items.EMERALD));
        for (DieKind kind : stake.dice().stream().distinct().toList()) {
            parts.add(some(Collections.frequency(stake.dice(), kind), FarkleMod.DICE.get(kind)));
        }
        return ComponentUtils.formatList(parts, Component.literal(", "));
    }

    private static Component some(int count, Item item) {
        return count == 1 ? item.getDescription() : Component.literal(count + " × ").append(item.getDescription());
    }

    private static List<ItemStack> emeralds(Stake stake) {
        List<ItemStack> stacks = new ArrayList<>();
        Item emerald = Items.EMERALD;
        for (int left = stake.emeralds(); left > 0; left -= emerald.getDefaultMaxStackSize()) {
            stacks.add(new ItemStack(emerald, Math.min(left, emerald.getDefaultMaxStackSize())));
        }
        return stacks;
    }
}
