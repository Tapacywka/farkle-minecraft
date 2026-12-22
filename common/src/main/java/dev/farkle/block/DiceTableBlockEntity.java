package dev.farkle.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.farkle.Constants;
import dev.farkle.DicePouch;
import dev.farkle.FarkleMod;
import dev.farkle.game.DieKind;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.MatchState;
import dev.farkle.game.TableMatch;
import dev.farkle.game.TurnStep;
import dev.farkle.table.TableNet;
import dev.farkle.table.TableNet.Rival;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Keeps the matches played at this table. On the client it only gives the dice renderer a place to draw.
 * One person at a time plays the bot or sets up a match; a match between two people takes the whole table.
 */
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

    /** Someone at the table; the facing is where they look from their seat. */
    private record Seat(UUID player, String name, int facing) {
        static final Codec<Seat> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("player").forGetter(Seat::player),
                Codec.STRING.fieldOf("name").forGetter(Seat::name),
                Codec.intRange(0, 3).fieldOf("facing").forGetter(Seat::facing)
        ).apply(i, Seat::new));
    }

    private record Offer(Seat host, MatchSettings settings, List<DieKind> kit) {
    }

    private record Duel(List<Seat> seats, TableMatch match) {
        static final Codec<Duel> CODEC = RecordCodecBuilder.create(i -> i.group(
                Seat.CODEC.listOf(2, 2).fieldOf("seats").forGetter(Duel::seats),
                TableNet.MATCH.fieldOf("match").forGetter(d -> d.match().state())
        ).apply(i, (seats, match) -> new Duel(seats, new TableMatch(match, RANDOM))));

        /** 0 or 1, or -1 for a stranger. */
        int seat(UUID player) {
            return seats.get(0).player().equals(player) ? 0 : seats.get(1).player().equals(player) ? 1 : -1;
        }
    }

    /** Unfinished matches against the bot wait here for their players, the oldest first. */
    private final Map<UUID, TableMatch> matches = new LinkedHashMap<>();
    private @Nullable UUID seated;
    private @Nullable Offer offer;
    private @Nullable Duel duel;
    /** Players looking at a menu here and what it was made from, so they learn when that changes. */
    private final Map<UUID, TableNet.State> menus = new HashMap<>();

    public DiceTableBlockEntity(BlockPos pos, BlockState state) {
        super(FarkleMod.DICE_TABLE_ENTITY, pos, state);
    }

    private boolean near(Player player) {
        return player.isAlive() && player.level() == level && player.distanceToSqr(
                worldPosition.getX() + 1, worldPosition.getY() + 0.5, worldPosition.getZ() + 1) <= REACH * REACH;
    }

    /** The player if they really are at the table; one who left without a word is not. */
    private @Nullable ServerPlayer present(@Nullable UUID id) {
        return id != null && level.getPlayerByUUID(id) instanceof ServerPlayer player && near(player) ? player : null;
    }

    private void dropStaleOffer() {
        if (offer != null && present(offer.host().player()) == null) offer = null;
    }

    /** Whom the player would disturb by playing here, or null. */
    private @Nullable String takenBy(ServerPlayer player) {
        if (duel != null) {
            return duel.seat(player.getUUID()) >= 0 ? null : duel.seats().get(0).name() + ", " + duel.seats().get(1).name();
        }
        if (offer != null || player.getUUID().equals(seated)) return null;
        ServerPlayer other = present(seated);
        return other == null ? null : other.getScoreboardName();
    }

    /** The player used the table. */
    public void open(ServerPlayer player) {
        if (!near(player)) return;
        dropStaleOffer();
        String other = takenBy(player);
        if (other != null) {
            player.displayClientMessage(Component.translatable("farkle.table.taken", other), true);
            return;
        }
        if (duel == null && offer == null) seated = player.getUUID();
        send(player, true);
    }

    private TableNet.State state(ServerPlayer player, boolean open) {
        UUID id = player.getUUID();
        MatchState match = null;
        Rival rival = null;
        String other = takenBy(player);
        if (other != null) {
            rival = new Rival(Rival.Phase.BUSY, other, 0, -1);
        } else if (duel != null) {
            int seat = duel.seat(id);
            match = duel.match().state(seat);
            rival = new Rival(Rival.Phase.PLAYING, duel.seats().get(1 - seat).name(), 0, duel.seats().get(seat).facing());
        } else if (offer != null) {
            boolean host = offer.host().player().equals(id);
            int facing = offer.host().facing();
            rival = new Rival(host ? Rival.Phase.WAITING : Rival.Phase.INVITED, offer.host().name(),
                    offer.settings().target(), host ? facing : opposite(facing));
        } else if (matches.containsKey(id)) {
            match = matches.get(id).state();
        }
        return new TableNet.State(worldPosition, open, Optional.ofNullable(match), Optional.ofNullable(rival));
    }

    private void send(ServerPlayer player, boolean open) {
        TableNet.State state = state(player, open);
        if (state.match().isPresent()) menus.remove(player.getUUID());
        else menus.put(player.getUUID(), state(player, false));
        TableNet.toPlayer.accept(player, state);
    }

    /** Tells the players at a menu when the table has been taken, freed or offered. */
    private void updateMenus() {
        for (UUID id : List.copyOf(menus.keySet())) {
            ServerPlayer player = present(id);
            if (player == null) menus.remove(id);
            else if (!state(player, false).equals(menus.get(id))) send(player, false);
        }
    }

    private static int opposite(int facing) {
        return Direction.from2DDataValue(facing).getOpposite().get2DDataValue();
    }

    private Seat seatOf(ServerPlayer player) {
        double x = worldPosition.getX() + 1 - player.getX(), z = worldPosition.getZ() + 1 - player.getZ();
        return new Seat(player.getUUID(), player.getScoreboardName(), Direction.getNearest(x, 0, z).get2DDataValue());
    }

    public void receive(ServerPlayer player, TableNet.Request request) {
        UUID id = player.getUUID();
        if (request.kind() == TableNet.Request.Kind.LEAVE) {
            menus.remove(id);
            if (id.equals(seated)) seated = null;
            if (offer != null && offer.host().player().equals(id)) offer = null;
            updateMenus();
            return;
        }
        dropStaleOffer();
        if (!near(player) || takenBy(player) != null) {
            send(player, false);
            return;
        }
        if (duel == null && offer == null) seated = id;
        boolean done = switch (request.kind()) {
            case START -> start(player, request);
            case ROLL, BANK -> play(player, request);
            case GIVE_UP -> giveUp(player);
            default -> false;
        };
        if (!done) send(player, false);
        updateMenus();
    }

    private boolean start(ServerPlayer player, TableNet.Request request) {
        UUID id = player.getUUID();
        if (duel != null || !owns(player, request.kit())) return false;
        if (offer != null) {
            // The answer to an offer names its goal, in case another offer has replaced it meanwhile.
            if (!request.duel() || offer.host().player().equals(id)
                    || request.settings().target() != offer.settings().target()) return false;
            ServerPlayer host = present(offer.host().player());
            if (!owns(host, offer.kit())) { // the host has put the dice away since
                offer = null;
                send(host, false);
                return false;
            }
            Seat second = new Seat(id, player.getScoreboardName(), opposite(offer.host().facing()));
            duel = new Duel(List.of(offer.host(), second),
                    TableMatch.duel(offer.settings(), offer.kit(), request.kit(), RANDOM));
            offer = null;
            seated = null;
            send(host, false);
            send(player, false);
            List<TurnStep> steps = duel.match().begin();
            setChanged();
            sendSteps(host, duel.match(), steps);
            sendSteps(player, duel.match(), steps);
            return true;
        }
        if (matches.containsKey(id)) return false;
        if (request.duel()) {
            offer = new Offer(seatOf(player), request.settings(), request.kit());
            seated = null;
            return false; // answered with the state of waiting
        }
        if (matches.size() >= MAX_WAITING) matches.remove(matches.keySet().iterator().next());
        TableMatch match = new TableMatch(request.settings(), request.kit(), RANDOM);
        matches.put(id, match);
        menus.remove(id);
        List<TurnStep> steps = match.begin();
        setChanged();
        sendSteps(player, match, steps);
        return true;
    }

    private boolean play(ServerPlayer player, TableNet.Request request) {
        UUID id = player.getUUID();
        boolean bank = request.kind() == TableNet.Request.Kind.BANK;
        TableMatch match = duel != null ? duel.match() : offer == null ? matches.get(id) : null;
        if (match == null) return false;
        int seat = duel != null ? duel.seat(id) : 0;
        List<TurnStep> steps = match.play(seat, request.move(), request.mask(), bank);
        if (steps == null) return false;
        sendSteps(player, match, steps);
        if (duel != null) {
            UUID rival = duel.seats().get(1 - seat).player();
            if (level.getPlayerByUUID(rival) instanceof ServerPlayer other) {
                sendSteps(other, match, TableMatch.seenByRival(request.mask(), bank, steps));
            }
        }
        if (match.over()) {
            if (duel != null) duel = null;
            else matches.remove(id);
        }
        setChanged();
        return true;
    }

    private boolean giveUp(ServerPlayer player) {
        UUID id = player.getUUID();
        if (duel != null) {
            int seat = duel.seat(id);
            Seat rival = duel.seats().get(1 - seat);
            duel = null;
            if (level.getPlayerByUUID(rival.player()) instanceof ServerPlayer other) {
                TableNet.toPlayer.accept(other, new TableNet.State(worldPosition, false, Optional.empty(),
                        Optional.of(new Rival(Rival.Phase.GONE, player.getScoreboardName(), 0, rival.facing()))));
            }
        } else if (offer != null) {
            if (offer.host().player().equals(id)) {
                offer = null;
                seated = id;
            }
            return false; // back to the menu
        } else {
            matches.remove(id);
        }
        setChanged();
        return true;
    }

    private void sendSteps(ServerPlayer player, TableMatch match, List<TurnStep> steps) {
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
        if (!matches.isEmpty()) {
            save(tag, "matches", Saved.CODEC, matches.entrySet().stream()
                    .map(e -> new Saved(e.getKey(), e.getValue().state())).toList());
        }
        if (duel != null) save(tag, "duel", Duel.CODEC, duel);
    }

    private static <T> void save(CompoundTag tag, String key, Codec<T> codec, T value) {
        codec.encodeStart(NbtOps.INSTANCE, value).resultOrPartial(Constants.LOG::error).ifPresent(saved -> tag.put(key, saved));
    }

    private static <T> Optional<T> load(CompoundTag tag, String key, Codec<T> codec) {
        return tag.contains(key) ? codec.parse(NbtOps.INSTANCE, tag.get(key)).resultOrPartial(Constants.LOG::error) : Optional.empty();
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        matches.clear();
        load(tag, "matches", Saved.CODEC)
                .ifPresent(list -> list.forEach(s -> matches.put(s.player(), new TableMatch(s.match(), RANDOM))));
        duel = load(tag, "duel", Duel.CODEC).orElse(null);
    }
}
