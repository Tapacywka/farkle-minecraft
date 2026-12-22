package dev.farkle.table;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.farkle.FarkleMod;
import dev.farkle.game.DieKind;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.MatchState;
import dev.farkle.game.TurnStep;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Messages between a table on the server and the players at it. Each loader registers them and fills in the senders. */
public final class TableNet {

    public static BiConsumer<ServerPlayer, CustomPacketPayload> toPlayer;
    public static Consumer<CustomPacketPayload> toServer;

    private static final Codec<Integer> DICE_MASK = Codec.intRange(0, 63);
    private static final Codec<List<Integer>> FACES = Codec.intRange(1, 6).listOf(6, 6);

    private static <E extends Enum<E>> Codec<E> byName(Class<E> type) {
        return Codec.STRING.comapFlatMap(name -> {
            for (E value : type.getEnumConstants()) if (value.name().equals(name)) return DataResult.success(value);
            return DataResult.error(() -> "Unknown " + type.getSimpleName() + ' ' + name);
        }, Enum::name);
    }

    private static final Codec<List<DieKind>> KIT = byName(DieKind.class).listOf(6, 6);

    private static final Codec<MatchSettings> SETTINGS = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.validate(n -> MatchSettings.TARGETS.contains(n) ? DataResult.success(n)
                    : DataResult.error(() -> "Invalid target " + n)).fieldOf("target").forGetter(MatchSettings::target),
            byName(MatchSettings.Difficulty.class).fieldOf("difficulty").forGetter(MatchSettings::difficulty),
            byName(MatchSettings.Style.class).fieldOf("style").forGetter(MatchSettings::style)
    ).apply(i, MatchSettings::new));

    public static final Codec<MatchState> MATCH = RecordCodecBuilder.create(i -> i.group(
            SETTINGS.fieldOf("settings").forGetter(MatchState::settings),
            KIT.fieldOf("kit").forGetter(MatchState::kit),
            Codec.INT.listOf(2, 2).fieldOf("totals").forGetter(MatchState::totals),
            FACES.fieldOf("dice").forGetter(MatchState::dice),
            DICE_MASK.fieldOf("kept").forGetter(MatchState::kept),
            Codec.INT.fieldOf("turn_score").forGetter(MatchState::turnScore),
            Codec.LONG.fieldOf("seed").forGetter(MatchState::seed),
            Codec.INT.fieldOf("move").forGetter(MatchState::move)
    ).apply(i, MatchState::new));

    private static final Codec<TurnStep> STEP = RecordCodecBuilder.create(i -> i.group(
            FACES.optionalFieldOf("faces", List.of()).forGetter(TurnStep::faces),
            Codec.LONG.optionalFieldOf("seed", 0L).forGetter(TurnStep::seed),
            DICE_MASK.optionalFieldOf("mask", 0).forGetter(TurnStep::mask),
            Codec.BOOL.optionalFieldOf("bank", false).forGetter(TurnStep::bank)
    ).apply(i, TurnStep::new));

    /** What the player wants. The server decides whether it happens. */
    public record Request(BlockPos table, Kind kind, int move, int mask, MatchSettings settings, List<DieKind> kit)
            implements CustomPacketPayload {
        public enum Kind { START, ROLL, BANK, GIVE_UP, LEAVE }

        private static final List<DieKind> NO_KIT = java.util.Collections.nCopies(6, DieKind.ORDINARY);
        public static final Type<Request> TYPE = new Type<>(FarkleMod.id("request"));
        public static final StreamCodec<ByteBuf, Request> CODEC = ByteBufCodecs.fromCodec(RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("table").forGetter(Request::table),
                byName(Kind.class).fieldOf("kind").forGetter(Request::kind),
                Codec.INT.fieldOf("move").forGetter(Request::move),
                DICE_MASK.fieldOf("mask").forGetter(Request::mask),
                SETTINGS.optionalFieldOf("settings", MatchSettings.DEFAULT).forGetter(Request::settings),
                KIT.optionalFieldOf("kit", NO_KIT).forGetter(Request::kit)
        ).apply(i, Request::new)));

        public static Request start(BlockPos table, MatchSettings settings, List<DieKind> kit) {
            return new Request(table, Kind.START, 0, 0, settings, kit.isEmpty() ? NO_KIT : kit);
        }

        public static Request of(BlockPos table, Kind kind, int move, int mask) {
            return new Request(table, kind, move, mask, MatchSettings.DEFAULT, NO_KIT);
        }

        @Override
        public Type<Request> type() {
            return TYPE;
        }
    }

    /** The whole match: when sitting down, or to put a client right after a refused request. */
    public record State(BlockPos table, boolean open, Optional<MatchState> match) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(FarkleMod.id("state"));
        public static final StreamCodec<ByteBuf, State> CODEC = ByteBufCodecs.fromCodec(RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("table").forGetter(State::table),
                Codec.BOOL.fieldOf("open").forGetter(State::open),
                MATCH.optionalFieldOf("match").forGetter(State::match)
        ).apply(i, State::new)));

        @Override
        public Type<State> type() {
            return TYPE;
        }
    }

    /** What happened after the player's decision, to be animated in order. */
    public record Steps(BlockPos table, int move, List<TurnStep> steps) implements CustomPacketPayload {
        public static final Type<Steps> TYPE = new Type<>(FarkleMod.id("steps"));
        public static final StreamCodec<ByteBuf, Steps> CODEC = ByteBufCodecs.fromCodec(RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("table").forGetter(Steps::table),
                Codec.INT.fieldOf("move").forGetter(Steps::move),
                STEP.listOf().fieldOf("steps").forGetter(Steps::steps)
        ).apply(i, Steps::new)));

        @Override
        public Type<Steps> type() {
            return TYPE;
        }
    }

    private TableNet() {
    }

    /** Runs on the server thread. The position comes from the client, so nothing about it is trusted. */
    public static void receive(ServerPlayer player, Request request) {
        if (player.level().isLoaded(request.table())
                && player.level().getBlockEntity(request.table()) instanceof dev.farkle.block.DiceTableBlockEntity table) {
            table.receive(player, request);
        }
    }
}
