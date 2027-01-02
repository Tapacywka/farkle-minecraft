package dev.farkle.block;

import dev.farkle.game.TableMatch;
import dev.farkle.table.TableNet;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/** The people around a table who watch the match that is played there. Each is shown it once and then told every step. */
final class Onlookers {
    private final DiceTableBlockEntity table;
    /** Those who sit at the table themselves. */
    private final Predicate<UUID> atTable;
    private final Function<TableMatch, TableNet.Shown> view;
    private final Set<ServerPlayer> watching = Collections.newSetFromMap(new IdentityHashMap<>());
    private @Nullable TableMatch shown;

    /** @param view a match as those around are to see it */
    Onlookers(DiceTableBlockEntity table, Predicate<UUID> atTable, Function<TableMatch, TableNet.Shown> view) {
        this.table = table;
        this.atTable = atTable;
        this.view = view;
    }

    /** Follows what is played here now; null when nothing is to be seen. */
    void show(@Nullable TableMatch now) {
        if (now == shown) return;
        shown = now;
        if (now == null) tell(new TableNet.Watch(table.getBlockPos(), Optional.empty()));
        watching.clear();
        if (now != null) invite();
    }

    /** The match that is shown has been won by this side: the other one has given up. */
    void over(int winner) {
        if (shown == null) return;
        tell(new TableNet.Watch(table.getBlockPos(), Optional.empty(), Optional.of(winner)));
        forget();
    }

    /** Whatever comes next is shown anew. Those who watch still have the last steps to see. */
    void forget() {
        shown = null;
        watching.clear();
    }

    /** People come and go. */
    void look() {
        if (shown == null) return;
        watching.removeIf(player -> !canSee(player));
        invite();
    }

    void tell(CustomPacketPayload news) {
        // One who misses anything is shown the whole match anew once they see the table again.
        watching.removeIf(player -> !canSee(player) || atTable.test(player.getUUID()));
        for (ServerPlayer player : watching) TableNet.toPlayer.accept(player, news);
    }

    private void invite() {
        for (ServerPlayer player : ((ServerLevel) table.getLevel()).players()) {
            if (atTable.test(player.getUUID()) || !canSee(player) || !watching.add(player)) continue;
            TableNet.toPlayer.accept(player, new TableNet.Watch(table.getBlockPos(), Optional.of(view.apply(shown))));
        }
    }

    /** Whether the player sees the table from where they are and their client has already received it. */
    private boolean canSee(ServerPlayer player) {
        BlockPos at = table.getBlockPos();
        ChunkPos chunk = ChunkPos.containing(at);
        return !player.isRemoved() && player.level() == table.getLevel()
                && player.distanceToSqr(Vec3.atCenterOf(at)) <= TableNet.SIGHT * TableNet.SIGHT
                && player.getChunkTrackingView().contains(chunk.x(), chunk.z())
                && !player.connection.chunkSender.isPending(chunk.pack());
    }
}
