package dev.farkle.gametest;

import dev.farkle.block.DiceTableBlockEntity;
import dev.farkle.game.FarkleRules;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.MatchState;
import dev.farkle.game.TurnStep;
import dev.farkle.table.Guest;
import dev.farkle.table.Neighbour;
import dev.farkle.table.TableNet;
import dev.farkle.table.TableNet.Request;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Those who live in the world come to the table, play and go again. Here plain villagers stand for the people of other
 * mods: the tag of these tests lets them play.
 */
public class NeighbourGameTest implements FabricGameTest {
    private static final String BATCH = "neighbours";

    private static ServerPlayer atTable(GameTestHelper helper) {
        for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        return MatchGameTest.atTable(helper);
    }

    private static Villager neighbour(GameTestHelper helper, int x, int z) {
        return helper.spawn(EntityType.VILLAGER, new BlockPos(x, 2, z));
    }

    private static DiceTableBlockEntity table(GameTestHelper helper) {
        return (DiceTableBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(TableGameTest.ORIGIN));
    }

    private static List<CustomPacketPayload> told(ServerPlayer player) {
        var sent = MatchGameTest.SENT.remove(player.getUUID());
        return sent == null ? List.of() : sent;
    }

    private static TableNet.State state(ServerPlayer player) {
        return told(player).stream().filter(TableNet.State.class::isInstance).map(TableNet.State.class::cast)
                .reduce((a, b) -> b).orElseThrow();
    }

    private static MatchState ask(GameTestHelper helper, ServerPlayer player, Mob villager) {
        MatchGameTest.use(helper, player);
        told(player);
        TableNet.receive(player,
                Request.ask(table(helper).getBlockPos(), MatchSettings.DEFAULT, List.of(), villager.getUUID()));
        var answer = state(player);
        helper.assertTrue(answer.match().isPresent() && answer.match().get().move() == 0,
                "a match that has not begun: " + answer);
        helper.assertValueEqual(answer.rival().orElseThrow().id().orElseThrow(), villager.getUUID(), "opponent");
        return answer.match().get();
    }

    private static void bank(GameTestHelper helper, ServerPlayer player) {
        MatchGameTest.use(helper, player);
        int move = state(player).match().orElseThrow().move();
        TableNet.receive(player, Request.of(table(helper).getBlockPos(), Request.Kind.BANK, move, 0));
    }

    /** A decision, or a throw that scores nothing and leaves none to make. */
    private static boolean isAnswer(TurnStep step) {
        return !step.isThrow() || !FarkleRules.hasScoring(step.faces().stream().mapToInt(Integer::intValue).toArray());
    }

    /** They sit down from the other side of the stool when something stands on the nearer one. */
    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH, timeoutTicks = 500)
    public void aNeighbourTakesTheFreeSide(GameTestHelper helper) {
        var player = atTable(helper);
        for (int y = 2; y < 4; y++) helper.setBlock(3, y, 5, Blocks.STONE);
        standsAt(helper, player, new Vec3(4.6, 2, 5.45));
    }

    /** With stairs in place of a stool they go to the end of these. */
    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH, timeoutTicks = 500)
    public void aNeighbourSitsOnABench(GameTestHelper helper) {
        var player = atTable(helper);
        for (int x = 3; x < 5; x++) {
            helper.setBlock(x, 2, 5, Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
        }
        standsAt(helper, player, new Vec3(2.65, 2, 5.45));
    }

    private static void standsAt(GameTestHelper helper, ServerPlayer player, Vec3 place) {
        var villager = neighbour(helper, 1, 6);
        ask(helper, player, villager);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(table(helper).isAttended(villager.getUUID()), "not there yet"))
                .thenExecute(() -> helper.assertTrue(villager.distanceToSqr(helper.absoluteVec(place)) < .1,
                        "stands at " + helper.relativeVec(villager.position())))
                .thenSucceed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH, timeoutTicks = 500)
    public void aNeighbourComesAndPlays(GameTestHelper helper) {
        var player = atTable(helper);
        var villager = neighbour(helper, 1, 6);
        villager.addTag("farkle.hard");
        villager.addTag("farkle.bold");
        var who = Neighbour.of(villager);
        helper.assertTrue(who.equals(Neighbour.of(villager)) && who.difficulty() == MatchSettings.Difficulty.HARD
                && who.style() == MatchSettings.Style.BOLD, "the character is theirs: " + who);
        helper.assertTrue(Neighbour.around(helper.getLevel(), table(helper).getBlockPos()).contains(villager), "can be asked");
        var match = ask(helper, player, villager);
        helper.assertTrue(match.settings().difficulty() == who.difficulty() && match.settings().style() == who.style()
                && !match.duel(), "plays as they are");
        helper.assertFalse(table(helper).isAttended(villager.getUUID()), "still on the way");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(table(helper).isAttended(villager.getUUID()), "not there yet"))
                .thenExecute(() -> helper.assertFalse(told(player).stream().anyMatch(TableNet.Steps.class::isInstance),
                        "nobody throws before everybody knows that they are here"))
                .thenIdle(2)
                .thenExecute(() -> {
            helper.assertTrue(told(player).stream()
                    .anyMatch(p -> p instanceof TableNet.Steps s && s.steps().getFirst().isThrow()), "the match begins");
            helper.assertTrue(villager.distanceToSqr(helper.absoluteVec(new Vec3(3.4, 2, 5.45))) < .1,
                    "sits opposite, on the side they come from, not at " + helper.relativeVec(villager.position()));
            bank(helper, player);
            helper.assertTrue(told(player).stream()
                    .anyMatch(p -> p instanceof TableNet.Steps s && s.steps().stream().anyMatch(NeighbourGameTest::isAnswer)),
                    "and decides something");
        }).thenIdle(40).thenExecute(() -> {
            helper.assertTrue(table(helper).isAttended(villager.getUUID()), "keeps sitting");
            TableNet.receive(player, Request.of(table(helper).getBlockPos(), Request.Kind.GIVE_UP, 0, 0));
            TableNet.receive(player, Request.of(table(helper).getBlockPos(), Request.Kind.LEAVE, 0, 0));
        }).thenIdle(50).thenExecute(() -> {
            helper.assertTrue(Guest.of(villager) == null && !table(helper).isAttended(villager.getUUID()),
                    "goes when the player has gone");
            helper.assertTrue(Guest.rises(villager), "gets up first");
            TestPlayers.leave(player);
        }).thenIdle(60).thenExecute(() -> helper.assertFalse(Guest.rises(villager), "and is free then")).thenSucceed();
    }

    // A small room behind the seat, with somebody in it whose own legs know nothing about doors.
    private static Mob behindAWall(GameTestHelper helper, boolean door) {
        for (int x = 2; x <= 5; x++) for (int z = 6; z <= 8; z++) for (int y = 1; y <= 4; y++) {
            boolean wall = x == 2 || x == 5 || z != 7 || y == 1;
            helper.setBlock(new BlockPos(x, y, z), wall ? Blocks.STONE : Blocks.AIR);
        }
        if (door) {
            BlockState lower = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
            for (int i = 0; i < 2; i++) {
                BlockPos at = helper.absolutePos(new BlockPos(4, 2 + i, 6));
                var half = i == 0 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER;
                helper.getLevel().setBlock(at, lower.setValue(DoorBlock.HALF, half), 2 | 16);
            }
        }
        return helper.spawn(EntityType.WANDERING_TRADER, new BlockPos(3, 2, 7));
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH, timeoutTicks = 500)
    public void aGuestOpensTheDoorAndClosesIt(GameTestHelper helper) {
        var player = atTable(helper);
        var trader = behindAWall(helper, true);
        ask(helper, player, trader);
        var door = new BlockPos(4, 2, 6);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertBlockProperty(door, DoorBlock.OPEN, true))
                .thenWaitUntil(() -> helper.assertTrue(table(helper).isAttended(trader.getUUID()), "not there yet"))
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertBlockProperty(door, DoorBlock.OPEN, false);
                    TableNet.receive(player, Request.of(table(helper).getBlockPos(), Request.Kind.GIVE_UP, 0, 0));
                    TableNet.receive(player, Request.of(table(helper).getBlockPos(), Request.Kind.LEAVE, 0, 0));
                }).thenIdle(50).thenExecute(() -> {
                    helper.assertFalse(trader.getNavigation().getNodeEvaluator().canOpenDoors(),
                "their own legs again");
                    TestPlayers.leave(player);
                })
                .thenSucceed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH, timeoutTicks = 500)
    public void aGuestWalksAroundTheTable(GameTestHelper helper) {
        var player = atTable(helper);
        var trader = helper.spawn(EntityType.WANDERING_TRADER, new BlockPos(4, 2, 0));
        ask(helper, player, trader);
        double floor = helper.absoluteVec(new Vec3(0, 2, 0)).y;
        helper.onEachTick(() -> helper.assertTrue(trader.getY() < floor + .5, "climbs the table"));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(table(helper).isAttended(trader.getUUID()), "not there yet"))
                .thenExecute(() -> TestPlayers.leave(player)).thenSucceed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH, timeoutTicks = 500)
    public void aGuestDoesNotPassThroughAWall(GameTestHelper helper) {
        var player = atTable(helper);
        var trader = behindAWall(helper, false);
        ask(helper, player, trader);
        helper.startSequence()
                .thenWaitUntil(() -> {
                    helper.assertFalse(table(helper).isAttended(trader.getUUID()), "sits on the other side of the wall");
                    helper.assertTrue(Guest.of(trader) == null, "still tries");
                })
                .thenExecute(() -> {
                    helper.assertTrue(state(player).match().isEmpty(), "the match is called off");
                    TestPlayers.leave(player);
                }).thenSucceed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH, timeoutTicks = 900)
    public void theMatchWaitsForOneWhoIsDisturbed(GameTestHelper helper) {
        var player = atTable(helper);
        var villager = neighbour(helper, 6, 6);
        ask(helper, player, villager);
        int[] move = new int[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(table(helper).isAttended(villager.getUUID()),
                "not there yet")).thenIdle(2)
                .thenExecute(() -> {
            MatchGameTest.use(helper, player);
            move[0] = state(player).match().orElseThrow().move();
            villager.hurt(villager.damageSources().generic(), 1);
        }).thenIdle(3).thenExecute(() -> {
            helper.assertTrue(!table(helper).isAttended(villager.getUUID()) && Guest.of(villager) == null, "has got up");
            bank(helper, player);
            var answer = state(player);
            helper.assertValueEqual(answer.match().orElseThrow().move(), move[0], "nothing is played without them");
        }).thenWaitUntil(() -> helper.assertTrue(table(helper).isAttended(villager.getUUID()), "not back yet"))
                .thenExecute(() -> {
            bank(helper, player);
            helper.assertTrue(told(player).stream().anyMatch(TableNet.Steps.class::isInstance), "goes on");
            TestPlayers.leave(player);
        }).thenSucceed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH, timeoutTicks = 900)
    public void nobodyComesThroughAWall(GameTestHelper helper) {
        var player = atTable(helper);
        var villager = neighbour(helper, 0, 0);
        for (int y = 2; y < 5; y++) for (BlockPos at
                : new BlockPos[]{new BlockPos(1, y, 0), new BlockPos(0, y, 1), new BlockPos(1, y, 1),
                new BlockPos(-1, y, 0), new BlockPos(0, y, -1) }) helper.setBlock(at, Blocks.STONE);
        ask(helper, player, villager);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(
                told(player).stream().anyMatch(p -> p instanceof TableNet.State s && s.match().isEmpty()
                && s.rival().isEmpty()),
                "still hopes")).thenExecute(() -> {
            helper.assertTrue(Guest.of(villager) == null, "is left alone");
            TestPlayers.leave(player);
        }).thenSucceed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH, timeoutTicks = 900)
    public void theOpponentIsRememberedWithTheTable(GameTestHelper helper) {
        var player = atTable(helper);
        var villager = neighbour(helper, 6, 5);
        ask(helper, player, villager);
        TableNet.receive(player, Request.of(table(helper).getBlockPos(), Request.Kind.LEAVE, 0, 0));
        MatchGameTest.use(helper, player);
        helper.assertTrue(state(player).match().isEmpty(), "a match nobody has come to is forgotten");
        ask(helper, player, villager);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(table(helper).isAttended(villager.getUUID()),
                "not there yet")).thenIdle(2)
                .thenExecute(() -> {
            MatchGameTest.reload(helper);
            helper.assertTrue(Guest.of(villager) == null, "nobody holds them any more");
            MatchGameTest.use(helper, player);
            helper.assertValueEqual(state(player).rival().orElseThrow().id().orElseThrow(), villager.getUUID(),
                    "the same opponent");
        }).thenWaitUntil(() -> helper.assertTrue(table(helper).isAttended(villager.getUUID()),
                "asked again")).thenExecute(() -> {
            helper.getLevel().destroyBlock(helper.absolutePos(TableGameTest.part(3)), false);
            helper.assertTrue(Guest.of(villager) == null, "free without the table");
            TestPlayers.leave(player);
        }).thenSucceed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
    public void whoCanBeAsked(GameTestHelper helper) {
        var player = atTable(helper);
        var at = table(helper).getBlockPos();
        var villager = neighbour(helper, 1, 1);
        var child = neighbour(helper, 1, 2);
        child.setBaby(true);
        var refuses = neighbour(helper, 1, 3);
        refuses.addTag("farkle.none");
        var zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(1, 2, 5));
        var around = Neighbour.around(helper.getLevel(), at);
        helper.assertTrue(around.contains(villager) && !around.contains(child) && !around.contains(refuses)
                && !around.contains(zombie), "asks " + around);
        MatchGameTest.use(helper, player);
        told(player);
        for (UUID wrong : List.of(child.getUUID(), refuses.getUUID(), zombie.getUUID(), new UUID(1, 2))) {
            TableNet.receive(player, Request.ask(at, MatchSettings.DEFAULT, List.of(), wrong));
            helper.assertTrue(state(player).match().isEmpty(), "refused");
        }
        MatchGameTest.travels(helper, TableNet.Around.CODEC,
                new TableNet.Around(at, around.stream().map(Neighbour::of).toList(), Optional.of(new UUID(3, 4))));
        MatchGameTest.travels(helper, Request.CODEC, Request.ask(at, MatchSettings.DEFAULT, List.of(), new UUID(5, 6)));
        TestPlayers.leave(player);
        helper.succeed();
    }
}
