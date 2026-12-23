package dev.farkle.compat;

import dev.farkle.Constants;
import dev.farkle.FarkleMod;
import dev.farkle.block.DiceTableBlockEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * Gives Easy NPC the custom action {@code farkle:play}: behind a button of a dialog it brings the player to the nearest
 * dice table, with this NPC as the opponent. That mod is found by name, so ours neither needs nor contains it.
 */
public final class EasyNpc {
    private static final String API = "de.markusbordihn.easynpc.api.action.";

    private EasyNpc() {
    }

    /** Does nothing without that mod. */
    public static void register() {
        ClassLoader loader = EasyNpc.class.getClassLoader();
        try {
            Class<?> registry = Class.forName(API + "ActionRegistry", true, loader);
            Class<?> executor = Class.forName(API + "CustomActionExecutor", true, loader);
            Object play = Proxy.newProxyInstance(executor.getClassLoader(), new Class<?>[]{executor}, (self, method, args) -> switch (method.getName()) {
                case "execute" -> {
                    play(args);
                    yield null;
                }
                case "equals" -> self == args[0];
                case "hashCode" -> System.identityHashCode(self);
                case "toString" -> "farkle:play";
                default -> null;
            });
            registry.getMethod("register", ResourceLocation.class, executor).invoke(null, FarkleMod.id("play"), play);
        } catch (ClassNotFoundException absent) {
            // Not installed, or a version that knows no actions of other mods.
        } catch (ReflectiveOperationException | LinkageError e) {
            Constants.LOG.warn("Easy NPC is here, but its dialogs cannot offer a match of Farkle", e);
        }
    }

    // The player comes by themselves in older versions and as a part of the circumstances in newer ones.
    private static void play(Object[] args) throws ReflectiveOperationException {
        ServerPlayer player = null;
        Mob npc = null;
        for (Object arg : args) {
            if (arg instanceof Mob mob) npc = mob;
            else if (arg instanceof ServerPlayer one) player = one;
            else if (arg != null && arg.getClass().getSimpleName().equals("ActionContext")) {
                Method initiator = arg.getClass().getMethod("initiator");
                if (initiator.invoke(arg) instanceof ServerPlayer one) player = one;
            }
        }
        if (player == null || npc == null) return;
        DiceTableBlockEntity table = DiceTableBlockEntity.shared(player, npc);
        if (table == null) player.displayClientMessage(Component.translatable("farkle.guest.no_table"), true);
        else table.invite(player, npc);
    }
}
