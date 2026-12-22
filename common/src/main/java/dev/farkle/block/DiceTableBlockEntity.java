package dev.farkle.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.farkle.Constants;
import dev.farkle.DicePouch;
import dev.farkle.FarkleMod;
import dev.farkle.game.DieKind;
import dev.farkle.game.MatchState;
import dev.farkle.game.TableMatch;
import dev.farkle.game.TurnStep;
import dev.farkle.table.TableNet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.security.SecureRandom;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Keeps the matches played at this table. On the client it only gives the dice renderer a place to draw. */
public class DiceTableBlockEntity extends BlockEntity {

    private static final int MAX_WAITING = 16;
    private static final double REACH = 10;
    // Seeds of java.util.Random can be worked out from a few throws.
    private static final SecureRandom RANDOM = new SecureRandom();

    private record Saved(UUID player, MatchState match) {
        static final Codec<List<Saved>> CODEC = RecordCodecBuilder.<Saved>create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("player").forGetter(Saved::player),
                TableNet.MATCH.fieldOf("match").forGetter(Saved::match)
        ).apply(i, Saved::new)).listOf();
    }

    /** Unfinished matches against the bot wait here for their players, the oldest first. */
    private final Map<UUID, TableMatch> matches = new LinkedHashMap<>();
    private @Nullable UUID seated;

    public DiceTableBlockEntity(BlockPos pos, BlockState state) {
        super(FarkleMod.DICE_TABLE_ENTITY, pos, state);
    }

    private boolean near(Player player) {
        return player.isAlive() && player.level() == level && player.distanceToSqr(
                worldPosition.getX() + 1, worldPosition.getY() + 0.5, worldPosition.getZ() + 1) <= REACH * REACH;
    }

    /** Takes the seat unless somebody else really is there; a player who left without a word frees it. */
    private boolean seat(ServerPlayer player) {
        if (!near(player)) return false;
        if (seated != null && !seated.equals(player.getUUID())) {
            Player other = level.getPlayerByUUID(seated);
            if (other != null && near(other)) return false;
        }
        seated = player.getUUID();
        return true;
    }

    /** The player used the table. */
    public void open(ServerPlayer player) {
        if (seat(player)) {
            send(player, true);
        } else if (seated != null && level.getPlayerByUUID(seated) instanceof Player other) {
            player.displayClientMessage(Component.translatable("farkle.table.taken", other.getName()), true);
        }
    }

    private void send(ServerPlayer player, boolean open) {
        TableNet.toPlayer.accept(player, new TableNet.State(worldPosition, open,
                Optional.ofNullable(matches.get(player.getUUID())).map(TableMatch::state)));
    }

    public void receive(ServerPlayer player, TableNet.Request request) {
        UUID id = player.getUUID();
        if (request.kind() == TableNet.Request.Kind.LEAVE) {
            if (id.equals(seated)) seated = null;
            return;
        }
        TableMatch match = matches.get(id);
        List<TurnStep> steps = null;
        if (seat(player)) {
            switch (request.kind()) {
                case START -> {
                    if (match == null && owns(player, request.kit())) {
                        if (matches.size() >= MAX_WAITING) matches.remove(matches.keySet().iterator().next());
                        match = new TableMatch(request.settings(), request.kit(), RANDOM);
                        matches.put(id, match);
                        steps = match.begin();
                    }
                }
                case ROLL, BANK -> {
                    if (match != null) {
                        steps = match.play(request.move(), request.mask(), request.kind() == TableNet.Request.Kind.BANK);
                    }
                }
                case GIVE_UP -> {
                    if (matches.remove(id) != null) setChanged();
                    return;
                }
                default -> { }
            }
        }
        if (steps == null) {
            send(player, false);
            return;
        }
        if (match.over()) matches.remove(id);
        setChanged();
        TableNet.toPlayer.accept(player, new TableNet.Steps(worldPosition, match.move(), steps));
    }

    private static boolean owns(ServerPlayer player, List<DieKind> kit) {
        List<DieKind> pouch = DicePouch.atTable(player);
        for (DieKind kind : DieKind.values()) {
            if (kind != DieKind.ORDINARY && Collections.frequency(kit, kind) > Collections.frequency(pouch, kind)) return false;
        }
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (matches.isEmpty()) return;
        var list = matches.entrySet().stream().map(e -> new Saved(e.getKey(), e.getValue().state())).toList();
        Saved.CODEC.encodeStart(NbtOps.INSTANCE, list)
                .resultOrPartial(Constants.LOG::error).ifPresent(saved -> tag.put("matches", saved));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        matches.clear();
        if (!tag.contains("matches")) return;
        Saved.CODEC.parse(NbtOps.INSTANCE, tag.get("matches")).resultOrPartial(Constants.LOG::error)
                .ifPresent(list -> list.forEach(s -> matches.put(s.player(), new TableMatch(s.match(), RANDOM))));
    }
}
