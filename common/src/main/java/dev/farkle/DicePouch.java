package dev.farkle;

import dev.farkle.client.FarkleClient;
import dev.farkle.game.DieKind;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** The pouch in the hand: looked into with a use, and with sneaking a die goes in or comes out. */
public final class DicePouch extends Item {
    public static final int CAPACITY = 18;

    DicePouch() {
        super(new Properties().stacksTo(1).component(DataComponents.CONTAINER, ItemContainerContents.EMPTY));
    }

    public static @Nullable DieKind kind(ItemStack stack) {
        for (var entry : FarkleMod.DICE.entrySet()) if (stack.is(entry.getValue())) return entry.getKey();
        return null;
    }

    public static List<DieKind> contents(ItemStack pouch) {
        return pouch.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).stream()
                .map(DicePouch::kind).filter(Objects::nonNull).limit(CAPACITY).toList();
    }

    public static List<DieKind> atTable(Player player) {
        var inventory = player.getInventory();
        for (int i = -2; i < inventory.getContainerSize(); i++) {
            var stack = switch (i) {
                case -2 -> player.getMainHandItem();
                case -1 -> player.getOffhandItem();
                default -> inventory.getItem(i);
            };
            if (stack.is(FarkleMod.POUCH)) {
                var dice = contents(stack);
                if (!dice.isEmpty()) return dice;
            }
        }
        return List.of();
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack bag = player.getItemInHand(hand);
        if (!player.isShiftKeyDown()) {
            if (level.isClientSide) FarkleClient.inspectPouch(hand);
        } else if (!level.isClientSide) {
            ItemStack other = player.getItemInHand(hand == InteractionHand.MAIN_HAND
                    ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
            var slots = new ArrayList<>(bag.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY)
                    .stream().filter(s -> !s.isEmpty()).toList());
            if (other.isEmpty() && !slots.isEmpty()) {
                var inventory = player.getInventory();
                ItemStack die = slots.getLast();
                // A full inventory takes nothing, in creative mode as well.
                if (inventory.getFreeSlot() < 0 && inventory.getSlotWithRemainingSpace(die) < 0) {
                    player.displayClientMessage(Component.translatable("farkle.pouch.no_space"), true);
                    return InteractionResultHolder.fail(bag);
                }
                if (!inventory.add(die.copyWithCount(1))) return InteractionResultHolder.fail(bag);
                if (die.getCount() == 1) slots.removeLast();
                else slots.set(slots.size() - 1, die.copyWithCount(die.getCount() - 1));
            } else if (kind(other) != null && slots.size() < CAPACITY) {
                slots.add(other.split(1));
            } else if (kind(other) != null) {
                player.displayClientMessage(Component.translatable("farkle.pouch.at_capacity"), true);
                return InteractionResultHolder.fail(bag);
            } else {
                player.displayClientMessage(Component.translatable("farkle.pouch.instructions"), true);
                return InteractionResultHolder.fail(bag);
            }
            bag.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(slots));
            player.displayClientMessage(Component.literal(slots.size() + " / " + CAPACITY), true);
        }
        return InteractionResultHolder.sidedSuccess(bag, level.isClientSide);
    }
}
