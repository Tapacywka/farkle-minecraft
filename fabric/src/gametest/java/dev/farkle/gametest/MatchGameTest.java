package dev.farkle.gametest;

import dev.farkle.FarkleConfig;
import dev.farkle.FarkleMod;
import dev.farkle.block.DiceTableBlockEntity;
import dev.farkle.game.DieKind;
import dev.farkle.game.FarkleRules;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.MatchState;
import dev.farkle.game.TurnStep;
import dev.farkle.table.Pouch;
import dev.farkle.table.Sitter;
import dev.farkle.table.TableNet;
import dev.farkle.table.TableNet.Request;
import dev.farkle.table.TableNet.Rival;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** Matches as the server runs them: what a player may ask for, and what stays at the table. */
public class MatchGameTest {
    private static final List<DieKind> PLAIN = Collections.nCopies(6, DieKind.ORDINARY);
    static final Map<UUID, List<CustomPacketPayload>> SENT = new HashMap<>();
    /** The rules of the world everybody has been told about, apart from the rest. */
    private static final Map<UUID, TableNet.Terms> TERMS = new HashMap<>();
    private static boolean listening;

    static void listen() {
        if (listening) return;
        listening = true;
        var send = TableNet.toPlayer;
        TableNet.toPlayer = (player, payload) -> {
            // Other tests go on at tables nearby, and whoever sees them is told about those as well.
            Vec3 seen = switch (payload) {
                case TableNet.Watch watch -> Vec3.atCenterOf(watch.table());
                case TableNet.Steps steps -> Vec3.atCenterOf(steps.table());
                case TableNet.Pick pick -> Vec3.atCenterOf(pick.table());
                case TableNet.Look look when player.level().getPlayerByUUID(look.player()) instanceof Player other
                        -> other.position();
                default -> player.position();
            };
            boolean elsewhere = seen.subtract(player.position()).horizontalDistance() > 8;
            if (!elsewhere && !(payload instanceof TableNet.Around)) {
                if (payload instanceof TableNet.Terms terms) TERMS.put(player.getUUID(), terms);
                else SENT.computeIfAbsent(player.getUUID(), id -> new ArrayList<>()).add(payload);
            }
            send.accept(player, payload);
        };
    }

    private static <T> T last(GameTestHelper helper, ServerPlayer player, Class<T> type) {
        var sent = SENT.remove(player.getUUID());
        // Somebody in the test next door may be looking into their pouch just now.
        if (sent != null && type != TableNet.Look.class) sent.removeIf(TableNet.Look.class::isInstance);
        helper.assertTrue(sent != null && sent.size() == 1 && type.isInstance(sent.getFirst()),
                "expected one " + type.getSimpleName() + ", got " + sent);
        return type.cast(sent.getFirst());
    }

    private static BlockPos table(GameTestHelper helper) {
        return helper.absolutePos(TableGameTest.ORIGIN);
    }

    static ServerPlayer atTable(GameTestHelper helper) {
        listen();
        var player = TestPlayers.join(helper, "gambler");
        TableGameTest.floor(helper, Blocks.STONE);
        TableGameTest.place(helper, player, FarkleMod.DICE_TABLE_ITEM);
        player.getInventory().clearContent();
        return player;
    }

    static void use(GameTestHelper helper, ServerPlayer player) {
        BlockPos at = helper.absolutePos(TableGameTest.part(3));
        player.gameMode.useItemOn(player, helper.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
    }

    private static MatchState open(GameTestHelper helper, ServerPlayer player) {
        use(helper, player);
        var state = last(helper, player, TableNet.State.class);
        helper.assertTrue(state.open() && state.table().equals(table(helper)), "opens this table");
        return state.match().orElse(null);
    }

    private static TableNet.Steps start(GameTestHelper helper, ServerPlayer player) {
        TableNet.receive(player, Request.start(table(helper), MatchSettings.DEFAULT, List.of(), false));
        return last(helper, player, TableNet.Steps.class);
    }

    @GameTest(environment = "farkle_gametest:terms")
    public void theServerTellsItsRules(GameTestHelper helper) {
        var config = FarkleConfig.get();
        try {
            config.decision = 40;
            config.away = 300;
            var player = atTable(helper);
            use(helper, player);
            helper.assertValueEqual(TERMS.get(player.getUUID()).rules(), new FarkleConfig.Rules(40, 300, true), "rules");
            // They change while two people already look at the table.
            var other = atTable(helper);
            use(helper, other);
            config.decision = 10;
            duel(helper, player, 2000, List.of());
            duel(helper, other, 2000, List.of());
            for (var each : List.of(player, other)) {
                helper.assertValueEqual(TERMS.get(each.getUUID()).rules(), new FarkleConfig.Rules(10, 300, true), "new rules");
                TestPlayers.leave(each);
            }
        } finally {
            config.reset(true);
        }
        helper.succeed();
    }

    /** Now and then the opponent begins and reaches a low goal before the player has thrown at all. */
    @GameTest
    public void theFirstTurnCanWin(GameTestHelper helper) {
        var player = atTable(helper);
        var brief = new MatchSettings(1000, MatchSettings.Difficulty.NORMAL, MatchSettings.Style.BOLD);
        helper.assertTrue(open(helper, player) == null, "a new table has no match");
        int lost = 0;
        for (int i = 0; i < 3000 && lost < 3; i++) {
            TableNet.receive(player, Request.start(table(helper), brief, List.of(), false));
            last(helper, player, TableNet.Steps.class);
            var match = open(helper, player);
            if (match == null) lost++;
            else {
                helper.assertTrue(match.totals().get(1) < brief.target(), "a match that has been won is over");
                TableNet.receive(player, Request.of(table(helper), Request.Kind.GIVE_UP, 0, 0));
                SENT.remove(player.getUUID());
            }
        }
        helper.assertTrue(lost > 0, "the opponent has won at once");
        TestPlayers.leave(player);
        helper.succeed();
    }

    @GameTest
    public void matchWaitsForItsPlayer(GameTestHelper helper) {
        var player = atTable(helper);
        helper.assertTrue(open(helper, player) == null, "a new table has no match");
        var steps = start(helper, player);
        helper.assertTrue(steps.steps().getFirst().isThrow(), "a match opens with a throw");
        MatchState before = open(helper, player);
        helper.assertValueEqual(before.move(), steps.move(), "move");
        // a repeated start does not replace the match, a late or impossible move does not touch it
        TableNet.receive(player, Request.start(table(helper), MatchSettings.DEFAULT, List.of(), false));
        TableNet.receive(player, Request.of(table(helper), Request.Kind.ROLL, before.move(), 0));
        TableNet.receive(player, Request.of(table(helper), Request.Kind.BANK, before.move() - 1, 0));
        for (var answer : SENT.remove(player.getUUID())) {
            helper.assertTrue(answer instanceof TableNet.State s && !s.open() && s.match().get().equals(before), "unchanged");
        }

        // the world is saved, closed and opened again
        reload(helper);
        helper.assertTrue(open(helper, player).equals(before), "the match survives a restart");

        TableNet.receive(player, Request.of(table(helper), Request.Kind.BANK, before.move(), 0));
        helper.assertValueEqual(last(helper, player, TableNet.Steps.class).move(), before.move() + 1, "move after passing");
        TableNet.receive(player, Request.of(table(helper), Request.Kind.GIVE_UP, 0, 0));
        helper.assertTrue(open(helper, player) == null, "given up");
        TestPlayers.leave(player);
        helper.succeed();
    }

    @GameTest
    public void onlyDiceFromThePouchCanBePlayed(GameTestHelper helper) {
        var player = atTable(helper);
        var kit = new ArrayList<>(PLAIN);
        kit.set(2, DieKind.LUCKY);
        var pouch = new ItemStack(FarkleMod.POUCH);
        for (int step = 0; step < 4; step++) {
            if (step == 1) player.getInventory().add(pouch);
            if (step == 2) player.getInventory().getItem(0).set(DataComponents.CONTAINER,
                    ItemContainerContents.fromItems(List.of(new ItemStack(FarkleMod.DICE.get(DieKind.LUCKY)))));
            if (step == 3) kit.set(3, DieKind.LUCKY);
            TableNet.receive(player, Request.start(table(helper), MatchSettings.DEFAULT, kit, false));
            if (step == 2) {
                last(helper, player, TableNet.Steps.class);
                helper.assertTrue(open(helper, player).kit().equals(kit), "plays with the chosen dice");
                TableNet.receive(player, Request.of(table(helper), Request.Kind.GIVE_UP, 0, 0));
            } else {
                helper.assertTrue(last(helper, player, TableNet.State.class).match().isEmpty(), "refused, step " + step);
            }
        }
        helper.assertValueEqual(player.getInventory().getItem(0).get(DataComponents.CONTAINER).nonEmptyItemCopyStream().count(), 1L,
                "dice in the pouch");
        TestPlayers.leave(player);
        helper.succeed();
    }

    @GameTest
    public void oneSeatAndNoPlayFromAfar(GameTestHelper helper) {
        var player = atTable(helper);
        var other = TestPlayers.join(helper, "rival");
        open(helper, player);
        start(helper, player);
        use(helper, other);
        helper.assertTrue(!SENT.containsKey(other.getUUID()), "the seat is taken");
        TableNet.receive(other, Request.start(table(helper), MatchSettings.DEFAULT, List.of(), false));
        rival(helper, other, Rival.Phase.BUSY);

        TableNet.receive(player, Request.of(table(helper), Request.Kind.LEAVE, 0, 0));
        helper.assertTrue(last(helper, other, TableNet.State.class).rival().isEmpty(), "told that the seat is free");
        helper.assertTrue(open(helper, other) == null, "matches of others stay private");
        start(helper, other);
        TestPlayers.leave(other); // without a word
        MatchState mine = open(helper, player);
        helper.assertTrue(mine != null, "the first match is still there");

        player.snapTo(player.getX() + 20, player.getY(), player.getZ());
        TableNet.receive(player, Request.of(table(helper), Request.Kind.BANK, mine.move(), 0));
        helper.assertTrue(last(helper, player, TableNet.State.class).match().get().equals(mine), "no moves from afar");
        TableNet.receive(player, Request.start(table(helper).offset(0, 1, 0), MatchSettings.DEFAULT, List.of(), false));
        TableNet.receive(player, Request.start(new BlockPos(9_000_000, 70, 0), MatchSettings.DEFAULT, List.of(), false));
        helper.assertTrue(!SENT.containsKey(player.getUUID()), "no table there");
        TestPlayers.leave(player);
        helper.succeed();
    }

    private static void rival(GameTestHelper helper, ServerPlayer player, Rival.Phase phase) {
        var state = last(helper, player, TableNet.State.class);
        helper.assertTrue(state.match().isEmpty() && state.rival().isPresent() && state.rival().get().phase() == phase,
                "expected " + phase + ", got " + state);
    }

    private static void ask(GameTestHelper helper, ServerPlayer player, Request.Kind kind) {
        TableNet.receive(player, Request.of(table(helper), kind, 0, 0));
    }

    private static void duel(GameTestHelper helper, ServerPlayer player, int target, List<DieKind> kit) {
        TableNet.receive(player, Request.start(table(helper), new MatchSettings(target,
                MatchSettings.Difficulty.NORMAL, MatchSettings.Style.BALANCED), kit, true));
    }

    private static TableNet.Steps begun(GameTestHelper helper, ServerPlayer player) {
        var sent = SENT.remove(player.getUUID());
        helper.assertTrue(sent != null && sent.size() == 2 && sent.get(0) instanceof TableNet.State s
                && s.match().get().move() == 0 && s.rival().get().phase() == Rival.Phase.PLAYING, "a duel begins: " + sent);
        return (TableNet.Steps) sent.get(1);
    }

    private static MatchState reopened(GameTestHelper helper, ServerPlayer player) {
        MatchState state = open(helper, player);
        helper.assertTrue(state != null && state.duel(), "the duel is still there");
        return state;
    }

    static void load(DiceTableBlockEntity table, CompoundTag tag, HolderLookup.Provider access) {
        table.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, access, tag));
    }

    static void reload(GameTestHelper helper) {
        var old = (DiceTableBlockEntity) helper.getLevel().getBlockEntity(table(helper));
        var access = helper.getLevel().registryAccess();
        var copy = new DiceTableBlockEntity(old.getBlockPos(), old.getBlockState());
        load(copy, old.saveWithFullMetadata(access), access);
        helper.getLevel().setBlockEntity(copy);
    }

    @GameTest
    public void twoPeoplePlayToTheEnd(GameTestHelper helper) {
        var host = atTable(helper);
        var guest = TestPlayers.join(helper, "guest");
        var third = TestPlayers.join(helper, "third");
        open(helper, host);
        duel(helper, host, 1000, List.of());
        rival(helper, host, Rival.Phase.WAITING);
        use(helper, guest);
        rival(helper, guest, Rival.Phase.INVITED);
        duel(helper, guest, 2000, List.of()); // an answer to some other offer
        rival(helper, guest, Rival.Phase.INVITED);
        var loaded = new ArrayList<>(PLAIN);
        loaded.set(0, DieKind.LUCKY);
        duel(helper, guest, 1000, loaded); // dice the guest does not have
        rival(helper, guest, Rival.Phase.INVITED);
        duel(helper, guest, 1000, List.of());
        helper.assertTrue(begun(helper, host).equals(begun(helper, guest)), "the opening throw is the same for both");
        use(helper, third);
        helper.assertTrue(!SENT.containsKey(third.getUUID()), "the table is taken");
        ask(helper, third, Request.Kind.GIVE_UP);
        rival(helper, third, Rival.Phase.BUSY);

        ServerPlayer[] players = {host, guest};
        for (int turn = 0;; turn++) {
            helper.assertTrue(turn < 400, "the duel ends");
            MatchState mine = reopened(helper, host), theirs = reopened(helper, guest);
            helper.assertTrue(mine.dice().equals(theirs.dice()) && mine.current() != theirs.current()
                    && mine.totals().equals(theirs.totals().reversed()), "two sides of one duel");
            int seat = mine.current();
            int free = ~mine.kept() & 63, mask = 0;
            int[] dice = mine.dice().stream().mapToInt(d -> d).toArray();
            int best = FarkleRules.bestSelection(FarkleRules.pick(dice, free));
            for (int i = 0, k = 0; i < 6; i++) if ((free >> i & 1) != 0 && (best >> k++ & 1) != 0) mask |= 1 << i;
            if (turn == 1) {
                TableNet.receive(players[1 - seat], Request.of(table(helper), Request.Kind.BANK, mine.move(), mask));
                last(helper, players[1 - seat], TableNet.State.class); // refused: not their turn
                reload(helper);
            }
            TableNet.receive(players[seat], Request.of(table(helper), Request.Kind.BANK, mine.move(), mask));
            var own = last(helper, players[seat], TableNet.Steps.class);
            var seen = last(helper, players[1 - seat], TableNet.Steps.class);
            helper.assertTrue(seen.steps().getFirst().equals(new TurnStep(List.of(), 0, mask, true))
                    && seen.steps().subList(1, seen.steps().size()).equals(own.steps()), "the rival sees the decision");
            if (own.steps().isEmpty()) break;
        }
        ask(helper, guest, Request.Kind.OPEN);
        helper.assertTrue(last(helper, guest, TableNet.State.class).rival().isEmpty(), "a new match can be set up");
        ask(helper, host, Request.Kind.OPEN);
        rival(helper, host, Rival.Phase.BUSY);
        duel(helper, guest, 4000, List.of());
        rival(helper, guest, Rival.Phase.WAITING);
        rival(helper, host, Rival.Phase.INVITED); // told without asking
        for (var player : List.of(host, guest, third)) TestPlayers.leave(player);
        helper.succeed();
    }

    @GameTest
    public void offersAndDuelsCanBeEnded(GameTestHelper helper) {
        var host = atTable(helper);
        var guest = TestPlayers.join(helper, "guest");
        open(helper, host);
        duel(helper, host, 1000, List.of());
        rival(helper, host, Rival.Phase.WAITING);
        use(helper, guest);
        rival(helper, guest, Rival.Phase.INVITED);
        ask(helper, host, Request.Kind.GIVE_UP);
        helper.assertTrue(last(helper, host, TableNet.State.class).rival().isEmpty(), "the offer is taken back");
        rival(helper, guest, Rival.Phase.BUSY);
        ask(helper, host, Request.Kind.LEAVE);
        helper.assertTrue(last(helper, guest, TableNet.State.class).rival().isEmpty(), "the table is free");
        helper.assertTrue(!SENT.containsKey(host.getUUID()), "nothing more for the one who left");

        // the offered dice must still be in the pouch when the guest accepts
        var pouch = new ItemStack(FarkleMod.POUCH);
        pouch.set(DataComponents.CONTAINER,
                ItemContainerContents.fromItems(List.of(new ItemStack(FarkleMod.DICE.get(DieKind.LUCKY)))));
        ask(helper, guest, Request.Kind.LEAVE);
        var kit = new ArrayList<>(PLAIN);
        kit.set(4, DieKind.LUCKY);
        for (boolean kept : new boolean[]{false, true}) {
            host.getInventory().clearContent();
            host.getInventory().add(pouch.copy());
            duel(helper, host, 1000, kit);
            rival(helper, host, Rival.Phase.WAITING);
            if (!kept) host.getInventory().clearContent();
            duel(helper, guest, 1000, List.of());
            if (kept) {
                begun(helper, host);
                begun(helper, guest);
            } else {
                last(helper, host, TableNet.State.class);
                last(helper, guest, TableNet.State.class);
                ask(helper, guest, Request.Kind.LEAVE);
                SENT.clear();
            }
        }
        helper.assertTrue(reopened(helper, host).kit().equals(kit) && reopened(helper, guest).rivalKit().equals(kit),
                "each plays their own dice");
        ask(helper, guest, Request.Kind.GIVE_UP);
        rival(helper, host, Rival.Phase.GONE);
        helper.assertTrue(!SENT.containsKey(guest.getUUID()), "the one who gave up needs no answer");

        // an offer does not outlive its host
        ask(helper, guest, Request.Kind.LEAVE);
        duel(helper, host, 1000, kit);
        rival(helper, host, Rival.Phase.WAITING);
        TestPlayers.leave(host);
        helper.assertTrue(open(helper, guest) == null, "the offer left with its host");
        TestPlayers.leave(guest);
        helper.succeed();
    }

    @GameTest
    public void clientsKnowWhoIsAtTheTable(GameTestHelper helper) {
        var player = atTable(helper);
        var other = TestPlayers.join(helper, "passer-by");
        helper.assertTrue(!attended(helper, player), "nobody yet");
        open(helper, player);
        start(helper, player);
        helper.assertTrue(attended(helper, player) && !attended(helper, other), "the player sits down");
        ask(helper, player, Request.Kind.LEAVE);
        helper.assertTrue(!attended(helper, player), "and gets up with the match unfinished");
        for (var one : List.of(player, other)) TestPlayers.leave(one);
        helper.succeed();
    }

    /** Those who sit here before a match, as the clients around know them. */
    private static List<Sitter> seats(GameTestHelper helper) {
        var table = (DiceTableBlockEntity) helper.getLevel().getBlockEntity(table(helper));
        var access = helper.getLevel().registryAccess();
        var copy = new DiceTableBlockEntity(table.getBlockPos(), table.getBlockState());
        load(copy, table.getUpdateTag(access), access);
        helper.assertValueEqual(copy.sitters(), table.sitters(), "known to clients");
        helper.assertTrue(!table.saveWithFullMetadata(access).contains("sitters"), "not kept in the world");
        return copy.sitters();
    }

    private static void handle(GameTestHelper helper, ServerPlayer player, TableNet.Handle.Act act, int die) {
        TableNet.receive(player, TableNet.Handle.of(table(helper), act, die));
    }

    @GameTest
    public void othersSeeHowDiceAreChosen(GameTestHelper helper) {
        var host = atTable(helper);
        var guest = TestPlayers.join(helper, "guest");
        var bag = new ItemStack(FarkleMod.POUCH);
        bag.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(
                Stream.of(DieKind.LUCKY, DieKind.PIE).map(kind -> new ItemStack(FarkleMod.DICE.get(kind))).toList()));
        host.getInventory().setItem(9, bag);
        helper.assertTrue(seats(helper).isEmpty(), "nobody yet");
        handle(helper, host, TableNet.Handle.Act.OPEN, -1);
        helper.assertTrue(seats(helper).isEmpty(), "not from afar");
        open(helper, host);
        var seat = seats(helper).get(0);
        helper.assertTrue(seat.player().equals(host.getUUID()) && seat.pouch().isEmpty() && seat.cup().isEmpty(),
                "sits down: " + seat);

        handle(helper, host, TableNet.Handle.Act.OPEN, -1);
        handle(helper, guest, TableNet.Handle.Act.SWAP, 0);
        handle(helper, host, TableNet.Handle.Act.SWAP, 1);
        handle(helper, host, TableNet.Handle.Act.SWAP, 2);
        var pouch = seats(helper).get(0).pouch().orElseThrow();
        helper.assertValueEqual(pouch.dice(), List.of(DieKind.LUCKY, DieKind.PIE), "what is in the pouch");
        helper.assertValueEqual(pouch.row(), List.of(1, -1, -1, -1, -1, -1), "only possible things happen");
        ask(helper, host, Request.Kind.LEAVE);
        helper.assertTrue(seats(helper).isEmpty(), "takes the pouch along");
        open(helper, host);
        helper.assertTrue(seats(helper).get(0).pouch().isEmpty(), "and has to open it again");

        handle(helper, host, TableNet.Handle.Act.OPEN, -1);
        handle(helper, host, TableNet.Handle.Act.SWAP, 1);
        handle(helper, host, TableNet.Handle.Act.STOW, -1);
        handle(helper, host, TableNet.Handle.Act.SWAP, 0);
        pouch = seats(helper).get(0).pouch().orElseThrow();
        helper.assertTrue(pouch.end() == Pouch.End.STOW && pouch.slot(0) < 0, "tied up: " + pouch);
        duel(helper, host, 2000, pouch.kit());
        seat = seats(helper).get(0);
        helper.assertTrue(seat.pouch().isEmpty() && seat.cup().equals(pouch.kit()), "waits with the dice in the cup: " + seat);
        use(helper, guest);
        helper.assertValueEqual(seats(helper).size(), 2, "the guest sits down too");
        var other = seats(helper).get(1);
        helper.assertTrue(other.player().equals(guest.getUUID()) && other.facing() == (seat.facing() + 2) % 4
                && other.cup().equals(PLAIN), "opposite, with ordinary dice: " + other);
        handle(helper, guest, TableNet.Handle.Act.OPEN, -1);
        helper.assertTrue(seats(helper).get(1).pouch().isEmpty(), "has no pouch to open");
        duel(helper, guest, 2000, PLAIN);
        helper.assertTrue(seats(helper).isEmpty(), "the match shows them from now on");
        for (var one : List.of(host, guest)) TestPlayers.leave(one);
        helper.succeed();
    }

    private static boolean attended(GameTestHelper helper, ServerPlayer player) {
        var table = (DiceTableBlockEntity) helper.getLevel().getBlockEntity(table(helper));
        var access = helper.getLevel().registryAccess();
        // a client makes its own copy from what it is sent
        var copy = new DiceTableBlockEntity(table.getBlockPos(), table.getBlockState());
        load(copy, table.getUpdateTag(access), access);
        helper.assertValueEqual(copy.isAttended(player.getUUID()), table.isAttended(player.getUUID()), "known to clients");
        helper.assertTrue(!table.saveWithFullMetadata(access).contains("attended"), "not kept in the world");
        return copy.isAttended(player.getUUID());
    }

    /** Those a client finds at a table are on their seats already, whoever comes later still has to sit down. */
    @GameTest
    public void clientsKnowWhoHasJustCome(GameTestHelper helper) {
        var player = atTable(helper);
        var table = (DiceTableBlockEntity) helper.getLevel().getBlockEntity(table(helper));
        var access = helper.getLevel().registryAccess();
        var near = new DiceTableBlockEntity(table.getBlockPos(), table.getBlockState());
        var later = new DiceTableBlockEntity(table.getBlockPos(), table.getBlockState());
        load(near, table.getUpdateTag(access), access);
        use(helper, player);
        for (var client : List.of(near, later)) load(client, table.getUpdateTag(access), access);
        helper.assertTrue(near.isAttended(player.getUUID()) && near.stay(player.getUUID()) < 30_000, "has just come");
        helper.assertTrue(later.stay(player.getUUID()) >= 60_000, "has been here all along");
        TestPlayers.leave(player);
        helper.succeed();
    }

    private static List<CustomPacketPayload> take(ServerPlayer player) {
        var sent = SENT.remove(player.getUUID());
        return sent == null ? List.of() : sent.stream().filter(each -> !(each instanceof TableNet.Look)).toList();
    }

    private static MatchState shown(GameTestHelper helper, ServerPlayer player, UUID host, UUID guest) {
        var watch = last(helper, player, TableNet.Watch.class);
        helper.assertTrue(watch.shown().isPresent() && watch.shown().get().host().equals(host)
                && Objects.equals(watch.shown().get().guest().orElse(null), guest), "shows this match: " + watch);
        return watch.shown().get().match();
    }

    @GameTest(maxTicks = 400)
    public void onlookersFollowTheMatch(GameTestHelper helper) {
        var host = atTable(helper);
        var guest = TestPlayers.join(helper, "guest");
        var onlooker = TestPlayers.join(helper, "onlooker");
        var far = TestPlayers.join(helper, "far");
        far.snapTo(far.getX(), far.getY() + 60, far.getZ());
        far.setNoGravity(true);
        for (var player : List.of(host, guest, onlooker, far)) player.getAbilities().invulnerable = true;
        UUID me = host.getUUID(), other = guest.getUUID();
        // Marks the chunks as received by the dummy clients.
        var chunk = ChunkPos.containing(table(helper)).pack();
        Runnable received = () -> {
            for (var player : List.of(host, guest, onlooker, far)) {
                player.connection.chunkSender.dropChunk(player, ChunkPos.unpack(chunk));
            }
        };
        helper.startSequence().thenIdle(25).thenExecute(() -> {
            received.run();
            open(helper, host);
            start(helper, host);
            var seen = take(onlooker);
            helper.assertTrue(seen.size() == 2 && seen.get(0) instanceof TableNet.Watch w
                    && w.shown().get().match().move() == 0
                    && seen.get(1) instanceof TableNet.Steps s && s.steps().getFirst().isThrow(),
                    "sees the opening throw: " + seen);
            helper.assertTrue(take(far).isEmpty(), "too far to see");
            MatchState state = open(helper, host);
            int free = ~state.kept() & 63;
            take(guest);
            TableNet.receive(host, Request.of(table(helper), Request.Kind.PICK, state.move(), free));
            helper.assertTrue(last(helper, onlooker, TableNet.Pick.class).mask() == free, "sees the hands choose");
            TableNet.receive(host, Request.of(table(helper), Request.Kind.PICK, state.move() - 1, free));
            TableNet.receive(onlooker, Request.of(table(helper), Request.Kind.PICK, state.move(), 1));
            helper.assertTrue(take(onlooker).isEmpty() && take(host).isEmpty(), "false picks go nowhere");
            TableNet.receive(host, Request.of(table(helper), Request.Kind.BANK, state.move(), 0));
            take(host);
            take(guest);
            var steps = last(helper, onlooker, TableNet.Steps.class).steps();
            helper.assertTrue(steps.getFirst().equals(new TurnStep(List.of(), 0, 0, true)), "sees the decision");
            ask(helper, host, Request.Kind.LEAVE);
            helper.assertValueEqual(last(helper, onlooker, TableNet.Watch.class), new TableNet.Watch(table(helper), Optional.empty()),
                    "the match is put away, and nobody has won");
            take(guest);
            open(helper, host);
            helper.assertTrue(shown(helper, onlooker, me, null).move() > 0, "and comes back with its player");
            take(guest);
            far.snapTo(onlooker.getX(), onlooker.getY(), onlooker.getZ());
        }).thenIdle(25).thenExecute(() -> {
            shown(helper, far, me, null);
            helper.assertTrue(take(onlooker).isEmpty() && take(host).isEmpty(), "told once");
            // back from the other side without having said goodbye
            Vec3 side = host.position(), middle = Vec3.atLowerCornerOf(table(helper)).add(1, 0, 1);
            int[] facing = new int[2];
            for (int i = 0; i < 2; i++) {
                if (i == 0) host.snapTo(2 * middle.x - side.x, side.y, 2 * middle.z - side.z);
                else host.snapTo(side.x, side.y, side.z);
                open(helper, host);
                facing[i] = last(helper, onlooker, TableNet.Watch.class).shown().get().facing();
            }
            helper.assertValueEqual(Direction.from2DDataValue(facing[0]), Direction.from2DDataValue(facing[1]).getOpposite(),
                    "seat");
            ask(helper, host, Request.Kind.GIVE_UP);
            for (var player : List.of(onlooker, guest, far)) take(player);
            duel(helper, host, 1000, List.of());
            use(helper, guest);
            take(host);
            take(guest);
            helper.assertTrue(take(onlooker).isEmpty(), "an offer is nothing to watch");
            duel(helper, guest, 1000, List.of());
            helper.assertTrue(begun(helper, host).equals(begun(helper, guest)), "begins");
            var seen = take(onlooker);
            helper.assertTrue(seen.size() == 2 && ((TableNet.Watch) seen.get(0)).shown().get().guest().get().equals(other),
                    "sees both");
            MatchState state = reopened(helper, host);
            var actor = state.current() == 0 ? host : guest;
            var rival = state.current() == 0 ? guest : host;
            TableNet.receive(actor, Request.of(table(helper), Request.Kind.PICK, state.move(), 5));
            TableNet.receive(rival, Request.of(table(helper), Request.Kind.PICK, state.move(), 7));
            helper.assertTrue(last(helper, rival, TableNet.Pick.class).mask() == 5
                    && last(helper, onlooker, TableNet.Pick.class).mask() == 5 && take(actor).isEmpty(),
                    "only the one on turn picks");
            ask(helper, rival, Request.Kind.GIVE_UP);
            helper.assertValueEqual(last(helper, onlooker, TableNet.Watch.class),
                    new TableNet.Watch(table(helper), Optional.empty(), Optional.of(state.current())), "the one who stays has won");
            for (var player : List.of(host, guest, onlooker, far)) TestPlayers.leave(player);
        }).thenSucceed();
    }

    /** Two people sit down and the opening throw is made. */
    private static void begin(GameTestHelper helper, ServerPlayer host, ServerPlayer guest) {
        open(helper, host);
        duel(helper, host, 4000, List.of());
        use(helper, guest);
        SENT.clear();
        duel(helper, guest, 4000, List.of());
        helper.assertTrue(begun(helper, host).equals(begun(helper, guest)), "begins");
    }

    private static boolean told(ServerPlayer player, Predicate<CustomPacketPayload> what) {
        return SENT.getOrDefault(player.getUUID(), List.of()).stream().anyMatch(what);
    }

    private static boolean late(CustomPacketPayload payload) {
        return payload instanceof TableNet.Steps steps && steps.steps().getFirst().late();
    }

    private static boolean lost(CustomPacketPayload payload) {
        return payload instanceof TableNet.State state && state.rival().filter(r -> r.phase() == Rival.Phase.LOST).isPresent();
    }

    @GameTest(maxTicks = 4000)
    public void timeToDecideRunsOut(GameTestHelper helper) {
        var host = atTable(helper);
        var guest = TestPlayers.join(helper, "guest");
        begin(helper, host, guest);
        MatchState state = reopened(helper, host);
        var actor = state.current() == 0 ? host : guest;
        var rival = actor == host ? guest : host;
        TableNet.receive(rival, Request.of(table(helper), Request.Kind.EXPIRE, state.move(), 0));
        TableNet.receive(actor, Request.of(table(helper), Request.Kind.EXPIRE, state.move() - 1, 0));
        for (var player : List.of(actor, rival)) {
            helper.assertTrue(last(helper, player, TableNet.State.class).match().get().move() == state.move(),
                    "nothing has run out");
        }
        TableNet.receive(actor, Request.of(table(helper), Request.Kind.EXPIRE, state.move(), 0));
        var steps = last(helper, actor, TableNet.Steps.class);
        helper.assertTrue(steps.equals(last(helper, rival, TableNet.Steps.class)), "both see the same");
        helper.assertTrue(steps.steps().get(0).late() && steps.steps().get(1).isThrow(), "the other one throws: " + steps);
        MatchState next = reopened(helper, host);
        helper.assertTrue(next.turnScore() == 0 && next.totals().equals(state.totals()), "nothing is written down");
        // One who says nothing at all is not waited for either, though longer than the time they are shown.
        helper.startSequence().thenIdle(20 * 21).thenExecute(() ->
                helper.assertTrue(!told(host, MatchGameTest::late), "the throw has to be seen first")
        ).thenWaitUntil(() -> helper.assertTrue(told(host, MatchGameTest::late) && told(guest, MatchGameTest::late),
        "the server decides")
        ).thenExecute(() -> {
            for (var player : List.of(host, guest)) TestPlayers.leave(player);
        }).thenSucceed();
    }

    @GameTest(maxTicks = 4000)
    public void whoeverStaysAwayLoses(GameTestHelper helper) {
        var host = atTable(helper);
        var guest = TestPlayers.join(helper, "guest");
        begin(helper, host, guest);
        TestPlayers.leave(guest);
        ServerPlayer[] back = new ServerPlayer[1];
        helper.startSequence().thenIdle(20 * 55).thenExecute(() -> {
            helper.assertTrue(!told(host, MatchGameTest::lost), "there is a minute to come back");
            back[0] = TestPlayers.join(helper, guest.getGameProfile());
            reopened(helper, back[0]);
        }).thenIdle(20).thenExecute(() -> {
            back[0].setHealth(0);
            back[0].die(back[0].damageSources().generic());
        }).thenIdle(20 * 55).thenExecute(() ->
                helper.assertTrue(!told(host, MatchGameTest::lost), "and a new one every time")
        ).thenIdle(20 * 7).thenExecute(() -> {
            helper.assertTrue(told(host, MatchGameTest::lost), "the one who waited wins");
            helper.assertValueEqual(TestPlayers.heard(host), List.of(), "what the winner reads, who sees it");
            helper.assertValueEqual(TestPlayers.heard(back[0]), List.of("farkle.table.lost"), "what the loser reads");
            SENT.clear();
            helper.assertTrue(open(helper, host) == null, "the table is free again");
            for (var player : List.of(host, back[0])) TestPlayers.leave(player);
        }).thenSucceed();
    }

    @GameTest(maxTicks = 4000)
    public void nobodyLosesToAnEmptyTable(GameTestHelper helper) {
        var host = atTable(helper);
        var guest = TestPlayers.join(helper, "guest");
        begin(helper, host, guest);
        for (var player : List.of(host, guest)) ask(helper, player, Request.Kind.LEAVE);
        reload(helper); // as after the server has been started again
        helper.startSequence().thenIdle(20 * 70).thenExecute(() -> {
            helper.assertTrue(!told(host, p -> true) && !told(guest, p -> true), "the match rests, but they hear " + SENT.get(host.getUUID())
                    + " and " + SENT.get(guest.getUUID()));
            reopened(helper, guest);
        }).thenIdle(20 * 62).thenExecute(() -> {
            helper.assertTrue(told(guest, MatchGameTest::lost) && !told(host, p -> true),
                    "it goes on with the first who returns");
            for (var player : List.of(host, guest)) TestPlayers.leave(player);
        }).thenSucceed();
    }

    @GameTest
    public void theMatchEndsWithItsTable(GameTestHelper helper) {
        var host = atTable(helper);
        var guest = TestPlayers.join(helper, "guest");
        begin(helper, host, guest);
        helper.getLevel().destroyBlock(helper.absolutePos(TableGameTest.part(3)), false);
        helper.assertTrue(helper.getLevel().getBlockEntity(table(helper)) == null, "the table is gone");
        ask(helper, host, Request.Kind.GIVE_UP);
        ask(helper, guest, Request.Kind.LEAVE);
        helper.assertTrue(!told(host, p -> true) && !told(guest, p -> true), "nobody wins or loses");
        for (var player : List.of(host, guest)) TestPlayers.leave(player);
        helper.succeed();
    }

    @GameTest
    public void whoeverIsGoneHearsOfABrokenTable(GameTestHelper helper) {
        var host = atTable(helper);
        var guest = TestPlayers.join(helper, "guest");
        begin(helper, host, guest);
        TestPlayers.leave(guest);
        helper.getLevel().destroyBlock(helper.absolutePos(TableGameTest.part(3)), false);
        helper.assertValueEqual(TestPlayers.heard(host), List.of(), "the host has read it above their pockets");
        var back = TestPlayers.join(helper, guest.getGameProfile());
        helper.assertValueEqual(TestPlayers.heard(back), List.of("farkle.table.broken"), "what the guest reads");
        for (var player : List.of(host, back)) TestPlayers.leave(player);
        helper.succeed();
    }

    /** What somebody looks at in their hands is told to those around, as far as it is there. */
    @GameTest
    public void othersSeeThePouchInTheHand(GameTestHelper helper) {
        listen();
        var owner = TestPlayers.join(helper, "owner");
        var other = TestPlayers.join(helper, "other");
        var far = TestPlayers.join(helper, "far");
        far.snapTo(far.getX() + 60, far.getY(), far.getZ());
        var pouch = new ItemStack(FarkleMod.POUCH);
        pouch.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(
                new ItemStack(FarkleMod.DICE.get(DieKind.LUCKY)), new ItemStack(FarkleMod.DICE.get(DieKind.ODD)))));
        owner.setItemInHand(InteractionHand.OFF_HAND, pouch);
        TableNet.receive(owner, new TableNet.Inspect(true, true, 1, .5f, -.25f));
        helper.assertValueEqual(last(helper, other, TableNet.Look.class),
                new TableNet.Look(owner.getUUID(), true, 1, Optional.of(DieKind.ODD), .5f, -.25f),
                "the die and how it is turned");
        TableNet.receive(owner, new TableNet.Inspect(true, true, 7, 0, 0));
        helper.assertTrue(last(helper, other, TableNet.Look.class).kind().isEmpty(), "there is no such die");
        TableNet.receive(owner, new TableNet.Inspect(false, true, 0, 0, 0));
        var empty = last(helper, other, TableNet.Look.class);
        helper.assertTrue(!empty.open() && empty.kind().isEmpty(), "no pouch in that hand");
        TableNet.receive(owner, new TableNet.Inspect(true, true, 0, Float.NaN, 0));
        helper.assertTrue(!told(other, p -> true) && !told(owner, p -> true) && !told(far, p -> true), "nothing else is told");
        for (var player : List.of(owner, other, far)) TestPlayers.leave(player);
        helper.succeed();
    }

    static <T> void travels(GameTestHelper helper, StreamCodec<ByteBuf, T> codec, T value) {
        ByteBuf buffer = Unpooled.buffer();
        codec.encode(buffer, value);
        helper.assertTrue(codec.decode(buffer).equals(value), "changed on the way: " + value);
        helper.assertValueEqual(buffer.readableBytes(), 0, "left over");
    }

    @GameTest
    public void messagesArriveUnchanged(GameTestHelper helper) {
        var at = new BlockPos(-12, 70, 3_000_000);
        var state = new MatchState(new MatchSettings(10000, MatchSettings.Difficulty.HARD, MatchSettings.Style.BOLD),
                List.of(DieKind.PIE, DieKind.EVEN, DieKind.ODD, DieKind.LUCKY, DieKind.WEIGHTED, DieKind.FAVOURABLE),
                List.of(9950, 0), List.of(1, 2, 3, 4, 5, 6), 33, 1500, Long.MIN_VALUE + 5, 700,
                true, PLAIN, 1);
        travels(helper, Request.CODEC, Request.start(at, state.settings(), state.kit(), true));
        travels(helper, Request.CODEC, Request.of(at, Request.Kind.BANK, 5, 63));
        travels(helper, Request.CODEC, Request.pick(at, 5, 63, 4));
        travels(helper, TableNet.Handle.CODEC, new TableNet.Handle(at, TableNet.Handle.Act.TURN, 23, -1.5f, 40));
        travels(helper, TableNet.State.CODEC, new TableNet.State(at, true, Optional.of(state),
                Optional.of(new Rival(Rival.Phase.PLAYING, "rival", Optional.of(new UUID(7, -9)), 0, 3))));
        travels(helper, TableNet.State.CODEC, new TableNet.State(at, false, Optional.empty(), Optional.empty()));
        travels(helper, TableNet.Steps.CODEC, new TableNet.Steps(at, 9, List.of(
                new TurnStep(List.of(6, 5, 4, 3, 2, 1), Long.MAX_VALUE - 1, 0, false), new TurnStep(List.of(), 0, 17, true),
                new TurnStep(List.of(), 0, 0, false, true))));
        travels(helper, TableNet.Steps.CODEC, new TableNet.Steps(at, 9, List.of()));
        travels(helper, TableNet.Inspect.CODEC, new TableNet.Inspect(true, false, 17, .1f, -9));
        travels(helper, TableNet.Look.CODEC, new TableNet.Look(new UUID(5, 6), true, 3, Optional.of(DieKind.PIE), .1f, -9));
        travels(helper, TableNet.Look.CODEC, new TableNet.Look(new UUID(5, 6), false, -1, Optional.empty(), 0, 0));
        travels(helper, TableNet.Pick.CODEC, new TableNet.Pick(at, 9, 42, 5));
        travels(helper, TableNet.Watch.CODEC, new TableNet.Watch(at, Optional.empty()));
        travels(helper, TableNet.Watch.CODEC, new TableNet.Watch(at, Optional.empty(), Optional.of(1)));
        for (var guest : List.of(Optional.<UUID>empty(), Optional.of(new UUID(1, 2)))) {
            travels(helper, TableNet.Watch.CODEC, new TableNet.Watch(at, Optional.of(
                    new TableNet.Shown(state, new UUID(3, 4), guest, 2))));
        }
        helper.succeed();
    }
}
