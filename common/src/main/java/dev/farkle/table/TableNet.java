package dev.farkle.table;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.farkle.DicePouch;
import dev.farkle.FarkleConfig;
import dev.farkle.FarkleMod;
import dev.farkle.block.DiceTableBlockEntity;
import dev.farkle.game.DieKind;
import dev.farkle.game.FarkleGame;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.MatchState;
import dev.farkle.game.PouchKind;
import dev.farkle.game.Stake;
import dev.farkle.game.TurnStep;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Messages between a table on the server and the players at it. Each loader registers them and fills in the senders. */
public final class TableNet {
    /** Whoever is further away than this, in blocks, is not told what happens at a table. */
    public static final double SIGHT = 48;
    public static BiConsumer<ServerPlayer, CustomPacketPayload> toPlayer;
    public static Consumer<CustomPacketPayload> toServer;

    private static final Codec<Integer> DICE_MASK = Codec.intRange(0, 63);
    private static final Codec<Integer> HOVER = Codec.intRange(-1, 5);
    private static final Codec<List<Integer>> FACES = Codec.intRange(1, 6).listOf(6, 6);
    private static final Codec<List<DieKind>> KIT = byName(DieKind.class).listOf(6, 6);

    private static final Codec<MatchSettings> SETTINGS = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.validate(n -> MatchSettings.TARGETS.contains(n) ? DataResult.success(n)
                    : DataResult.error(() -> "Invalid target " + n)).fieldOf("target").forGetter(MatchSettings::target),
            byName(MatchSettings.Difficulty.class).fieldOf("difficulty").forGetter(MatchSettings::difficulty),
            byName(MatchSettings.Style.class).fieldOf("style").forGetter(MatchSettings::style)
    ).apply(i, MatchSettings::new));

    public static final Codec<Stake> STAKE = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(0, 1 << 20).optionalFieldOf("emeralds", 0).forGetter(Stake::emeralds),
            byName(DieKind.class).listOf().optionalFieldOf("dice", List.of()).forGetter(Stake::dice)
    ).apply(i, Stake::new));

    public static final Codec<MatchState> MATCH = RecordCodecBuilder.create(i -> i.group(
            SETTINGS.fieldOf("settings").forGetter(MatchState::settings),
            KIT.fieldOf("kit").forGetter(MatchState::kit),
            Codec.INT.listOf(2, 2).fieldOf("totals").forGetter(MatchState::totals),
            FACES.fieldOf("dice").forGetter(MatchState::dice),
            DICE_MASK.fieldOf("kept").forGetter(MatchState::kept),
            Codec.INT.fieldOf("turn_score").forGetter(MatchState::turnScore),
            Codec.LONG.fieldOf("seed").forGetter(MatchState::seed),
            Codec.INT.fieldOf("move").forGetter(MatchState::move),
            Codec.BOOL.optionalFieldOf("duel", false).forGetter(MatchState::duel),
            KIT.optionalFieldOf("rival_kit", FarkleGame.ORDINARY).forGetter(MatchState::rivalKit),
            Codec.intRange(0, 1).optionalFieldOf("current", 0).forGetter(MatchState::current),
            STAKE.listOf(2, 2).optionalFieldOf("stakes", Stake.NOTHING).forGetter(MatchState::stakes),
            byName(PouchKind.class).listOf(2, 2).optionalFieldOf("cups", PouchKind.BOTH_PLAIN).forGetter(MatchState::cups)
    ).apply(i, MatchState::new));

    private static final Codec<TurnStep> STEP = RecordCodecBuilder.create(i -> i.group(
            FACES.optionalFieldOf("faces", List.of()).forGetter(TurnStep::faces),
            Codec.LONG.optionalFieldOf("seed", 0L).forGetter(TurnStep::seed),
            DICE_MASK.optionalFieldOf("mask", 0).forGetter(TurnStep::mask),
            Codec.BOOL.optionalFieldOf("bank", false).forGetter(TurnStep::bank),
            Codec.BOOL.optionalFieldOf("late", false).forGetter(TurnStep::late)
    ).apply(i, TurnStep::new));

    private TableNet() {
    }

    /** How a loader is told about the messages. Whatever arrives on the server is handled on its thread. */
    public interface Channel {
        <T extends CustomPacketPayload> void toServer(CustomPacketPayload.Type<T> type, StreamCodec<ByteBuf, T> codec,
                                                      BiConsumer<ServerPlayer, T> receiver);

        <T extends CustomPacketPayload> void toClient(CustomPacketPayload.Type<T> type, StreamCodec<ByteBuf, T> codec);
    }

    public static void register(Channel channel) {
        channel.toServer(Request.TYPE, Request.CODEC, TableNet::receive);
        channel.toServer(Handle.TYPE, Handle.CODEC, TableNet::receive);
        channel.toServer(Inspect.TYPE, Inspect.CODEC, TableNet::receive);
        channel.toClient(State.TYPE, State.CODEC);
        channel.toClient(Steps.TYPE, Steps.CODEC);
        channel.toClient(Around.TYPE, Around.CODEC);
        channel.toClient(Pick.TYPE, Pick.CODEC);
        channel.toClient(Watch.TYPE, Watch.CODEC);
        channel.toClient(Look.TYPE, Look.CODEC);
        channel.toClient(Terms.TYPE, Terms.CODEC);
    }

    private static <T> StreamCodec<ByteBuf, T> message(Codec<T> codec) {
        return ByteBufCodecs.fromCodec(codec, NbtAccounter::defaultQuota);
    }

    static <E extends Enum<E>> Codec<E> byName(Class<E> type) {
        return Codec.STRING.comapFlatMap(name -> {
            for (E value : type.getEnumConstants()) if (value.name().equals(name)) return DataResult.success(value);
            return DataResult.error(() -> "Unknown " + type.getSimpleName() + ' ' + name);
        }, Enum::name);
    }

    /**
     * The other person at the table, or somebody of this world who plays there.
     *
     * @param id     the opponent in a match, whose hands are shown
     * @param target the goal this person offers to play to, or 0
     * @param facing where the addressee looks from their seat, a horizontal direction index, or -1 to choose freely
     * @param stake  what this person offers to play for
     */
    public record Rival(Phase phase, String name, Optional<UUID> id, int target, int facing, Stake stake) {
        public Rival(Phase phase, String name, Optional<UUID> id, int target, int facing) {
            this(phase, name, id, target, facing, Stake.NONE);
        }

        public enum Phase {
            /** The table is taken by somebody who does not look for an opponent. */
            BUSY,
            /** The addressee has offered a match and nobody has joined yet. */
            WAITING,
            /** This person offers a match to the addressee. */
            INVITED,
            PLAYING,
            /** This person has given up. */
            GONE,
            /** This person has left the table and has not come back in time. */
            LOST;

            /** The match is over before anyone has reached its goal. */
            public boolean ended() {
                return this == GONE || this == LOST;
            }
        }

        static final Codec<Rival> CODEC = RecordCodecBuilder.create(i -> i.group(
                byName(Phase.class).fieldOf("phase").forGetter(Rival::phase),
                Codec.STRING.fieldOf("name").forGetter(Rival::name),
                UUIDUtil.CODEC.optionalFieldOf("id").forGetter(Rival::id),
                Codec.INT.fieldOf("target").forGetter(Rival::target),
                Codec.intRange(-1, 3).fieldOf("facing").forGetter(Rival::facing),
                STAKE.optionalFieldOf("stake", Stake.NONE).forGetter(Rival::stake)
        ).apply(i, Rival::new));
    }

    /**
     * What the player wants. The server decides whether it happens.
     *
     * @param hover     the die the player points at while choosing, or -1
     * @param neighbour somebody nearby who is asked to play a match that starts
     * @param stake     what the player puts on the table for it
     */
    public record Request(BlockPos table, Kind kind, int move, int mask, int hover, MatchSettings settings, List<DieKind> kit,
                          boolean duel, Optional<UUID> neighbour, Stake stake)
            implements CustomPacketPayload {
        public enum Kind {
            OPEN, START, PICK, ROLL, BANK,
            /** The time to decide is over. */
            EXPIRE,
            GIVE_UP, LEAVE
        }

        public static final Type<Request> TYPE = new Type<>(FarkleMod.id("request"));
        public static final StreamCodec<ByteBuf, Request> CODEC = message(RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("table").forGetter(Request::table),
                byName(Kind.class).fieldOf("kind").forGetter(Request::kind),
                Codec.INT.fieldOf("move").forGetter(Request::move),
                DICE_MASK.fieldOf("mask").forGetter(Request::mask),
                HOVER.optionalFieldOf("hover", -1).forGetter(Request::hover),
                SETTINGS.optionalFieldOf("settings", MatchSettings.DEFAULT).forGetter(Request::settings),
                KIT.optionalFieldOf("kit", FarkleGame.ORDINARY).forGetter(Request::kit),
                Codec.BOOL.optionalFieldOf("duel", false).forGetter(Request::duel),
                UUIDUtil.CODEC.optionalFieldOf("neighbour").forGetter(Request::neighbour),
                STAKE.optionalFieldOf("stake", Stake.NONE).forGetter(Request::stake)
        ).apply(i, Request::new)));

        public static Request start(BlockPos table, MatchSettings settings, List<DieKind> kit, boolean duel) {
            return new Request(table, Kind.START, 0, 0, -1, settings, kit.isEmpty() ? FarkleGame.ORDINARY : kit, duel,
                    Optional.empty(), Stake.NONE);
        }

        public static Request ask(BlockPos table, MatchSettings settings, List<DieKind> kit, UUID neighbour) {
            return new Request(table, Kind.START, 0, 0, -1, settings, kit.isEmpty() ? FarkleGame.ORDINARY : kit, false,
                    Optional.of(neighbour), Stake.NONE);
        }

        public static Request of(BlockPos table, Kind kind, int move, int mask) {
            return new Request(table, kind, move, mask, -1, MatchSettings.DEFAULT, FarkleGame.ORDINARY, false, Optional.empty(),
                    Stake.NONE);
        }

        public static Request pick(BlockPos table, int move, int mask, int hover) {
            return new Request(table, Kind.PICK, move, mask, hover, MatchSettings.DEFAULT, FarkleGame.ORDINARY, false,
                    Optional.empty(), Stake.NONE);
        }

        /** The same for a stake. */
        public Request playingFor(Stake stake) {
            return new Request(table, kind, move, mask, hover, settings, kit, duel, neighbour, stake);
        }

        @Override
        public Type<Request> type() {
            return TYPE;
        }
    }

    /**
     * What the player does with their dice pouch before a match, for the others to see.
     *
     * @param die the die it is about, numbered as in {@link Pouch}; when it opens, the {@link DieKind} that is kept back as
     *            a stake, or -1
     */
    public record Handle(BlockPos table, Act act, int die, float yaw, float pitch) implements CustomPacketPayload {
        public enum Act { OPEN, SWAP, LIFT, TURN, PUT_BACK, CANCEL, THROW, STOW }

        public static final Type<Handle> TYPE = new Type<>(FarkleMod.id("handle"));
        public static final StreamCodec<ByteBuf, Handle> CODEC = message(RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("table").forGetter(Handle::table),
                byName(Act.class).fieldOf("act").forGetter(Handle::act),
                Codec.INT.optionalFieldOf("die", -1).forGetter(Handle::die),
                Codec.FLOAT.optionalFieldOf("yaw", 0f).forGetter(Handle::yaw),
                Codec.FLOAT.optionalFieldOf("pitch", 0f).forGetter(Handle::pitch)
        ).apply(i, Handle::new)));

        public static Handle of(BlockPos table, Act act, int die) {
            return new Handle(table, act, die, 0, 0);
        }

        @Override
        public Type<Handle> type() {
            return TYPE;
        }
    }

    /** Everything about the table that concerns the addressee. Without a match and a rival they may set up a new one. */
    public record State(BlockPos table, boolean open, Optional<MatchState> match, Optional<Rival> rival)
            implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(FarkleMod.id("state"));
        public static final StreamCodec<ByteBuf, State> CODEC = message(RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("table").forGetter(State::table),
                Codec.BOOL.fieldOf("open").forGetter(State::open),
                MATCH.optionalFieldOf("match").forGetter(State::match),
                Rival.CODEC.optionalFieldOf("rival").forGetter(State::rival)
        ).apply(i, State::new)));

        @Override
        public Type<State> type() {
            return TYPE;
        }
    }

    /**
     * Who stands near the table and would play, for somebody who is about to choose an opponent.
     *
     * @param chosen the one who has offered them a match; the table opens for it
     */
    public record Around(BlockPos table, List<Neighbour> neighbours, Optional<UUID> chosen) implements CustomPacketPayload {
        public static final Type<Around> TYPE = new Type<>(FarkleMod.id("around"));
        public static final StreamCodec<ByteBuf, Around> CODEC = message(RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("table").forGetter(Around::table),
                Neighbour.CODEC.listOf().fieldOf("neighbours").forGetter(Around::neighbours),
                UUIDUtil.CODEC.optionalFieldOf("chosen").forGetter(Around::chosen)
        ).apply(i, Around::new)));

        @Override
        public Type<Around> type() {
            return TYPE;
        }
    }

    /** The rules of this world, told to everybody who sits down. */
    public record Terms(FarkleConfig.Rules rules) implements CustomPacketPayload {
        public static final Type<Terms> TYPE = new Type<>(FarkleMod.id("terms"));
        public static final StreamCodec<ByteBuf, Terms> CODEC = message(
                FarkleConfig.Rules.CODEC.xmap(Terms::new, Terms::rules));

        @Override
        public Type<Terms> type() {
            return TYPE;
        }
    }

    /**
     * What happened after the player's decision, to be animated in order.
     *
     * @param gift a die the winner gets besides the stakes, once the match is over
     */
    public record Steps(BlockPos table, int move, List<TurnStep> steps, Optional<DieKind> gift) implements CustomPacketPayload {
        public static final Type<Steps> TYPE = new Type<>(FarkleMod.id("steps"));
        public static final StreamCodec<ByteBuf, Steps> CODEC = message(RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("table").forGetter(Steps::table),
                Codec.INT.fieldOf("move").forGetter(Steps::move),
                STEP.listOf().fieldOf("steps").forGetter(Steps::steps),
                byName(DieKind.class).optionalFieldOf("gift").forGetter(Steps::gift)
        ).apply(i, Steps::new)));

        public Steps(BlockPos table, int move, List<TurnStep> steps) {
            this(table, move, steps, Optional.empty());
        }

        @Override
        public Type<Steps> type() {
            return TYPE;
        }
    }

    /** The dice a person has picked so far, and the one they point at or -1, for those who watch them choose. */
    public record Pick(BlockPos table, int move, int mask, int hover) implements CustomPacketPayload {
        public static final Type<Pick> TYPE = new Type<>(FarkleMod.id("pick"));
        public static final StreamCodec<ByteBuf, Pick> CODEC = message(RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("table").forGetter(Pick::table),
                Codec.INT.fieldOf("move").forGetter(Pick::move),
                DICE_MASK.fieldOf("mask").forGetter(Pick::mask),
                HOVER.optionalFieldOf("hover", -1).forGetter(Pick::hover)
        ).apply(i, Pick::new)));

        @Override
        public Type<Pick> type() {
            return TYPE;
        }
    }

    /**
     * A match for the people around the table, as its first player sees it.
     *
     * @param guest the second person or somebody of this world, absent against the bot
     * @param facing where the first player looks
     */
    public record Shown(MatchState match, UUID host, Optional<UUID> guest, int facing) {
        static final Codec<Shown> CODEC = RecordCodecBuilder.create(i -> i.group(
                MATCH.fieldOf("match").forGetter(Shown::match),
                UUIDUtil.CODEC.fieldOf("host").forGetter(Shown::host),
                UUIDUtil.CODEC.optionalFieldOf("guest").forGetter(Shown::guest),
                Codec.intRange(0, 3).fieldOf("facing").forGetter(Shown::facing)
        ).apply(i, Shown::new));
    }

    /**
     * What onlookers see on this table from now on; steps follow as for the players.
     *
     * @param winner the side that has won the match they have seen until now because the other one has given up
     */
    public record Watch(BlockPos table, Optional<Shown> shown, Optional<Integer> winner) implements CustomPacketPayload {
        public Watch(BlockPos table, Optional<Shown> shown) {
            this(table, shown, Optional.empty());
        }

        public static final Type<Watch> TYPE = new Type<>(FarkleMod.id("watch"));
        public static final StreamCodec<ByteBuf, Watch> CODEC = message(RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("table").forGetter(Watch::table),
                Shown.CODEC.optionalFieldOf("shown").forGetter(Watch::shown),
                Codec.intRange(0, 1).optionalFieldOf("winner").forGetter(Watch::winner)
        ).apply(i, Watch::new)));

        @Override
        public Type<Watch> type() {
            return TYPE;
        }
    }

    /** The player looks at the dice of a pouch in their hand; {@code die} is its place in the pouch. */
    public record Inspect(boolean offhand, boolean open, int die, float yaw, float pitch) implements CustomPacketPayload {
        public static final Type<Inspect> TYPE = new Type<>(FarkleMod.id("inspect"));
        public static final StreamCodec<ByteBuf, Inspect> CODEC = message(RecordCodecBuilder.create(i -> i.group(
                Codec.BOOL.fieldOf("offhand").forGetter(Inspect::offhand),
                Codec.BOOL.fieldOf("open").forGetter(Inspect::open),
                Codec.INT.fieldOf("die").forGetter(Inspect::die),
                Codec.FLOAT.fieldOf("yaw").forGetter(Inspect::yaw),
                Codec.FLOAT.fieldOf("pitch").forGetter(Inspect::pitch)
        ).apply(i, Inspect::new)));

        @Override
        public Type<Inspect> type() {
            return TYPE;
        }
    }

    /**
     * The same for those around, repeated every second.
     *
     * @param kind the die held above the pouch, absent when that is empty
     */
    public record Look(UUID player, boolean open, int die, Optional<DieKind> kind, float yaw,
            float pitch) implements CustomPacketPayload {
        public static final Type<Look> TYPE = new Type<>(FarkleMod.id("look"));
        public static final StreamCodec<ByteBuf, Look> CODEC = message(RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("player").forGetter(Look::player),
                Codec.BOOL.fieldOf("open").forGetter(Look::open),
                Codec.INT.fieldOf("die").forGetter(Look::die),
                byName(DieKind.class).optionalFieldOf("kind").forGetter(Look::kind),
                Codec.FLOAT.fieldOf("yaw").forGetter(Look::yaw),
                Codec.FLOAT.fieldOf("pitch").forGetter(Look::pitch)
        ).apply(i, Look::new)));

        @Override
        public Type<Look> type() {
            return TYPE;
        }
    }

    // --- on the server, on its own thread ---

    /** Whether there is such a die is looked up here. */
    public static void receive(ServerPlayer player, Inspect inspect) {
        if (!Float.isFinite(inspect.yaw()) || !Float.isFinite(inspect.pitch())) return;
        var pouch = player.getItemInHand(inspect.offhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        List<DieKind> dice = DicePouch.is(pouch) ? DicePouch.contents(pouch) : List.of();
        boolean there = inspect.die() >= 0 && inspect.die() < dice.size();
        var look = new Look(player.getUUID(), inspect.open() && DicePouch.is(pouch), inspect.die(),
                there ? Optional.of(dice.get(inspect.die())) : Optional.empty(), inspect.yaw(), inspect.pitch());
        for (ServerPlayer other : player.level().players()) {
            if (other != player && other.distanceToSqr(player) <= SIGHT * SIGHT) toPlayer.accept(other, look);
        }
    }

    public static void receive(ServerPlayer player, Request request) {
        var table = table(player, request.table());
        if (table != null) table.receive(player, request);
    }

    public static void receive(ServerPlayer player, Handle handle) {
        var table = table(player, handle.table());
        if (table != null) table.handle(player, handle);
    }

    // The table at this place, if it is loaded, or null.
    private static @Nullable DiceTableBlockEntity table(ServerPlayer player, BlockPos pos) {
        return player.level().isLoaded(pos)
                && player.level().getBlockEntity(pos) instanceof DiceTableBlockEntity table ? table : null;
    }
}
