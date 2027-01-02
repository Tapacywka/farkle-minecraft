package dev.farkle.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/** Real server players on a dummy connection. */
final class TestPlayers {
    private static final Map<UUID, EmbeddedChannel> LINES = new HashMap<>();

    private TestPlayers() {
    }

    /** The keys of what the mod has told the player in the chat since the last time, one for every line. */
    static List<String> heard(ServerPlayer player) {
        List<String> keys = new ArrayList<>();
        for (Object packet; (packet = LINES.get(player.getUUID()).readOutbound()) != null; ) {
            if (!(packet instanceof ClientboundSystemChatPacket chat) || chat.overlay()) continue;
            Stream.concat(Stream.of(chat.content()), chat.content().getSiblings().stream()).map(Component::getContents)
                    .filter(TranslatableContents.class::isInstance).map(text -> ((TranslatableContents) text).getKey())
                    .filter(key -> key.startsWith("farkle.")).forEach(keys::add);
        }
        return keys;
    }

    static ServerPlayer join(GameTestHelper helper, String name) {
        return join(helper, new GameProfile(UUID.randomUUID(), name));
    }

    static ServerPlayer join(GameTestHelper helper, GameProfile profile) {
        var level = helper.getLevel();
        var player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        LINES.put(profile.id(), new EmbeddedChannel(connection));
        // The game does this while a player is still connecting.
        level.getServer().getPlayerList().loadPlayerData(player.nameAndId())
                .ifPresent(tag -> player.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag)));
        level.getServer().getPlayerList().placeNewPlayer(connection, player,
                CommonListenerCookie.createInitial(profile, false));
        player.setGameMode(GameType.SURVIVAL);
        stand(helper, player);
        return player;
    }

    static void stand(GameTestHelper helper, ServerPlayer player) {
        Vec3 at = helper.absoluteVec(new Vec3(4, 2, 1));
        player.snapTo(at.x, at.y, at.z, 0, 60);
    }

    static void leave(ServerPlayer player) {
        player.level().getServer().getPlayerList().remove(player);
    }

    static List<ItemEntity> dropped(GameTestHelper helper, Item item) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(3),
                entity -> entity.getItem().is(item));
    }
}
