package dev.farkle;

import dev.farkle.client.FarkleClient;
import dev.farkle.compat.PouchSlot;
import dev.farkle.game.DieKind;
import dev.farkle.game.PouchKind;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** The pouch in the hand: looked into with a use, and with sneaking dice go in or one comes out. */
public final class DicePouch extends Item {
    public static final int CAPACITY = 18;
    private final PouchKind make;

    DicePouch(PouchKind make, Properties properties) {
        super(properties.stacksTo(1).component(DataComponents.CONTAINER, ItemContainerContents.EMPTY)
                .component(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT.withHidden(DataComponents.CONTAINER, true)));
        this.make = make;
    }

    public static boolean is(ItemStack stack) {
        return stack.getItem() instanceof DicePouch;
    }

    /** The make of this pouch; whatever else it is counts as an ordinary one. */
    public static PouchKind make(ItemStack stack) {
        return stack.getItem() instanceof DicePouch pouch ? pouch.make : PouchKind.PLAIN;
    }

    /** The make of the pouch this player uses at tables, as everybody sees it, and of their cup. */
    public static PouchKind make(Player player) {
        return make(seen(player));
    }

    /** The same, or nothing when they have no pouch at all. */
    public static Optional<PouchKind> carried(Player player) {
        ItemStack bag = seen(player);
        return bag.isEmpty() ? Optional.empty() : Optional.of(make(bag));
    }

    /** One that is worn may have another one over it for its looks. */
    private static ItemStack seen(Player player) {
        var worn = PouchSlot.of(player);
        return is(worn.pouch()) && is(worn.look()) ? worn.look() : used(player);
    }

    public static @Nullable DieKind kind(ItemStack stack) {
        for (var entry : FarkleMod.DICE.entrySet()) if (stack.is(entry.getValue())) return entry.getKey();
        return null;
    }

    public static List<DieKind> contents(ItemStack pouch) {
        return pouch.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItemCopyStream()
                .map(DicePouch::kind).filter(Objects::nonNull).limit(CAPACITY).toList();
    }

    /**
     * The pouch that is used at a table: the one that is worn, else the one in a hand, whatever is in it. Without those it is
     * the first one with dice in it, or an empty one if there is no other.
     */
    private static ItemStack used(Player player) {
        for (var stack : List.of(PouchSlot.of(player).pouch(), player.getMainHandItem(), player.getOffhandItem())) {
            if (is(stack)) return stack;
        }
        var inventory = player.getInventory();
        ItemStack empty = ItemStack.EMPTY;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var stack = inventory.getItem(i);
            if (!is(stack)) continue;
            if (!contents(stack).isEmpty()) return stack;
            if (empty.isEmpty()) empty = stack;
        }
        return empty;
    }

    public static List<DieKind> atTable(Player player) {
        return contents(used(player));
    }

    /** The dice that are left for a match when one of this kind lies on the table as a stake. */
    public static List<DieKind> atTable(Player player, @Nullable DieKind staked) {
        List<DieKind> dice = new ArrayList<>(atTable(player));
        dice.remove(staked);
        return dice;
    }

    /** One die of this kind leaves the pouch the player uses at tables. */
    public static boolean take(Player player, DieKind kind) {
        ItemStack bag = used(player);
        var slots = slots(bag);
        for (int i = 0; i < slots.size(); i++) {
            ItemStack die = slots.get(i);
            if (kind(die) != kind) continue;
            if (die.getCount() == 1) slots.remove(i);
            else slots.set(i, die.copyWithCount(die.getCount() - 1));
            bag.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(slots));
            return true;
        }
        return false;
    }

    /** Puts a die into that pouch, if there is one with room for it. */
    public static boolean put(Player player, DieKind kind) {
        ItemStack bag = used(player);
        var slots = slots(bag);
        if (bag.isEmpty() || slots.size() >= CAPACITY) return false;
        slots.add(new ItemStack(FarkleMod.DICE.get(kind)));
        bag.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(slots));
        return true;
    }

    private static List<ItemStack> slots(ItemStack bag) {
        return new ArrayList<>(bag.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY)
                .nonEmptyItemCopyStream().toList());
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack bag = player.getItemInHand(hand);
        if (!player.isShiftKeyDown()) {
            if (level.isClientSide()) FarkleClient.inspectPouch(hand);
        } else if (!level.isClientSide()) {
            ItemStack other = player.getItemInHand(hand == InteractionHand.MAIN_HAND
                    ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
            var slots = slots(bag);
            if (other.isEmpty() && !slots.isEmpty()) {
                var inventory = player.getInventory();
                ItemStack die = slots.getLast();
                // A full inventory takes nothing, in creative mode as well.
                if (inventory.getFreeSlot() < 0 && inventory.getSlotWithRemainingSpace(die) < 0) {
                    player.sendOverlayMessage(Component.translatable("farkle.pouch.no_space"));
                    return InteractionResult.FAIL;
                }
                if (!inventory.add(die.copyWithCount(1))) return InteractionResult.FAIL;
                if (die.getCount() == 1) slots.removeLast();
                else slots.set(slots.size() - 1, die.copyWithCount(die.getCount() - 1));
            } else if (kind(other) != null && slots.size() < CAPACITY) {
                slots.add(other.split(1));
            } else if (is(other) && slots.size() < CAPACITY && !contents(other).isEmpty()) {
                // From one pouch into the other, as many as there is room for.
                var poured = slots(other);
                while (!poured.isEmpty() && slots.size() < CAPACITY) slots.add(poured.removeFirst());
                other.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(poured));
            } else if (kind(other) != null || is(other) && !contents(other).isEmpty()) {
                player.sendOverlayMessage(Component.translatable("farkle.pouch.at_capacity"));
                return InteractionResult.FAIL;
            } else {
                player.sendOverlayMessage(Component.translatable("farkle.pouch.instructions"));
                return InteractionResult.FAIL;
            }
            bag.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(slots));
            player.sendOverlayMessage(Component.literal(slots.size() + " / " + CAPACITY));
        }
        return InteractionResult.SUCCESS;
    }
}
