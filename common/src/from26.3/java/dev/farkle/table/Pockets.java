package dev.farkle.table;

import net.minecraft.util.Prediction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.function.Predicate;

/** What goes into the inventory of a player and comes out of it, on the server. */
public final class Pockets {
    private Pockets() {
    }

    /** What does not fit falls to the ground. */
    public static void give(Player player, ItemStack stack) {
        player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
    }

    static void take(Player player, Predicate<ItemStack> what, int count) {
        player.getInventory().clearOrCountMatchingItems(what, false, count, player.inventoryMenu.getCraftSlots());
    }
}
