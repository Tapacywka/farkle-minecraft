package dev.farkle.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.farkle.DiceLoot;
import dev.farkle.DicePouch;
import dev.farkle.FarkleConfig;
import dev.farkle.FarkleMod;
import dev.farkle.game.DieKind;
import dev.farkle.game.FarkleGame;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.MatchState;
import dev.farkle.game.PouchKind;
import dev.farkle.game.Stake;
import dev.farkle.game.TableMatch;
import dev.farkle.game.TurnStep;
import dev.farkle.table.Attendee;
import dev.farkle.table.Guest;
import dev.farkle.table.Letters;
import dev.farkle.table.Neighbour;
import dev.farkle.table.Pouch;
import dev.farkle.table.Purse;
import dev.farkle.table.Sitter;
import dev.farkle.table.TableNet;
import dev.farkle.table.TableNet.Rival;
import net.minecraft.util.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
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

    /** The clocks of a match between two people are looked at this often, in ticks. */
    private static final int BEAT = 10;
    /** How often a master who has lost their stake adds a die to it. */
    private static final float GIFT = .1f;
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

    private record Offer(Seat host, MatchSettings settings, List<DieKind> kit, Stake stake) {
    }

    /** What the table keeps for somebody who was not there to take it. */
    private record Owed(UUID player, Stake stake) {
        static final Codec<List<Owed>> CODEC = RecordCodecBuilder.<Owed>create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("player").forGetter(Owed::player),
                TableNet.STAKE.fieldOf("stake").forGetter(Owed::stake)
        ).apply(i, Owed::new)).listOf();
    }

    private record Duel(List<Seat> seats, TableMatch match) {
        static final Codec<Duel> CODEC = RecordCodecBuilder.create(i -> i.group(
                Seat.CODEC.listOf(2, 2).fieldOf("seats").forGetter(Duel::seats),
                TableNet.MATCH.fieldOf("match").forGetter(d -> d.match().state())
        ).apply(i, (seats, match) -> new Duel(seats, new TableMatch(match, RANDOM))));

        /** 0 or 1, or -1 for anybody else. */
        int seat(UUID player) {
            return seats.get(0).player().equals(player) ? 0 : seats.get(1).player().equals(player) ? 1 : -1;
        }
    }

    private record Invitation(UUID player, UUID from, long due) {
    }

    /** Unfinished matches of single players wait here for them, the oldest first. */
    private final Map<UUID, Solo> matches = new LinkedHashMap<>();
    private final Map<UUID, Stake> owed = new LinkedHashMap<>();
    /** The one who has been asked to come and play, on the way or in their seat. */
    private @Nullable Guest guest;
    /** How long their host has been away, in ticks, and when somebody who had to go may be asked again. */
    private int alone;
    private long askAgain;
    /** Whom the players at a menu could ask, as they have been told. */
    private final Map<UUID, List<Neighbour>> neighbours = new HashMap<>();
    /** A player and somebody who has asked them for a match, about to be brought to the menu. */
    private @Nullable Invitation invitation;
    /** The one who plays alone here, or thinks about it, and where they look. */
    private @Nullable UUID seated;
    private int seatedFacing;
    private @Nullable Offer offer;
    private @Nullable Duel duel;
    /** How long each side of the duel has been away while the other one was here, in ticks. */
    private final int[] away = new int[2];
    /** How long the one on turn has had to decide, and when the server decides for them. */
    private int thinking, patience = patience(1);
    /** Players looking at a menu here and what it was made from. */
    private final Map<UUID, TableNet.State> menus = new HashMap<>();
    /** Players whose screen shows this table, also known to the clients. */
    private final Set<UUID> atTable = new LinkedHashSet<>();
    /** Dice pouches that lie open here before a match. */
    private final Map<UUID, Pouch> pouches = new HashMap<>();
    /** Who sits here before a match and who is here at all, as the clients have been told. */
    private List<Sitter> sitters = List.of();
    private List<Attendee> told = List.of();
    /** When each of them came, by the clock of the client. Those it has found here with the table came a minute before. */
    private final Map<UUID, Long> came = new HashMap<>();
    private boolean found;
    private final Onlookers onlookers = new Onlookers(this, this::takesPart, this::view);

    public DiceTableBlockEntity(BlockPos pos, BlockState state) {
        super(FarkleMod.DICE_TABLE_ENTITY, pos, state);
    }

    /** Called 20 times a second on the server. */
    void tick() {
        seeToGuest();
        if (level.getGameTime() % BEAT != 0) return;
        atTable.removeIf(id -> present(id) == null);
        payOut();
        if (duel != null) watchClocks();
        bringInvited();
        askAround();
        tellSeats();
        showMatch();
        onlookers.look();
    }

    private boolean near(Player player) {
        return player.isAlive() && player.level() == level && player.distanceToSqr(
                worldPosition.getX() + 1, worldPosition.getY() + .5, worldPosition.getZ() + 1) <= REACH * REACH;
    }

    /** The player if they are at the table, or null. */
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

    /** For how many milliseconds this person has been here. Only for clients. */
    public long stay(UUID player) {
        long now = Util.getMillis();
        return now - came.getOrDefault(player, now);
    }

    /** The pouch this person has with them at the table, or null. Only for clients. */
    public @Nullable PouchKind pouch(UUID player) {
        for (var one : told) if (one.id().equals(player)) return one.pouch().orElse(null);
        return null;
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
            seats.add(new Sitter(guest.id(), guest.facing(), FarkleGame.ORDINARY, PouchKind.PLAIN, Optional.empty()));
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
        ServerPlayer player = present(id);
        if (cup == null) {
            // Their own dice come out of the pouch; without one the ordinary dice are in the cup already.
            cup = player != null && DicePouch.atTable(player).isEmpty() ? FarkleGame.ORDINARY : List.of();
        }
        return new Sitter(id, facing, cup, player == null ? PouchKind.PLAIN : DicePouch.make(player),
                Optional.ofNullable(pouches.get(id)));
    }

    /** Everybody who is at the table right now, whatever they are. */
    private List<Attendee> attending() {
        List<Attendee> all = new ArrayList<>();
        for (UUID id : atTable) {
            ServerPlayer player = present(id);
            TableMatch match = playing(id);
            // Whoever has played for the last die of a pouch may have another one by now, but not at this table.
            all.add(new Attendee(id, player == null ? Optional.empty() : DicePouch.carried(player)
                    .map(make -> match == null ? make : match.state(duel == null ? 0 : duel.seat(id)).cups().getFirst())));
        }
        if (guest != null && guest.sits()) all.add(new Attendee(guest.id(), Optional.empty()));
        return all;
    }

    /** Lets everybody around know who sits here and what they do before a match. */
    private void tellSeats() {
        pouches.keySet().removeIf(id -> !choosing(id));
        List<Sitter> now = seats();
        List<Attendee> here = attending();
        if (now.equals(sitters) && here.equals(told)) return;
        sitters = List.copyOf(now);
        told = List.copyOf(here);
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    /** The player does something with their dice pouch. */
    public void handle(ServerPlayer player, TableNet.Handle handle) {
        UUID id = player.getUUID();
        if (!near(player) || !choosing(id) || takenBy(player) != null) return;
        if (handle.act() == TableNet.Handle.Act.OPEN) {
            DieKind[] kinds = DieKind.values();
            List<DieKind> dice = DicePouch.atTable(player,
                    handle.die() < 0 || handle.die() >= kinds.length ? null : kinds[handle.die()]);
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
        save(tag, "attended", Attendee.CODEC.listOf(), attending());
        save(tag, "sitters", Sitter.CODEC.listOf(), sitters);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    // --- somebody of this world ---

    private @Nullable Solo soloOf(@Nullable UUID player) {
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
        boolean sat = guest != null && guest.sits();
        if (guest != null) {
            boolean own = matches.get(guest.host()) != null
                    && matches.get(guest.host()).partner().filter(p -> p.id().equals(guest.id())).isPresent();
            alone = atTable.contains(guest.host()) ? 0 : alone + 1;
            boolean somebodyElse = seated != null && !seated.equals(guest.host())
                    || solo != null && (partner == null || !partner.id().equals(guest.id()));
            if (duel != null || offer != null || somebodyElse || alone > (own ? 20 * FarkleConfig.get().away : 40)) {
                dismiss();
                tellSeats();
            } else {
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
        } else if (sat && solo.match().move() == 0) { // everybody has heard by now that they are here
            if (!solo.match().pot().isEmpty() && ((ServerLevel) level).getEntity(partner.id()) instanceof Mob mob) {
                Neighbour.hasPlayedForStakes(mob);
            }
            begin(seated, solo.match());
        }
    }

    /** The first throw of a match for one player. Whoever plays against them may have won it before their first turn. */
    private void begin(UUID id, TableMatch match) {
        List<TurnStep> steps = match.begin();
        if (present(id) instanceof ServerPlayer player) sendSteps(player, match, steps);
        onlookers.tell(steps(match, steps));
        if (match.over()) end(id);
        setChanged();
    }

    /** The match of one player has been won or lost. */
    private void end(UUID id) {
        matches.remove(id);
        onlookers.forget(); // they still have the last throws to watch
    }

    private boolean canAsk(Mob mob) {
        return Neighbour.around((ServerLevel) level, worldPosition).contains(mob);
    }

    private boolean ask(Partner partner) {
        if (guest != null && guest.id().equals(partner.id())) return true;
        if (!(((ServerLevel) level).getEntity(partner.id()) instanceof Mob mob) || !canAsk(mob)) {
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
        drop(id);
        setChanged();
        if (!(present(id) instanceof ServerPlayer player)) return;
        player.sendOverlayMessage(Component.translatable("farkle.guest.no_way", partner.name()));
        send(player, false);
        showMatch();
    }

    // --- stakes ---

    /** This goes to a player, or waits here for them. */
    private void pay(UUID id, Stake stake) {
        if (stake.isEmpty()) return;
        if (present(id) instanceof ServerPlayer player) Purse.give(player, stake);
        else owed.merge(id, stake, Stake::plus);
        setChanged();
    }

    private void payOut() {
        for (UUID id : List.copyOf(owed.keySet())) if (present(id) != null) pay(id, owed.remove(id));
    }

    /** The match of a single player is no more. What they have put on the table is theirs again. */
    private void drop(UUID id) {
        Solo solo = matches.remove(id);
        if (solo != null) pay(id, solo.match().stake(0));
    }

    /** The one the player played with is dead or nowhere near, so that the match cannot go on. */
    private boolean widowed(Solo solo) {
        return solo.partner().isPresent()
                && !(((ServerLevel) level).getEntity(solo.partner().get().id()) instanceof Mob mob && mob.isAlive());
    }

    /** The stake of somebody who plays with the people of this world, or nothing where that is not done. */
    private static Stake against(Neighbour other, Stake wanted) {
        boolean fits = other.stakes() && wanted.dice().isEmpty() && Stake.sums(other.difficulty()).contains(wanted.emeralds());
        return fits ? wanted : Stake.NONE;
    }

    /** A master who has lost for once sometimes gives one of their dice away. */
    private static Optional<DieKind> gift(TableMatch match) {
        boolean beaten = match.over() && match.winner() == FarkleGame.HOST && match.stake(1).emeralds() > 0
                && match.state().settings().difficulty() == MatchSettings.Difficulty.HARD;
        return beaten && RANDOM.nextFloat() < GIFT ? Optional.of(DiceLoot.gift(RANDOM)) : Optional.empty();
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
     * Somebody nearby has offered the player a match. The menu opens four ticks later.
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
    public static @Nullable DiceTableBlockEntity shared(ServerPlayer player, Mob mob) {
        DiceTableBlockEntity best = null;
        ChunkPos at = mob.chunkPosition();
        for (int x = at.x() - 1; x <= at.x() + 1; x++) for (int z = at.z() - 1; z <= at.z() + 1; z++) {
            if (!player.level().hasChunk(x, z)) continue;
            for (BlockEntity entity : player.level().getChunk(x, z).getBlockEntities().values()) {
                if (!(entity instanceof DiceTableBlockEntity table) || !table.near(player) || !table.canAsk(mob)) continue;
                BlockPos from = mob.blockPosition();
                if (best == null || table.worldPosition.distSqr(from) < best.worldPosition.distSqr(from)) best = table;
            }
        }
        return best;
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        dismiss();
    }

    // --- time ---

    // When the server ends a turn by itself: after the time to decide and 12 seconds for every step on show.
    private static int patience(int steps) {
        int decision = FarkleConfig.get().decision;
        return decision == 0 ? Integer.MAX_VALUE : 20 * (decision + 12 * steps);
    }

    /** One who has left loses after a while, but only to somebody who waits; one who is here has to decide. */
    private void watchClocks() {
        for (int seat = 0; seat < 2; seat++) {
            if (attends(seat)) away[seat] = 0;
            else if (attends(1 - seat) && (away[seat] += BEAT) >= 20 * FarkleConfig.get().away) {
                lose(seat, Rival.Phase.LOST);
                return;
            }
        }
        int turn = duel.match().turn();
        if (!attends(turn)) thinking = 0; // whoever comes back has all the time again
        else if ((thinking += BEAT) >= patience) expire(turn, duel.match().move());
    }

    private boolean attends(int seat) {
        UUID id = duel.seats().get(seat).player();
        return atTable.contains(id) && present(id) != null;
    }

    private boolean expire(int seat, int move) {
        List<TurnStep> steps = duel == null || seat < 0 ? null : duel.match().expire(seat, move);
        if (steps == null) return false;
        for (Seat at : duel.seats()) {
            if (level.getPlayerByUUID(at.player()) instanceof ServerPlayer player) sendSteps(player, duel.match(), steps);
        }
        onlookers.tell(steps(duel.match(), steps));
        await(steps);
        setChanged();
        return true;
    }

    /** The next decision is due once these steps have been seen. */
    private void await(List<TurnStep> steps) {
        thinking = 0;
        patience = patience(steps.size());
    }

    // --- onlookers ---

    /** Whether this player plays here or looks at the table. */
    private boolean takesPart(UUID player) {
        return atTable.contains(player) || (duel != null ? duel.seat(player) >= 0 : player.equals(seated));
    }

    private TableNet.Shown view(TableMatch match) {
        UUID host = duel != null ? duel.seats().get(0).player() : seated;
        Optional<UUID> other = duel != null ? Optional.of(duel.seats().get(1).player())
                : Optional.ofNullable(matches.get(seated)).flatMap(Solo::partner).map(Partner::id);
        int facing = duel != null ? duel.seats().get(0).facing() : seatedFacing;
        return new TableNet.Shown(match.state(), host, other, facing);
    }

    /** Follows who plays here now: a match left waiting disappears from sight until its player returns. */
    private void showMatch() {
        Solo solo = present(seated) == null ? null : matches.get(seated);
        onlookers.show(duel != null ? duel.match() : solo == null ? null : solo.match());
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
        tellRules(player);
        dropStaleOffer();
        String other = takenBy(player);
        if (other != null) {
            player.sendOverlayMessage(Component.translatable("farkle.table.taken", other));
            return;
        }
        if (duel == null && offer == null) {
            // The seat is taken anew, from whichever side they come.
            boolean back = player.getUUID().equals(seated);
            int before = seatedFacing;
            seated = null;
            sit(player);
            if (back && before != seatedFacing) onlookers.forget(); // shown anew from there
        }
        atTable.add(player.getUUID());
        send(player, true);
        tellSeats();
        showMatch();
    }

    private static void tellRules(ServerPlayer player) {
        TableNet.toPlayer.accept(player, new TableNet.Terms(FarkleConfig.get().rules()));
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
            rival = new Rival(Rival.Phase.PLAYING, across.name(), Optional.of(across.player()), 0,
                    duel.seats().get(seat).facing());
        } else if (offer != null) {
            boolean host = offer.host().player().equals(id);
            int facing = offer.host().facing();
            rival = new Rival(host ? Rival.Phase.WAITING : Rival.Phase.INVITED, offer.host().name(),
                    Optional.empty(), offer.settings().target(), host ? facing : opposite(facing), offer.stake());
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
        return new Seat(player.getUUID(), player.getScoreboardName(), Direction.getApproximateNearest(x, 0, z).get2DDataValue());
    }

    public void receive(ServerPlayer player, TableNet.Request request) {
        UUID id = player.getUUID();
        if (request.kind() == TableNet.Request.Kind.LEAVE) {
            menus.remove(id);
            atTable.remove(id);
            if (id.equals(seated)) {
                seated = null;
                Solo solo = matches.get(id);
                if (solo != null && solo.match().move() == 0) drop(id); // nobody has come to it yet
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
        onlookers.tell(pick);
    }

    private boolean start(ServerPlayer player, TableNet.Request request) {
        UUID id = player.getUUID();
        Stake stake = request.stake();
        if (duel != null || !owns(player, request.kit(), stake)) return false;
        if (offer != null) {
            // The answer names the goal and the stake of the offer it belongs to.
            if (!request.duel() || offer.host().player().equals(id)
                    || request.settings().target() != offer.settings().target() || !stake.answers(offer.stake())) return false;
            ServerPlayer host = present(offer.host().player());
            if (!owns(host, offer.kit(), offer.stake())) { // the host has put the dice or the stake away since
                offer = null;
                send(host, false);
                return false;
            }
            // A pouch whose last die is played for may not be the one they use any more.
            PouchKind first = DicePouch.make(host), other = DicePouch.make(player);
            Purse.take(host, offer.stake());
            Purse.take(player, stake);
            Seat second = new Seat(id, player.getScoreboardName(), opposite(offer.host().facing()));
            duel = new Duel(List.of(offer.host(), second), TableMatch.duel(offer.settings(), offer.kit(), request.kit(),
                    List.of(offer.stake(), stake), RANDOM).with(first, other));
            offer = null;
            seated = null;
            Arrays.fill(away, 0);
            send(host, false);
            send(player, false);
            showMatch();
            tellRules(host); // they may have changed since these two sat down
            tellRules(player);
            List<TurnStep> steps = duel.match().begin();
            await(steps);
            setChanged();
            sendSteps(host, duel.match(), steps);
            sendSteps(player, duel.match(), steps);
            onlookers.tell(steps(duel.match(), steps));
            return true;
        }
        if (matches.containsKey(id)) return false;
        if (request.duel()) {
            if (!FarkleConfig.get().stakes) stake = Stake.NONE;
            if (!stake.isAllowed()) return false;
            offer = new Offer(seatOf(player), request.settings(), request.kit(), stake);
            seated = null;
            return false; // answered with the state of waiting
        }
        if (matches.size() >= MAX_WAITING) drop(matches.keySet().iterator().next());
        if (request.neighbour().isPresent()) return startWith(player, request);
        TableMatch match = new TableMatch(request.settings(), request.kit(), RANDOM)
                .with(DicePouch.make(player), PouchKind.PLAIN);
        matches.put(id, new Solo(match, Optional.empty()));
        menus.remove(id);
        showMatch();
        begin(id, match);
        return true;
    }

    /** The match exists from now on, but its first throw waits until the one who has been asked sits at the table. */
    private boolean startWith(ServerPlayer player, TableNet.Request request) {
        UUID asked = request.neighbour().get();
        Neighbour other = ((ServerLevel) level).getEntity(asked) instanceof Mob mob ? Neighbour.of(mob) : null;
        Partner partner = new Partner(asked, other == null ? "?" : other.name());
        if (other == null || !ask(partner)) {
            player.sendOverlayMessage(Component.translatable("farkle.guest.busy", partner.name()));
            return false;
        }
        MatchSettings settings = new MatchSettings(request.settings().target(), other.difficulty(), other.style());
        Stake stake = against(other, request.stake());
        TableMatch match = TableMatch.guest(settings, request.kit(), stake, RANDOM).with(DicePouch.make(player), PouchKind.PLAIN);
        Purse.take(player, stake);
        matches.put(player.getUUID(), new Solo(match, Optional.of(partner)));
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
        Optional<DieKind> gift = duel == null ? gift(match) : Optional.empty();
        TableNet.toPlayer.accept(player, new TableNet.Steps(worldPosition, match.move(), steps, gift));
        List<TurnStep> seen = TableMatch.seenByRival(request.mask(), bank, steps);
        onlookers.tell(new TableNet.Steps(worldPosition, match.move(), seen, gift));
        if (duel != null) {
            UUID rival = duel.seats().get(1 - seat).player();
            if (level.getPlayerByUUID(rival) instanceof ServerPlayer other) sendSteps(other, match, seen);
            await(seen);
        }
        if (match.over()) {
            // Somebody of this world takes what they have won with them.
            if (duel != null) {
                int loser = 1 - match.winner();
                pay(duel.seats().get(match.winner()).player(), match.pot());
                if (!attends(loser)) report(loser, "farkle.table.missed", "farkle.table.paid", match.stake(loser));
            } else if (match.winner() == FarkleGame.HOST) pay(id, match.pot().plus(Stake.of(0, gift.orElse(null))));
            if (duel == null) end(id);
            else {
                duel = null;
                onlookers.forget();
            }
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
            Solo solo = matches.get(id);
            if (solo != null && (solo.match().move() == 0 || widowed(solo))) {
                drop(id);
            } else if (matches.remove(id) != null) {
                onlookers.over(FarkleGame.RIVAL);
            }
        }
        setChanged();
        return true;
    }

    /** The match between two people ends before its goal is reached: this side has given up or has not come back. */
    private void lose(int seat, Rival.Phase how) {
        Seat loser = duel.seats().get(seat), winner = duel.seats().get(1 - seat);
        pay(winner.player(), duel.match().pot());
        if (how == Rival.Phase.LOST) report(seat, "farkle.table.lost", "farkle.table.paid", duel.match().stake(seat));
        if (!attends(1 - seat)) report(1 - seat, "farkle.table.won", "farkle.table.prize", duel.match().pot());
        duel = null;
        onlookers.over(1 - seat);
        if (level.getPlayerByUUID(winner.player()) instanceof ServerPlayer player) {
            TableNet.toPlayer.accept(player, new TableNet.State(worldPosition, false, Optional.empty(),
                    Optional.of(new Rival(how, loser.name(), Optional.of(loser.player()), 0, winner.facing()))));
        }
        setChanged();
    }

    /** This side does not see how the match ends and has to be told, with what it loses or gets. */
    private void report(int seat, String news, String about, Stake stake) {
        MutableComponent text = Component.translatable(news, duel.seats().get(1 - seat).name());
        if (!stake.isEmpty()) text.append("\n").append(Component.translatable(about, Purse.describe(stake)));
        Letters.send(level.getServer(), duel.seats().get(seat).player(), text);
    }

    /** The table is taken away or destroyed, and with it whatever is played here. */
    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level instanceof ServerLevel) broken();
    }

    private void broken() {
        dismiss();
        Set<UUID> players = new LinkedHashSet<>();
        if (duel != null) duel.seats().forEach(seat -> players.add(seat.player()));
        for (UUID id : atTable) if (matches.containsKey(id)) players.add(id);
        for (UUID id : players) {
            Component text = Component.translatable("farkle.table.broken");
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
            if (player != null) player.sendOverlayMessage(text);
            else Letters.send(level.getServer(), id, text);
        }
        // Everybody gets back what is theirs; for those who are not here it lies where the table was.
        if (duel != null) for (int seat = 0; seat < 2; seat++) pay(duel.seats().get(seat).player(), duel.match().stake(seat));
        duel = null;
        for (UUID id : List.copyOf(matches.keySet())) drop(id);
        for (Stake left : owed.values()) Purse.drop(level, worldPosition, left);
        owed.clear();
    }

    private void sendSteps(ServerPlayer player, TableMatch match, List<TurnStep> steps) {
        TableNet.toPlayer.accept(player, steps(match, steps));
    }

    private TableNet.Steps steps(TableMatch match, List<TurnStep> steps) {
        return new TableNet.Steps(worldPosition, match.move(), steps);
    }

    // A die lies on the table as a stake or is played with, not both.
    private static boolean owns(ServerPlayer player, List<DieKind> kit, Stake stake) {
        List<DieKind> pouch = DicePouch.atTable(player);
        for (DieKind kind : DieKind.values()) {
            int needed = Collections.frequency(kit, kind) + Collections.frequency(stake.dice(), kind);
            if (kind != DieKind.ORDINARY && needed > Collections.frequency(pouch, kind)) return false;
        }
        return Purse.holds(player, stake);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        if (!matches.isEmpty()) {
            out.store("matches", Saved.CODEC, matches.entrySet().stream()
                    .map(e -> new Saved(e.getKey(), e.getValue().match().state(), e.getValue().partner())).toList());
        }
        if (duel != null) out.store("duel", Duel.CODEC, duel);
        if (!owed.isEmpty()) {
            out.store("owed", Owed.CODEC, owed.entrySet().stream().map(e -> new Owed(e.getKey(), e.getValue())).toList());
        }
    }

    private static <T> void save(CompoundTag tag, String key, Codec<T> codec, T value) {
        codec.encodeStart(NbtOps.INSTANCE,
                value).resultOrPartial(FarkleMod.LOG::error).ifPresent(saved -> tag.put(key, saved));
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        in.read("attended", Attendee.CODEC.listOf()).ifPresent(here -> { // sent to the clients, never saved
            told = List.copyOf(here);
            atTable.clear();
            here.forEach(one -> atTable.add(one.id()));
            came.keySet().retainAll(atTable);
            long since = Util.getMillis() - (found ? 0 : 60_000);
            atTable.forEach(id -> came.putIfAbsent(id, since));
            found = true;
        });
        in.read("sitters", Sitter.CODEC.listOf()).ifPresent(seats -> sitters = List.copyOf(seats));
        matches.clear();
        in.read("matches", Saved.CODEC)
                .ifPresent(list -> list.forEach(s -> matches.put(s.player(),
                new Solo(new TableMatch(s.match(), RANDOM), s.partner()))));
        duel = in.read("duel", Duel.CODEC).orElse(null);
        owed.clear();
        in.read("owed", Owed.CODEC).ifPresent(list -> list.forEach(o -> owed.merge(o.player(), o.stake(), Stake::plus)));
    }
}
