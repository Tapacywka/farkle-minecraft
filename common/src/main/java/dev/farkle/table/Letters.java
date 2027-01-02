package dev.farkle.table;

import com.mojang.serialization.Codec;
import dev.farkle.FarkleMod;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/** News for players who are not in the game. They wait in the world, whatever becomes of the table. */
public final class Letters extends SavedData {
    private static final Codec<Letters> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, ComponentSerialization.CODEC.listOf())
            .fieldOf("waiting").codec().xmap(Letters::new, letters -> letters.waiting);
    // The fixes of this type leave everything as it is.
    private static final SavedDataType<Letters> TYPE =
            new SavedDataType<>(FarkleMod.id("letters"), () -> new Letters(Map.of()), CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private final Map<UUID, List<Component>> waiting;

    private Letters(Map<UUID, List<Component>> waiting) {
        this.waiting = new HashMap<>(waiting);
    }

    private static Letters of(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(TYPE);
    }

    /** The player reads this in the chat, now or as soon as they are back. */
    public static void send(MinecraftServer server, UUID to, Component text) {
        if (server.getPlayerList().getPlayer(to) instanceof ServerPlayer player) {
            player.sendSystemMessage(text);
            return;
        }
        Letters letters = of(server);
        letters.waiting.merge(to, List.of(text), (a, b) -> Stream.concat(a.stream(), b.stream()).toList());
        letters.setDirty();
    }

    /** Called when somebody has entered the game. */
    public static void deliver(ServerPlayer player) {
        Letters letters = of(player.level().getServer());
        List<Component> texts = letters.waiting.remove(player.getUUID());
        if (texts == null) return;
        letters.setDirty();
        texts.forEach(player::sendSystemMessage);
    }
}
