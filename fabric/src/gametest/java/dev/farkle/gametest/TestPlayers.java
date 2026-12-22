package dev.farkle.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/** Real server players on a dummy connection, so joining, leaving and dying take the same path as in a game. */
final class TestPlayers {
    private TestPlayers() {
    }

    static ServerPlayer join(GameTestHelper helper, String name) {
        return join(helper, new GameProfile(UUID.randomUUID(), name));
    }

    static ServerPlayer join(GameTestHelper helper, GameProfile profile) {
        var level = helper.getLevel();
        var player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player,
                CommonListenerCookie.createInitial(profile, false));
        player.setGameMode(GameType.SURVIVAL);
        stand(helper, player);
        return player;
    }

    static void stand(GameTestHelper helper, ServerPlayer player) {
        Vec3 at = helper.absoluteVec(new Vec3(4, 2, 1));
        player.moveTo(at.x, at.y, at.z, 0, 60);
    }

    static void leave(ServerPlayer player) {
        player.server.getPlayerList().remove(player);
    }

    static List<ItemEntity> dropped(GameTestHelper helper, Item item) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(3),
                entity -> entity.getItem().is(item));
    }
}
