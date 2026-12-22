package dev.farkle.gametest;

import dev.farkle.FarkleMod;
import dev.farkle.block.DiceTableBlockEntity;
import dev.farkle.game.DieKind;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.MatchState;
import dev.farkle.game.FarkleRules;
import dev.farkle.game.TurnStep;
import dev.farkle.table.TableNet;
import dev.farkle.table.TableNet.Request;
import dev.farkle.table.TableNet.Rival;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Matches as the server runs them: what a player may ask for, and what stays at the table. */
public class MatchGameTest implements FabricGameTest {
    private static final List<DieKind> PLAIN = Collections.nCopies(6, DieKind.ORDINARY);
    private static final Map<UUID, List<CustomPacketPayload>> SENT = new HashMap<>();
    private static boolean listening;

    private static void listen() {
        if (listening) return;
        listening = true;
        var send = TableNet.toPlayer;
        TableNet.toPlayer = (player, payload) -> {
            SENT.computeIfAbsent(player.getUUID(), id -> new ArrayList<>()).add(payload);
            send.accept(player, payload);
        };
    }

    private static <T> T last(GameTestHelper helper, ServerPlayer player, Class<T> type) {
        var sent = SENT.remove(player.getUUID());
        helper.assertTrue(sent != null && sent.size() == 1 && type.isInstance(sent.getFirst()),
                "expected one " + type.getSimpleName() + ", got " + sent);
        return type.cast(sent.getFirst());
    }

    private static BlockPos table(GameTestHelper helper) {
        return helper.absolutePos(TableGameTest.ORIGIN);
    }

    private static ServerPlayer atTable(GameTestHelper helper) {
        listen();
        var player = TestPlayers.join(helper, "gambler");
        TableGameTest.floor(helper, Blocks.STONE);
        TableGameTest.place(helper, player, FarkleMod.DICE_TABLE_ITEM);
        player.getInventory().clearContent();
        return player;
    }

    private static void use(GameTestHelper helper, ServerPlayer player) {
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

    @GameTest(template = EMPTY_STRUCTURE)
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

    @GameTest(template = EMPTY_STRUCTURE)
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
        helper.assertValueEqual(player.getInventory().getItem(0).get(DataComponents.CONTAINER).nonEmptyStream().count(), 1L,
                "dice in the pouch");
        TestPlayers.leave(player);
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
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

        player.moveTo(player.getX() + 20, player.getY(), player.getZ());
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

    private static void reload(GameTestHelper helper) {
        var old = (DiceTableBlockEntity) helper.getLevel().getBlockEntity(table(helper));
        var access = helper.getLevel().registryAccess();
        var copy = new DiceTableBlockEntity(old.getBlockPos(), old.getBlockState());
        copy.loadWithComponents(old.saveWithFullMetadata(access), access);
        helper.getLevel().setBlockEntity(copy);
    }

    @GameTest(template = EMPTY_STRUCTURE)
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
        duel(helper, guest, 1000, loaded);    // dice the guest does not have
        rival(helper, guest, Rival.Phase.INVITED);
        duel(helper, guest, 1000, List.of());
        helper.assertTrue(begun(helper, host).equals(begun(helper, guest)), "the opening throw is the same for both");
        use(helper, third);
        helper.assertTrue(!SENT.containsKey(third.getUUID()), "the table is taken");
        ask(helper, third, Request.Kind.GIVE_UP);
        rival(helper, third, Rival.Phase.BUSY);

        ServerPlayer[] players = {host, guest};
        for (int turn = 0; ; turn++) {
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

    @GameTest(template = EMPTY_STRUCTURE)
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
        pouch.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(FarkleMod.DICE.get(DieKind.LUCKY)))));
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
        helper.assertTrue(reopened(helper, host).kit().equals(kit) && reopened(helper, guest).rivalKit().equals(kit), "each plays their own dice");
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

    private static <T> void travels(GameTestHelper helper, StreamCodec<ByteBuf, T> codec, T value) {
        ByteBuf buffer = Unpooled.buffer();
        codec.encode(buffer, value);
        helper.assertTrue(codec.decode(buffer).equals(value), "changed on the way: " + value);
        helper.assertValueEqual(buffer.readableBytes(), 0, "left over");
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void messagesArriveUnchanged(GameTestHelper helper) {
        var at = new BlockPos(-12, 70, 3_000_000);
        var state = new MatchState(new MatchSettings(10000, MatchSettings.Difficulty.HARD, MatchSettings.Style.BOLD),
                List.of(DieKind.PIE, DieKind.EVEN, DieKind.ODD, DieKind.LUCKY, DieKind.WEIGHTED, DieKind.FAVOURABLE),
                List.of(9950, 0), List.of(1, 2, 3, 4, 5, 6), 33, 1500, Long.MIN_VALUE + 5, 700,
                true, PLAIN, 1);
        travels(helper, Request.CODEC, Request.start(at, state.settings(), state.kit(), true));
        travels(helper, Request.CODEC, Request.of(at, Request.Kind.BANK, 5, 63));
        travels(helper, TableNet.State.CODEC, new TableNet.State(at, true, java.util.Optional.of(state),
                java.util.Optional.of(new Rival(Rival.Phase.PLAYING, "rival", 0, 3))));
        travels(helper, TableNet.State.CODEC, new TableNet.State(at, false, java.util.Optional.empty(), java.util.Optional.empty()));
        travels(helper, TableNet.Steps.CODEC, new TableNet.Steps(at, 9, List.of(
                new TurnStep(List.of(6, 5, 4, 3, 2, 1), Long.MAX_VALUE - 1, 0, false), new TurnStep(List.of(), 0, 17, true))));
        travels(helper, TableNet.Steps.CODEC, new TableNet.Steps(at, 9, List.of()));
        helper.succeed();
    }
}
