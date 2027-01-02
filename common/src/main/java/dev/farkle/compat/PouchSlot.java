package dev.farkle.compat;

import dev.farkle.DicePouch;
import dev.farkle.FarkleMod;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/**
 * The slot for a dice pouch that Accessories, Trinkets or Curios give a player. These mods are found by name, and whatever
 * they know about the slot itself is in the data files of this one. With Accessories the slots of the others are not used:
 * it can take their place.
 */
public final class PouchSlot {
    /**
     * @param pouch the one that is used
     * @param look  the one that is to be seen: with Accessories another one may be there for its looks only
     * @param shown false when its owner does not want others to see it
     */
    public record Worn(ItemStack pouch, ItemStack look, boolean shown) {
        public static final Worn NOTHING = new Worn(ItemStack.EMPTY, ItemStack.EMPTY, false);
    }

    private interface Source {
        Worn of(Player player) throws ReflectiveOperationException;
    }

    private static final Predicate<ItemStack> POUCH = DicePouch::is;
    private static Source source = player -> Worn.NOTHING;

    private PouchSlot() {
    }

    /** Looks for one of the mods. Does nothing without them. */
    public static void find() {
        for (var name : List.<Named>of(PouchSlot::accessories, PouchSlot::curios, PouchSlot::trinkets)) {
            try {
                source = name.find();
                return;
            } catch (ClassNotFoundException absent) {
                // Not installed.
            } catch (ReflectiveOperationException | LinkageError e) {
                FarkleMod.LOG.warn("There is a mod with slots for things to wear, but a dice pouch cannot be found in them", e);
            }
        }
    }

    private interface Named {
        Source find() throws ReflectiveOperationException;
    }

    private static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(name, true, PouchSlot.class.getClassLoader());
    }

    /** What this player wears in that slot. */
    public static Worn of(Player player) {
        try {
            return source.of(player);
        } catch (ReflectiveOperationException | RuntimeException e) {
            FarkleMod.LOG.warn("Dice pouches that are worn are not used any more", e);
            source = other -> Worn.NOTHING;
            return Worn.NOTHING;
        }
    }

    private static Source accessories() throws ReflectiveOperationException {
        String api = "io.wispforest.accessories.api.";
        Method slots = type(api + "AccessoriesCapability").getMethod("get", LivingEntity.class);
        Class<?> which = type(api + "EquipmentChecking");
        Object real = which.getField("ACCESSORIES_ONLY").get(null), visible = which.getField("COSMETICALLY_OVERRIDABLE").get(null);
        Method first = slots.getReturnType().getMethod("getFirstEquipped", Predicate.class, which);
        Method stack = first.getReturnType().getMethod("stack"), place = first.getReturnType().getMethod("reference");
        Method container = place.getReturnType().getMethod("slotContainer"), index = place.getReturnType().getMethod("slot");
        Method shown = container.getReturnType().getMethod("shouldRender", int.class);
        return player -> {
            Object all = slots.invoke(null, player);
            if (all == null) return Worn.NOTHING;
            Object found = first.invoke(all, POUCH, real), look = first.invoke(all, POUCH, visible);
            var pouch = found == null ? ItemStack.EMPTY : (ItemStack) stack.invoke(found);
            if (look == null) return new Worn(pouch, pouch, false);
            Object at = place.invoke(look), box = container.invoke(at);
            return new Worn(pouch, (ItemStack) stack.invoke(look), box == null || (boolean) shown.invoke(box, index.invoke(at)));
        };
    }

    /** Accessories would put on whatever is used. A pouch in the hand is looked into, and with sneaking dice go in. */
    public static void keepInHand(Iterable<Item> pouches) {
        String api = "io.wispforest.accessories.api.";
        try {
            Class<?> accessory = type(api + "Accessory");
            Object calm = Proxy.newProxyInstance(accessory.getClassLoader(), new Class<?>[]{accessory},
                    (self, method, args) -> switch (method.getName()) {
                case "canEquipFromUse" -> false;
                case "equals" -> self == args[0];
                case "hashCode" -> System.identityHashCode(self);
                case "toString" -> "farkle:pouch";
                default -> InvocationHandler.invokeDefault(self, method, args);
            });
            Method register = type(api + "AccessoriesAPI").getMethod("registerAccessory", Item.class, accessory);
            for (Item pouch : pouches) register.invoke(null, pouch, calm);
        } catch (ClassNotFoundException absent) {
            // Not installed.
        } catch (ReflectiveOperationException | LinkageError e) {
            FarkleMod.LOG.warn("Accessories may put on a dice pouch that is used", e);
        }
    }

    /** Trinkets Updated, which has taken over from Trinkets and runs on both loaders. */
    private static Source trinkets() throws ReflectiveOperationException {
        String api = "eu.pb4.trinkets.api.";
        Method slots = type(api + "TrinketsApi").getMethod("getAttachment", LivingEntity.class);
        Class<?> attachment = type(api + "TrinketAttachment"), access = type(api + "TrinketSlotAccess");
        Method equipped = attachment.getMethod("equipped", Predicate.class, boolean.class);
        Method visible = attachment.getMethod("forEachVisible", BiConsumer.class);
        Method stack = access.getMethod("get"), cosmetic = access.getMethod("cosmetic");
        return player -> {
            Object all = slots.invoke(null, player);
            if (all == null) return Worn.NOTHING;
            ItemStack pouch = ItemStack.EMPTY;
            for (Object slot : (List<?>) equipped.invoke(all, POUCH, false)) {
                if (!(boolean) cosmetic.invoke(slot)) pouch = (ItemStack) stack.invoke(slot);
            }
            if (pouch.isEmpty()) return Worn.NOTHING;
            List<ItemStack> looks = new ArrayList<>();
            BiConsumer<Object, ItemStack> look = (slot, seen) -> {
                if (DicePouch.is(seen)) looks.add(seen);
            };
            visible.invoke(all, look);
            return looks.isEmpty() ? new Worn(pouch, pouch, false) : new Worn(pouch, looks.getFirst(), true);
        };
    }

    private static Source curios() throws ReflectiveOperationException {
        String api = "top.theillusivec4.curios.api.";
        Method slots = type(api + "CuriosApi").getMethod("getCuriosInventory", LivingEntity.class);
        Method first = type(api + "type.capability.ICuriosItemHandler").getMethod("findFirstCurio", Predicate.class);
        Class<?> result = type(api + "SlotResult");
        Method stack = result.getMethod("stack"), place = result.getMethod("slotContext");
        Method shown = place.getReturnType().getMethod("visible");
        return player -> {
            var all = (Optional<?>) slots.invoke(null, player);
            var found = all.isEmpty() ? all : (Optional<?>) first.invoke(all.get(), POUCH);
            if (found.isEmpty()) return Worn.NOTHING;
            var pouch = (ItemStack) stack.invoke(found.get());
            return new Worn(pouch, pouch, (boolean) shown.invoke(place.invoke(found.get())));
        };
    }
}
