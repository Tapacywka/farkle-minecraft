package dev.farkle.table;

import com.mojang.serialization.Codec;
import dev.farkle.FarkleMod;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/** News for players who are not in the game. They wait in the world, whatever becomes of the table. */
public final class Letters extends SavedData {
    private static final Codec<Map<UUID, List<Component>>> CODEC =
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, ComponentSerialization.CODEC.listOf());
    private static final Factory<Letters> FACTORY = new Factory<>(Letters::new, Letters::new, null);

    private final Map<UUID, List<Component>> waiting = new HashMap<>();

    private Letters() {
    }

    private Letters(CompoundTag tag, HolderLookup.Provider registries) {
        CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.get("waiting"))
                .resultOrPartial(FarkleMod.LOG::error).ifPresent(waiting::putAll);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), waiting)
                .resultOrPartial(FarkleMod.LOG::error).ifPresent(saved -> tag.put("waiting", saved));
        return tag;
    }

    private static Letters of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "farkle_letters");
    }

    /** The player reads this in the chat, now or as soon as they are back. */
    public static void send(MinecraftServer server, UUID to, Component text) {
        if (server.getPlayerList().getPlayer(to) instanceof ServerPlayer player) {
            player.displayClientMessage(text, false);
            return;
        }
        Letters letters = of(server);
        letters.waiting.merge(to, List.of(text), (a, b) -> Stream.concat(a.stream(), b.stream()).toList());
        letters.setDirty();
    }

    /** Called when somebody has entered the game. */
    public static void deliver(ServerPlayer player) {
        Letters letters = of(player.server);
        List<Component> texts = letters.waiting.remove(player.getUUID());
        if (texts == null) return;
        letters.setDirty();
        texts.forEach(text -> player.displayClientMessage(text, false));
    }
}
