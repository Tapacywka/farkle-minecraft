package dev.farkle.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.farkle.Constants;
import dev.farkle.DicePouch;
import dev.farkle.FarkleMod;
import dev.farkle.game.DieKind;
import dev.farkle.game.FarkleGame;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.MatchState;
import dev.farkle.game.TableMatch;
import dev.farkle.game.TurnStep;
import dev.farkle.table.Guest;
import dev.farkle.table.Neighbour;
import dev.farkle.table.Pouch;
import dev.farkle.table.Sitter;
import dev.farkle.table.TableNet;
import dev.farkle.table.TableNet.Rival;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Keeps the matches played at this table. On the client it only gives the dice renderer a place to draw.
 * One person at a time plays the bot or somebody who stands nearby, or sets up a match; a match between two people
 * takes the whole table.
 */
public class DiceTableBlockEntity extends BlockEntity {

    private static final int MAX_WAITING = 16;
    private static final double REACH = 10;
    private static final double SIGHT = 48;
    /** The clocks of a match between two people are looked at this often, in ticks. */
    private static final int BEAT = 10;
    // Seeds of java.util.Random can be worked out from a few throws.
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Somebody of this world who plays a match, wherever they are at the moment. */
    private record Partner(UUID id, String name) {
        static final Codec<Partner> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Partner::id),
                Codec.STRING.fieldOf("name").forGetter(Partner::name)
        ).apply(i, Partner::new));
    }

    /** A match of one player. Without a partner the opponent is the bot. */
    private record Solo(TableMatch match, Optional<Partner> partner) {
    }

    private record Saved(UUID player, MatchState match, Optional<Partner> partner) {
        static final Codec<List<Saved>> CODEC = RecordCodecBuilder.<Saved>create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("player").forGetter(Saved::player),
                TableNet.MATCH.fieldOf("match").forGetter(Saved::match),
                Partner.CODEC.optionalFieldOf("partner").forGetter(Saved::partner)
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

    /** Unfinished matches of single players wait here for them, the oldest first. */
    private final Map<UUID, Solo> matches = new LinkedHashMap<>();
    /** The one who has been asked to come and play, on the way or in their seat. */
    private  Guest guest;
    /** How long their host has been away, in ticks, and when somebody who had to go may be asked again. */
    private int alone;
    private long askAgain;
    /** Whom the players at a menu could ask, as they have been told. */
    private final Map<UUID, List<Neighbour>> neighbours = new HashMap<>();
    /** A player and somebody who has asked them for a match, about to be brought to the menu. */
    private  Invitation invitation;

    private record Invitation(UUID player, UUID from, long due) {
    }
    private @Nullable UUID seated;
    private int seatedFacing;
    private @Nullable Offer offer;
    private @Nullable Duel duel;
    /** How long each side of the duel has been away while the other one was here, in ticks. */
    private final int[] away = new int[2];
    /** How long the one on turn has had to decide, and when the server decides for them. */
    private int thinking, patience = patience(1);
    /** Players looking at a menu here and what it was made from, so they learn when that changes. */
    private final Map<UUID, TableNet.State> menus = new HashMap<>();
    /** Players whose screen shows this table. The clients know them too: only they are drawn in their seats. */
    private final Set<UUID> atTable = new LinkedHashSet<>();
    /** Dice pouches that lie open here before a match. */
    private final Map<UUID, Pouch> pouches = new HashMap<>();
    /** Who sits here before a match, as the clients have been told. */
    private List<Sitter> sitters = List.of();
    private Set<UUID> told = Set.of();
    /** The match onlookers see, and those who have been shown it. */
    private @Nullable TableMatch shown;
    private final Set<ServerPlayer> onlookers = Collections.newSetFromMap(new IdentityHashMap<>());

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

    private void sit(ServerPlayer player) {
        if (!player.getUUID().equals(seated)) seatedFacing = seatOf(player).facing();
        seated = player.getUUID();
    }

    // --- who is here ---

    /** Whether this player looks at the table right now, or this guest sits at it, on either side of the connection. */
    public boolean isAttended(UUID player) {
        return atTable.contains(player) || guest != null && guest.sits() && guest.id().equals(player);
    }

    /** Those who sit here before a match, on either side of the connection. */
    public List<Sitter> sitters() {
        return sitters;
    }

    // One sets up a match, another may be about to join it from the opposite side.
    private List<Sitter> seats() {
        List<Sitter> seats = new ArrayList<>();
        if (duel != null) return seats;
        UUID first = offer != null ? offer.host().player() : seated;
        int facing = offer != null ? offer.host().facing() : seatedFacing;
        if (choosing(first)) seats.add(sitter(first, facing, offer != null ? offer.kit() : null));
        // One who has played here stays in their seat while the player thinks about another match.
        if (guest != null && guest.sits() && soloOf(guest.host()) == null) {
            seats.add(new Sitter(guest.id(), guest.facing(), FarkleGame.ORDINARY, Optional.empty()));
        }
        if (offer == null) return seats;
        for (UUID id : atTable) {
            if (id.equals(first) || !choosing(id)) continue;
            seats.add(sitter(id, opposite(facing), null));
            break;
        }
        return seats;
    }

    private boolean choosing(@Nullable UUID id) {
        return id != null && atTable.contains(id) && menus.containsKey(id);
    }

    private Sitter sitter(UUID id, int facing, @Nullable List<DieKind> cup) {
        if (cup == null) {
            // Their own dice come out of the pouch; without one the ordinary dice are in the cup already.
            ServerPlayer player = present(id);
            cup = player != null && DicePouch.atTable(player).isEmpty() ? FarkleGame.ORDINARY : List.of();
        }
        return new Sitter(id, facing, cup, Optional.ofNullable(pouches.get(id)));
    }

    /** Everybody who is at the table right now, whatever they are. */
    private Set<UUID> attending() {
        if (guest == null || !guest.sits()) return atTable;
        Set<UUID> all = new LinkedHashSet<>(atTable);
        all.add(guest.id());
        return all;
    }

    /** Lets everybody around know who sits here and what they do before a match. */
    private void tellSeats() {
        pouches.keySet().removeIf(id -> !choosing(id));
        List<Sitter> now = seats();
        Set<UUID> here = attending();
        if (now.equals(sitters) && here.equals(told)) return;
        sitters = List.copyOf(now);
        told = Set.copyOf(here);
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    /** The player does something with their dice pouch. */
    public void handle(ServerPlayer player, TableNet.Handle handle) {
        UUID id = player.getUUID();
        if (!near(player) || !choosing(id) || takenBy(player) != null) return;
        if (handle.act() == TableNet.Handle.Act.OPEN) {
            List<DieKind> dice = DicePouch.atTable(player);
            if (!dice.isEmpty()) pouches.put(id, Pouch.open(dice, level.getGameTime()));
        } else {
            pouches.computeIfPresent(id, (key, pouch) -> switch (handle.act()) {
                case SWAP -> pouch.swap(handle.die());
                case LIFT -> pouch.lift(handle.die());
                case TURN -> pouch.turn(handle.yaw(), handle.pitch());
                case PUT_BACK -> pouch.putBack();
                case CANCEL -> pouch.close(Pouch.End.CANCEL);
                case THROW -> pouch.close(Pouch.End.THROW);
                case STOW -> pouch.close(Pouch.End.STOW);
                default -> pouch;
            });
        }
        tellSeats();
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        save(tag, "attended", UUIDUtil.CODEC.listOf(), List.copyOf(attending()));
        save(tag, "sitters", Sitter.CODEC.listOf(), sitters);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    // --- onlookers ---

    void tick() {
        seeToGuest();
        if (level.getGameTime() % BEAT != 0) return;
        atTable.removeIf(id -> present(id) == null);
        if (duel != null) watchClocks();
        bringInvited();
        askAround();
        tellSeats();
        showMatch();
        if (shown == null) return;
        onlookers.removeIf(player -> !canSee(player));
        inviteOnlookers();
    }

    // --- somebody of this world ---

    private  Solo soloOf( UUID player) {
        return player == null || duel != null || offer != null ? null : matches.get(player);
    }

    private void dismiss() {
        if (guest != null) guest.leave();
        guest = null;
        alone = 0;
    }

    /** Asks for the partner of the match at hand, begins it when they have sat down and lets them go in the end. */
    private void seeToGuest() {
        Solo solo = soloOf(seated);
        Partner partner = solo == null ? null : solo.partner().orElse(null);
        if (guest != null) {
            boolean own = matches.get(guest.host()) != null
                    && matches.get(guest.host()).partner().filter(p -> p.id().equals(guest.id())).isPresent();
            alone = atTable.contains(guest.host()) ? 0 : alone + 1;
            boolean stranger = seated != null && !seated.equals(guest.host())
                    || solo != null && (partner == null || !partner.id().equals(guest.id()));
            if (duel != null || offer != null || stranger || alone > (own ? 20 * TableMatch.RETURN_SECONDS : 40)) {
                dismiss();
                tellSeats();
            } else {
                boolean sat = guest.sits();
                if (!guest.tick()) {
                    guest = null;
                    askAgain = level.getGameTime() + 200;
                    if (partner != null && solo.match().move() == 0) callOff(partner);
                    tellSeats();
                } else if (guest.sits() != sat) tellSeats();
            }
        }
        if (partner == null || !atTable.contains(seated)) return;
        if (guest == null) {
            if (level.getGameTime() >= askAgain) ask(partner);
        } else if (guest.sits() && solo.match().move() == 0) {
            List<TurnStep> steps = solo.match().begin();
            setChanged();
            if (present(seated) instanceof ServerPlayer player) sendSteps(player, solo.match(), steps);
            tellOnlookers(steps(solo.match(), steps));
        }
    }

    private boolean ask(Partner partner) {
        if (guest != null && guest.id().equals(partner.id())) return true;
        if (!(((ServerLevel) level).getEntity(partner.id()) instanceof Mob mob)
                || Neighbour.around((ServerLevel) level, worldPosition).stream().noneMatch(m -> m == mob)) {
            askAgain = level.getGameTime() + BEAT;
            return false;
        }
        dismiss();
        guest = new Guest(mob, seated, worldPosition, opposite(seatedFacing));
        return true;
    }

    /** The match has not begun and its partner cannot come. */
    private void callOff(Partner partner) {
        UUID id = seated;
        matches.remove(id);
        setChanged();
        if (!(present(id) instanceof ServerPlayer player)) return;
        player.displayClientMessage(Component.translatable("farkle.guest.no_way", partner.name()), true);
        send(player, false);
        showMatch();
    }

    /** Whether the one the player plays with is here to play. Against the bot that is always so. */
    private boolean partnerSits(Solo solo) {
        return solo.partner().isEmpty() || guest != null && guest.sits() && guest.id().equals(solo.partner().get().id());
    }

    /** Players at a menu see whom they could ask. */
    private void askAround() {
        neighbours.keySet().removeIf(id -> !choosing(id));
        if (duel != null || offer != null) return;
        for (UUID id : menus.keySet()) {
            if (id.equals(seated) && present(id) instanceof ServerPlayer player) tellNeighbours(player, Optional.empty());
        }
    }

    private void tellNeighbours(ServerPlayer player, Optional<UUID> chosen) {
        List<Neighbour> now = Neighbour.around((ServerLevel) level, worldPosition).stream().map(Neighbour::of).toList();
        List<Neighbour> before = neighbours.put(player.getUUID(), now);
        if (chosen.isPresent() || !now.equals(before == null ? List.of() : before)) {
            TableNet.toPlayer.accept(player, new TableNet.Around(worldPosition, now, chosen));
        }
    }

    /**
     * Somebody nearby has offered the player a match. The menu opens in a moment, when whatever screen they talked in is
     * closed for sure.
     */
    public void invite(ServerPlayer player, Mob from) {
        player.closeContainer();
        invitation = new Invitation(player.getUUID(), from.getUUID(), level.getGameTime() + 4);
    }

    private void bringInvited() {
        if (invitation == null || level.getGameTime() < invitation.due()) return;
        ServerPlayer player = present(invitation.player());
        UUID from = invitation.from();
        invitation = null;
        if (player == null) return;
        dropStaleOffer();
        if (takenBy(player) == null && duel == null && offer == null) tellNeighbours(player, Optional.of(from));
        open(player);
    }

    /** The nearest table both of them are at, or null. */
    public static  DiceTableBlockEntity shared(ServerPlayer player, Mob mob) {
        DiceTableBlockEntity best = null;
        ChunkPos at = mob.chunkPosition();
        for (int x = at.x - 1; x <= at.x + 1; x++) for (int z = at.z - 1; z <= at.z + 1; z++) {
            if (!player.serverLevel().hasChunk(x, z)) continue;
            for (BlockEntity entity : player.serverLevel().getChunk(x, z).getBlockEntities().values()) {
                if (!(entity instanceof DiceTableBlockEntity table) || !table.near(player)
                        || Neighbour.around(player.serverLevel(), table.worldPosition).stream().noneMatch(m -> m == mob)) continue;
                if (best == null || table.worldPosition.distSqr(mob.blockPosition()) < best.worldPosition.distSqr(mob.blockPosition())) best = table;
            }
        }
        return best;
    }


    public void setRemoved() {
        super.setRemoved();
        dismiss();
    }

    // --- time ---

    // Clients say themselves when their time is up, since only they know when the throw has been seen. This is for
    // those who say nothing, so every step gets as long as the slowest hands need to show it.
    private static int patience(int steps) {
        return 20 * (TableMatch.DECISION_SECONDS + 12 * steps);
    }

    /** One who has left loses after a while, but only to somebody who waits; one who is here has to decide. */
    private void watchClocks() {
        for (int seat = 0; seat < 2; seat++) {
            if (attends(seat)) away[seat] = 0;
            else if (attends(1 - seat) && (away[seat] += BEAT) >= 20 * TableMatch.RETURN_SECONDS) {
                lose(seat, Rival.Phase.LOST);
                return;
            }
        }
        int turn = duel.match().turn();
        if (!attends(turn)) thinking = 0; // whoever comes back has all the time again
        else if ((thinking += BEAT) >= patience) expire(turn, duel.match().move());
    }

    private boolean attends(int seat) {
        return atTable.contains(duel.seats().get(seat).player());
    }

    private boolean expire(int seat, int move) {
        List<TurnStep> steps = duel == null || seat < 0 ? null : duel.match().expire(seat, move);
        if (steps == null) return false;
        for (Seat at : duel.seats()) {
            if (level.getPlayerByUUID(at.player()) instanceof ServerPlayer player) sendSteps(player, duel.match(), steps);
        }
        tellOnlookers(steps(duel.match(), steps));
        await(steps);
        setChanged();
        return true;
    }

    /** The next decision is due once these steps have been seen. */
    private void await(List<TurnStep> steps) {
        thinking = 0;
        patience = patience(steps.size());
    }

    /** Whether the player sees the table from where they are and their client has already received it. */
    private boolean canSee(ServerPlayer player) {
        ChunkPos chunk = new ChunkPos(worldPosition);
        return !player.isRemoved() && player.level() == level
                && player.distanceToSqr(worldPosition.getCenter()) <= SIGHT * SIGHT
                && player.getChunkTrackingView().contains(chunk.x, chunk.z)
                && !player.connection.chunkSender.isPending(chunk.toLong());
    }

    private void inviteOnlookers() {
        for (Player other : level.players()) {
            UUID id = other.getUUID();
            boolean plays = duel != null ? duel.seat(id) >= 0 : id.equals(seated);
            if (plays || atTable.contains(id) || !(other instanceof ServerPlayer player) || !canSee(player)) continue;
            if (onlookers.add(player)) TableNet.toPlayer.accept(player, watch());
        }
    }

    private TableNet.Watch watch() {
        if (shown == null) return new TableNet.Watch(worldPosition, Optional.empty());
        UUID host = duel != null ? duel.seats().get(0).player() : seated;
        Optional<UUID> other = duel != null ? Optional.of(duel.seats().get(1).player())
                : Optional.ofNullable(matches.get(seated)).flatMap(Solo::partner).map(Partner::id);
        int facing = duel != null ? duel.seats().get(0).facing() : seatedFacing;
        return new TableNet.Watch(worldPosition, Optional.of(new TableNet.Shown(shown.state(), host, other, facing)));
    }

    /** Follows who plays here now: a match left waiting disappears from sight until its player returns. */
    private void showMatch() {
        Solo solo = present(seated) == null ? null : matches.get(seated);
        TableMatch now = duel != null ? duel.match() : solo == null ? null : solo.match();
        if (now == shown) return;
        shown = now;
        if (now == null) tellOnlookers(watch());
        onlookers.clear();
        if (now != null) inviteOnlookers();
    }

    private void tellOnlookers(CustomPacketPayload payload) {
        // One who misses anything is shown the whole match anew once they see the table again.
        onlookers.removeIf(player -> !canSee(player) || atTable.contains(player.getUUID()));
        for (ServerPlayer player : onlookers) TableNet.toPlayer.accept(player, payload);
    }

    // --- the players ---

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
        if (duel == null && offer == null) {
            // They may have come back from another side without having said that they left.
            boolean back = player.getUUID().equals(seated);
            int before = seatedFacing;
            seated = null;
            sit(player);
            if (back && before != seatedFacing) shown = null; // shown anew from there
        }
        atTable.add(player.getUUID());
        send(player, true);
        tellSeats();
        showMatch();
    }

    private TableNet.State state(ServerPlayer player, boolean open) {
        UUID id = player.getUUID();
        MatchState match = null;
        Rival rival = null;
        String other = takenBy(player);
        if (other != null) {
            rival = new Rival(Rival.Phase.BUSY, other, Optional.empty(), 0, -1);
        } else if (duel != null) {
            int seat = duel.seat(id);
            match = duel.match().state(seat);
            Seat across = duel.seats().get(1 - seat);
            rival = new Rival(Rival.Phase.PLAYING, across.name(), Optional.of(across.player()), 0, duel.seats().get(seat).facing());
        } else if (offer != null) {
            boolean host = offer.host().player().equals(id);
            int facing = offer.host().facing();
            rival = new Rival(host ? Rival.Phase.WAITING : Rival.Phase.INVITED, offer.host().name(),
                    Optional.empty(), offer.settings().target(), host ? facing : opposite(facing));
        } else if (matches.containsKey(id)) {
            Solo solo = matches.get(id);
            match = solo.match().state();
            if (solo.partner().isPresent()) {
                Partner partner = solo.partner().get();
                rival = new Rival(Rival.Phase.PLAYING, partner.name(), Optional.of(partner.id()), 0, seatedFacing);
            }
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
            atTable.remove(id);
            if (id.equals(seated)) {
                seated = null;
                Solo solo = matches.get(id);
                if (solo != null && solo.match().move() == 0) matches.remove(id); // nobody has come to it yet
            }
            if (offer != null && offer.host().player().equals(id)) offer = null;
            updateMenus();
            tellSeats();
            showMatch();
            return;
        }
        if (request.kind() == TableNet.Request.Kind.PICK) {
            pick(player, request);
            return;
        }
        dropStaleOffer();
        if (near(player)) atTable.add(id);
        if (!near(player) || takenBy(player) != null) {
            send(player, false);
            tellSeats();
            return;
        }
        if (request.kind() != TableNet.Request.Kind.OPEN) pouches.remove(id); // the dice are in the cup now
        if (duel == null && offer == null) sit(player);
        boolean done = switch (request.kind()) {
            case START -> start(player, request);
            case ROLL, BANK -> play(player, request);
            case EXPIRE -> duel != null && expire(duel.seat(id), request.move());
            case GIVE_UP -> giveUp(player);
            default -> false;
        };
        if (!done) send(player, false);
        updateMenus();
        tellSeats();
        showMatch();
    }

    /** The match this player is in at the moment, or null. */
    private @Nullable TableMatch playing(UUID id) {
        if (duel != null) return duel.seat(id) >= 0 ? duel.match() : null;
        return offer == null && id.equals(seated) && matches.containsKey(id) ? matches.get(id).match() : null;
    }

    private void pick(ServerPlayer player, TableNet.Request request) {
        UUID id = player.getUUID();
        TableMatch match = playing(id);
        int seat = duel == null ? 0 : duel.seat(id);
        if (match == null || !near(player) || !match.considers(seat, request.move(), request.mask())) return;
        var pick = new TableNet.Pick(worldPosition, request.move(), request.mask(), request.hover());
        if (duel != null && level.getPlayerByUUID(duel.seats().get(1 - seat).player()) instanceof ServerPlayer other) {
            TableNet.toPlayer.accept(other, pick);
        }
        tellOnlookers(pick);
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
            java.util.Arrays.fill(away, 0);
            send(host, false);
            send(player, false);
            showMatch();
            List<TurnStep> steps = duel.match().begin();
            await(steps);
            setChanged();
            sendSteps(host, duel.match(), steps);
            sendSteps(player, duel.match(), steps);
            tellOnlookers(steps(duel.match(), steps));
            return true;
        }
        if (matches.containsKey(id)) return false;
        if (request.duel()) {
            offer = new Offer(seatOf(player), request.settings(), request.kit());
            seated = null;
            return false; // answered with the state of waiting
        }
        if (matches.size() >= MAX_WAITING) matches.remove(matches.keySet().iterator().next());
        if (request.neighbour().isPresent()) return startWith(player, request);
        TableMatch match = new TableMatch(request.settings(), request.kit(), RANDOM);
        matches.put(id, new Solo(match, Optional.empty()));
        menus.remove(id);
        showMatch();
        List<TurnStep> steps = match.begin();
        setChanged();
        sendSteps(player, match, steps);
        tellOnlookers(steps(match, steps));
        return true;
    }

    /** The match exists from now on, but its first throw waits until the one who has been asked sits at the table. */
    private boolean startWith(ServerPlayer player, TableNet.Request request) {
        UUID asked = request.neighbour().get();
        Neighbour other = ((ServerLevel) level).getEntity(asked) instanceof Mob mob ? Neighbour.of(mob) : null;
        Partner partner = new Partner(asked, other == null ? "?" : other.name());
        if (other == null || !ask(partner)) {
            player.displayClientMessage(Component.translatable("farkle.guest.busy", partner.name()), true);
            return false;
        }
        MatchSettings settings = new MatchSettings(request.settings().target(), other.difficulty(), other.style());
        matches.put(player.getUUID(), new Solo(TableMatch.guest(settings, request.kit(), RANDOM), Optional.of(partner)));
        setChanged();
        return false; // answered with the state of the match
    }

    private boolean play(ServerPlayer player, TableNet.Request request) {
        UUID id = player.getUUID();
        if (duel == null && matches.containsKey(id) && !partnerSits(matches.get(id))) return false;
        boolean bank = request.kind() == TableNet.Request.Kind.BANK;
        TableMatch match = playing(id);
        if (match == null) return false;
        int seat = duel != null ? duel.seat(id) : 0;
        List<TurnStep> steps = match.play(seat, request.move(), request.mask(), bank);
        if (steps == null) return false;
        sendSteps(player, match, steps);
        List<TurnStep> seen = TableMatch.seenByRival(request.mask(), bank, steps);
        tellOnlookers(steps(match, seen));
        if (duel != null) {
            UUID rival = duel.seats().get(1 - seat).player();
            if (level.getPlayerByUUID(rival) instanceof ServerPlayer other) {
                sendSteps(other, match, seen);
            }
            await(seen);
        }
        if (match.over()) {
            if (duel != null) duel = null;
            else matches.remove(id);
            shown = null; // onlookers still have the last throws to watch
            onlookers.clear();
        }
        setChanged();
        return true;
    }

    private boolean giveUp(ServerPlayer player) {
        UUID id = player.getUUID();
        if (duel != null) {
            lose(duel.seat(id), Rival.Phase.GONE);
        } else if (offer != null) {
            if (offer.host().player().equals(id)) {
                offer = null;
                sit(player);
            }
            return false; // back to the menu
        } else {
            matches.remove(id);
        }
        setChanged();
        return true;
    }

    /** The match between two people ends before its goal is reached: this side has given up or has not come back. */
    private void lose(int seat, Rival.Phase how) {
        Seat loser = duel.seats().get(seat), winner = duel.seats().get(1 - seat);
        duel = null;
        if (level.getPlayerByUUID(winner.player()) instanceof ServerPlayer player) {
            TableNet.toPlayer.accept(player, new TableNet.State(worldPosition, false, Optional.empty(),
                    Optional.of(new Rival(how, loser.name(), Optional.of(loser.player()), 0, winner.facing()))));
        }
        if (how == Rival.Phase.LOST && level.getServer().getPlayerList().getPlayer(loser.player()) instanceof ServerPlayer player) {
            player.displayClientMessage(Component.translatable("farkle.table.lost", winner.name()), false);
        }
        setChanged();
    }

    /** The table is taken away or destroyed, and with it whatever is played here. */
    void broken() {
        dismiss();
        Set<UUID> players = new LinkedHashSet<>();
        if (duel != null) duel.seats().forEach(seat -> players.add(seat.player()));
        for (UUID id : atTable) if (matches.containsKey(id)) players.add(id);
        for (UUID id : players) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
            if (player != null) player.displayClientMessage(Component.translatable("farkle.table.broken"), true);
        }
    }

    private void sendSteps(ServerPlayer player, TableMatch match, List<TurnStep> steps) {
        TableNet.toPlayer.accept(player, steps(match, steps));
    }

    private TableNet.Steps steps(TableMatch match, List<TurnStep> steps) {
        return new TableNet.Steps(worldPosition, match.move(), steps);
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
                    .map(e -> new Saved(e.getKey(), e.getValue().match().state(), e.getValue().partner())).toList());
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
        load(tag, "attended", UUIDUtil.CODEC.listOf()).ifPresent(here -> { // sent to the clients, never saved
            atTable.clear();
            atTable.addAll(here);
        });
        load(tag, "sitters", Sitter.CODEC.listOf()).ifPresent(seats -> sitters = List.copyOf(seats));
        matches.clear();
        load(tag, "matches", Saved.CODEC)
                .ifPresent(list -> list.forEach(s -> matches.put(s.player(), new Solo(new TableMatch(s.match(), RANDOM), s.partner()))));
        duel = load(tag, "duel", Duel.CODEC).orElse(null);
    }
}
