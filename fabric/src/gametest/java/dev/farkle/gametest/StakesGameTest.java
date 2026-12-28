package dev.farkle.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.farkle.DicePouch;
import dev.farkle.FarkleConfig;
import dev.farkle.FarkleMod;
import dev.farkle.block.DiceTableBlockEntity;
import dev.farkle.game.DieKind;
import dev.farkle.game.FarkleRules;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.MatchState;
import dev.farkle.game.PouchKind;
import dev.farkle.game.Stake;
import dev.farkle.table.Neighbour;
import dev.farkle.table.Purse;
import dev.farkle.table.TableNet;
import dev.farkle.table.TableNet.Request;
import dev.farkle.table.TableNet.Rival;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Blocks;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Emeralds and dice that people play for: none are lost, none are made, and they always end up with somebody. */
public class StakesGameTest implements FabricGameTest {
    private static final String BATCH = "stakes";
    private static final MatchSettings SHORT = new MatchSettings(1000, MatchSettings.Difficulty.NORMAL, MatchSettings.Style.BALANCED);

    private static BlockPos table(GameTestHelper helper) {
        return helper.absolutePos(TableGameTest.ORIGIN);
    }

    private static DiceTableBlockEntity entity(GameTestHelper helper) {
        return (DiceTableBlockEntity) helper.getLevel().getBlockEntity(table(helper));
    }

    /** Puts these into the pockets of the player, the dice into a pouch. */
    private static void rich(ServerPlayer player, int emeralds, DieKind... dice) {
        player.getInventory().clearContent();
        for (int left = emeralds; left > 0; left -= 64) player.getInventory().add(new ItemStack(Items.EMERALD, Math.min(64, left)));
        if (dice.length == 0) return;
        player.getInventory().add(pouch(PouchKind.PLAIN, dice));
    }

    private static ItemStack pouch(PouchKind make, DieKind... dice) {
        var pouch = new ItemStack(FarkleMod.POUCHES.get(make));
        pouch.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(
                Arrays.stream(dice).map(kind -> new ItemStack(FarkleMod.DICE.get(kind))).toList()));
        return pouch;
    }

    private static void has(GameTestHelper helper, ServerPlayer player, int emeralds, DieKind... dice) {
        helper.assertValueEqual(Purse.emeralds(player), emeralds, "emeralds of " + player.getScoreboardName());
        helper.assertValueEqual(DicePouch.atTable(player).stream().sorted().toList(), Arrays.stream(dice).sorted().toList(),
                "dice of " + player.getScoreboardName());
    }

    private static TableNet.State state(ServerPlayer player) {
        return MatchGameTest.SENT.getOrDefault(player.getUUID(), List.of()).stream().filter(TableNet.State.class::isInstance)
                .map(TableNet.State.class::cast).reduce((a, b) -> b).orElseThrow();
    }

    private static void offer(GameTestHelper helper, ServerPlayer player, List<DieKind> kit, Stake stake) {
        MatchGameTest.SENT.remove(player.getUUID());
        TableNet.receive(player, Request.start(table(helper), SHORT, kit, true).playingFor(stake));
    }

    private static void ask(GameTestHelper helper, ServerPlayer player, Request.Kind kind) {
        TableNet.receive(player, Request.of(table(helper), kind, 0, 0));
    }

    private static MatchState match(GameTestHelper helper, ServerPlayer player) {
        MatchGameTest.SENT.remove(player.getUUID());
        MatchGameTest.use(helper, player);
        return state(player).match().orElse(null);
    }

    /** What scores best is picked and written down at once. */
    private static void bank(GameTestHelper helper, ServerPlayer player, MatchState state) {
        int free = ~state.kept() & 63, mask = 0;
        int best = FarkleRules.bestSelection(FarkleRules.pick(state.dice().stream().mapToInt(d -> d).toArray(), free));
        for (int i = 0, k = 0; i < 6; i++) if ((free >> i & 1) != 0 && (best >> k++ & 1) != 0) mask |= 1 << i;
        TableNet.receive(player, Request.of(table(helper), Request.Kind.BANK, state.move(), mask));
    }

    /** Two people who play for this. */
    private static void begin(GameTestHelper helper, ServerPlayer host, Stake first, ServerPlayer guest, Stake second) {
        MatchGameTest.use(helper, host);
        offer(helper, host, List.of(), first);
        MatchGameTest.use(helper, guest);
        helper.assertValueEqual(state(guest).rival().orElseThrow().stake(), first, "what the guest is told");
        offer(helper, guest, List.of(), second);
        var begun = state(host).match().orElseThrow();
        helper.assertValueEqual(begun.stakes(), List.of(first, second), "stakes");
        helper.assertValueEqual(state(guest).match().orElseThrow().stakes(), List.of(second, first), "from the other side");
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
    public void theWinnerTakesEverything(GameTestHelper helper) {
        var host = MatchGameTest.atTable(helper);
        var guest = TestPlayers.join(helper, "guest");
        rich(host, 40, DieKind.LUCKY, DieKind.EVEN);
        rich(guest, 20, DieKind.PIE);
        begin(helper, host, Stake.of(16, DieKind.LUCKY), guest, Stake.of(16, DieKind.PIE));
        has(helper, host, 24, DieKind.EVEN);
        has(helper, guest, 4);
        MatchGameTest.reload(helper); // the stakes survive a restart
        for (int turn = 0;; turn++) {
            helper.assertTrue(turn < 400, "the duel ends");
            var mine = match(helper, host);
            if (mine == null) break;
            var player = mine.current() == 0 ? host : guest;
            bank(helper, player, player == host ? mine : match(helper, guest));
            if (match(helper, host) == null) {
                var loser = player == host ? guest : host;
                has(helper, player, player == host ? 56 : 36,
                        player == host ? new DieKind[]{DieKind.LUCKY, DieKind.EVEN, DieKind.PIE}
                                : new DieKind[]{DieKind.LUCKY, DieKind.PIE});
                has(helper, loser, loser == host ? 24 : 4, loser == host ? new DieKind[]{DieKind.EVEN} : new DieKind[0]);
                break;
            }
        }
        for (var player : List.of(host, guest)) TestPlayers.leave(player);
        helper.succeed();
    }

    /** The cup is of the make of the pouch that was used when the match began, whatever becomes of that pouch. */
    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
    public void everybodyPlaysWithTheCupOfTheirPouch(GameTestHelper helper) {
        var host = MatchGameTest.atTable(helper);
        var guest = TestPlayers.join(helper, "guest");
        host.getInventory().setItem(3, pouch(PouchKind.END, DieKind.LUCKY));
        host.getInventory().setItem(4, pouch(PouchKind.NETHER, DieKind.PIE));
        guest.getInventory().setItem(9, pouch(PouchKind.FOREST, DieKind.ODD));
        MatchGameTest.use(helper, host);
        helper.assertValueEqual(entity(helper).sitters().getFirst().make(), PouchKind.END, "at the table before the match");
        ask(helper, host, Request.Kind.LEAVE);
        begin(helper, host, Stake.of(0, DieKind.LUCKY), guest, Stake.of(0, DieKind.ODD));
        helper.assertValueEqual(DicePouch.make(host), PouchKind.NETHER, "the first pouch is empty now");
        helper.assertValueEqual(beside(helper, host), PouchKind.END, "it still hangs by their seat");
        helper.assertValueEqual(beside(helper, guest), PouchKind.FOREST, "and that of the other one by theirs");
        for (int time = 0; time < 2; time++) {
            helper.assertValueEqual(match(helper, host).cups(), List.of(PouchKind.END, PouchKind.FOREST), "cups");
            helper.assertValueEqual(match(helper, guest).cups(), List.of(PouchKind.FOREST, PouchKind.END), "from the other side");
            host.getInventory().clearContent();
            MatchGameTest.reload(helper);
        }
        for (var player : List.of(host, guest)) TestPlayers.leave(player);
        helper.succeed();
    }

    /** The pouch that this person has with them at the table, as the clients around know it. */
    private static PouchKind beside(GameTestHelper helper, ServerPlayer player) {
        var table = entity(helper);
        var access = helper.getLevel().registryAccess();
        var copy = new DiceTableBlockEntity(table.getBlockPos(), table.getBlockState());
        copy.loadWithComponents(table.getUpdateTag(access), access);
        return copy.pouch(player.getUUID());
    }

    /** Something that version 0.3.0 has left in a world. */
    private static CompoundTag old(String name) {
        try (var file = StakesGameTest.class.getResourceAsStream("/saves/0.3.0/" + name + ".snbt")) {
            return TagParser.parseTag(new String(file.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException | CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    /** One of the players in there, at a table that has been saved by that version. */
    private static ServerPlayer comesBack(GameTestHelper helper, int number, String table) {
        var player = TestPlayers.join(helper, new GameProfile(new UUID(0xFA, number), "player" + number));
        player.getInventory().clearContent(); // the world remembers what they had in an earlier run
        if (table == null) return player;
        MatchGameTest.listen();
        TableGameTest.floor(helper, Blocks.STONE);
        TableGameTest.place(helper, player, FarkleMod.DICE_TABLE_ITEM);
        player.getInventory().clearContent();
        entity(helper).loadWithComponents(old(table), helper.getLevel().registryAccess());
        return player;
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
    public void aDuelOfTheLastVersionGoesOn(GameTestHelper helper) {
        var host = comesBack(helper, 1, "duel");
        var guest = comesBack(helper, 2, null);
        var match = match(helper, host);
        helper.assertTrue(match.totals().equals(List.of(250, 100)) && match.current() == 1 && match.move() == 3
                && match.cups().equals(PouchKind.BOTH_PLAIN), "as it was left: " + match);
        helper.assertValueEqual(match.stakes(), List.of(Stake.of(16, DieKind.LUCKY), Stake.of(16, DieKind.PIE)), "stakes");
        for (int turn = 0; match != null; turn++) {
            helper.assertTrue(turn < 400, "the duel ends");
            var player = match.current() == 0 ? host : guest;
            bank(helper, player, player == host ? match : match(helper, guest));
            match = match(helper, host);
        }
        helper.assertValueEqual(Math.max(Purse.emeralds(host), Purse.emeralds(guest)), 32, "the winner gets both stakes");
        helper.assertValueEqual(Purse.emeralds(host) + Purse.emeralds(guest), 32, "and the loser nothing");
        for (var one : List.of(host, guest)) TestPlayers.leave(one);
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
    public void whatTheLastVersionHasLeftIsKept(GameTestHelper helper) {
        var player = comesBack(helper, 3, "solo");
        var match = match(helper, player);
        helper.assertTrue(match.totals().equals(List.of(250, 0)) && match.kit().getFirst() == DieKind.LUCKY && !match.duel()
                && match.cups().equals(PouchKind.BOTH_PLAIN), "the match with the bot: " + match);
        MatchGameTest.SENT.remove(player.getUUID());
        bank(helper, player, match);
        helper.assertTrue(MatchGameTest.SENT.getOrDefault(player.getUUID(), List.of()).stream()
                .anyMatch(news -> news instanceof TableNet.Steps steps && steps.move() == match.move() + 1), "goes on");
        var pouch = ItemStack.parse(helper.getLevel().registryAccess(), old("pouch")).orElseThrow();
        helper.assertTrue(DicePouch.make(pouch) == PouchKind.PLAIN && DicePouch.contents(pouch).size() == DicePouch.CAPACITY,
                "a full pouch: " + DicePouch.contents(pouch));
        TestPlayers.leave(player);
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
    public void theTableStillOwesWhatTheLastVersionOwed(GameTestHelper helper) {
        var player = comesBack(helper, 4, "owed");
        helper.startSequence().thenIdle(12).thenExecute(() -> {
            helper.assertValueEqual(Purse.emeralds(player), 16, "paid out");
            TestPlayers.leave(player);
        }).thenSucceed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
    public void aloneOnePlaysWithTheCupOfTheirPouchToo(GameTestHelper helper) {
        var player = MatchGameTest.atTable(helper);
        MatchGameTest.use(helper, player);
        helper.assertTrue(beside(helper, player) == null, "has no pouch");
        ask(helper, player, Request.Kind.LEAVE);
        player.getInventory().setItem(20, pouch(PouchKind.OCEAN));
        MatchGameTest.use(helper, player);
        helper.assertValueEqual(beside(helper, player), PouchKind.OCEAN, "their pouch");
        MatchGameTest.SENT.remove(player.getUUID());
        TableNet.receive(player, Request.start(table(helper), SHORT, List.of(), false));
        helper.assertValueEqual(match(helper, player).cups(), List.of(PouchKind.OCEAN, PouchKind.PLAIN), "cups");
        TestPlayers.leave(player);
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
    public void nobodyPlaysForWhatTheyDoNotHave(GameTestHelper helper) {
        var host = MatchGameTest.atTable(helper);
        var guest = TestPlayers.join(helper, "guest");
        rich(host, 16, DieKind.LUCKY);
        rich(guest, 100, DieKind.PIE);
        MatchGameTest.use(helper, host);
        var lucky = new ArrayList<>(Collections.nCopies(6, DieKind.ORDINARY));
        lucky.set(0, DieKind.LUCKY);
        for (Stake wrong : List.of(new Stake(32, List.of()), new Stake(5, List.of()), new Stake(-4, List.of()),
                Stake.of(4, DieKind.WEIGHTED), Stake.of(4, DieKind.ORDINARY),
                new Stake(4, List.of(DieKind.LUCKY, DieKind.LUCKY)))) {
            offer(helper, host, List.of(), wrong);
            helper.assertTrue(state(host).rival().isEmpty(), "no offer for " + wrong);
        }
        offer(helper, host, lucky, Stake.of(4, DieKind.LUCKY));
        helper.assertTrue(state(host).rival().isEmpty(), "a die is played with or for, not both");

        offer(helper, host, List.of(), Stake.of(16, DieKind.LUCKY));
        MatchGameTest.use(helper, guest);
        for (Stake wrong : List.of(Stake.NONE, Stake.of(16, null), Stake.of(8, DieKind.PIE), Stake.of(16, DieKind.LUCKY))) {
            offer(helper, guest, List.of(), wrong);
            helper.assertValueEqual(state(guest).rival().orElseThrow().phase(), Rival.Phase.INVITED, "not an answer: " + wrong);
        }
        has(helper, host, 16, DieKind.LUCKY);
        has(helper, guest, 100, DieKind.PIE);
        // The host has spent it before anybody came.
        rich(host, 15, DieKind.LUCKY);
        offer(helper, guest, List.of(), Stake.of(16, DieKind.PIE));
        helper.assertTrue(state(guest).match().isEmpty() && state(host).rival().isEmpty(), "the offer is gone");
        has(helper, host, 15, DieKind.LUCKY);
        has(helper, guest, 100, DieKind.PIE);
        for (var player : List.of(host, guest)) TestPlayers.leave(player);
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
    public void theTableKeepsWhatNobodyTakes(GameTestHelper helper) {
        var host = MatchGameTest.atTable(helper);
        var guest = TestPlayers.join(helper, "guest");
        rich(host, 8);
        rich(guest, 8);
        begin(helper, host, Stake.of(8, null), guest, Stake.of(8, null));
        var home = host.position();
        host.moveTo(home.x + 30, home.y, home.z);
        ask(helper, guest, Request.Kind.GIVE_UP);
        has(helper, host, 0);
        has(helper, guest, 0);
        MatchGameTest.reload(helper);
        host.moveTo(home.x, home.y, home.z);
        helper.startSequence().thenIdle(12).thenExecute(() -> {
            has(helper, host, 16);
            has(helper, guest, 0);
            for (var player : List.of(host, guest)) TestPlayers.leave(player);
        }).thenSucceed();
    }

    /** The one who waits has closed the screen, so that they see nothing of the end. */
    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
    public void whoeverLooksAwayReadsHowItEnded(GameTestHelper helper) {
        var host = MatchGameTest.atTable(helper);
        var guest = TestPlayers.join(helper, "guest");
        rich(host, 8);
        rich(guest, 8);
        begin(helper, host, Stake.of(8, null), guest, Stake.of(8, null));
        for (int turn = 0;; turn++) {
            helper.assertTrue(turn < 400, "the duel ends");
            var mine = match(helper, host);
            var player = mine.current() == 0 ? host : guest;
            var other = player == host ? guest : host;
            var state = match(helper, player);
            ask(helper, other, Request.Kind.LEAVE);
            bank(helper, player, state);
            if (match(helper, player) != null) continue;
            helper.assertValueEqual(TestPlayers.heard(player), List.of(), "what the winner reads, who sees it");
            helper.assertValueEqual(TestPlayers.heard(other), List.of("farkle.table.missed", "farkle.table.paid"),
                    "what the loser reads");
            break;
        }
        for (var player : List.of(host, guest)) TestPlayers.leave(player);
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void stakesAreToldInWords(GameTestHelper helper) {
        var both = Stake.of(16, DieKind.LUCKY).plus(Stake.of(16, DieKind.LUCKY));
        helper.assertValueEqual(Purse.describe(both).getString(), "32 × Emerald, 2 × Lucky Die", "both stakes");
        helper.assertValueEqual(Purse.describe(Stake.of(0, DieKind.PIE)).getString(), new ItemStack(FarkleMod.DICE.get(DieKind.PIE))
                .getHoverName().getString(), "one die");
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
    public void whoeverComesBackReadsThatTheyHaveWon(GameTestHelper helper) throws IOException {
        var host = MatchGameTest.atTable(helper);
        var guest = TestPlayers.join(helper, "guest");
        rich(host, 8);
        rich(guest, 8);
        begin(helper, host, Stake.of(8, null), guest, Stake.of(8, null));
        TestPlayers.leave(guest);
        ask(helper, host, Request.Kind.GIVE_UP);
        helper.assertValueEqual(TestPlayers.heard(host), List.of(), "whoever gives up knows it");
        var disk = helper.getLevel().getServer().overworld().getDataStorage();
        disk.save();
        var saved = disk.readTagFromDisk("farkle_letters", null, SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        helper.assertTrue(saved.getCompound("data").getCompound("waiting").contains(guest.getStringUUID()), "it survives a restart");
        var back = TestPlayers.join(helper, guest.getGameProfile());
        helper.assertValueEqual(TestPlayers.heard(back), List.of("farkle.table.won", "farkle.table.prize"), "what they read");
        TestPlayers.leave(back);
        back = TestPlayers.join(helper, guest.getGameProfile());
        helper.assertValueEqual(TestPlayers.heard(back), List.of(), "only once");
        for (var player : List.of(host, back)) TestPlayers.leave(player);
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
    public void aBrokenTableGivesEverythingBack(GameTestHelper helper) {
        var host = MatchGameTest.atTable(helper);
        var guest = TestPlayers.join(helper, "guest");
        rich(host, 70, DieKind.LUCKY);
        rich(guest, 64, DieKind.ODD);
        begin(helper, host, Stake.of(64, DieKind.LUCKY), guest, Stake.of(64, DieKind.ODD));
        guest.moveTo(guest.getX() + 30, guest.getY(), guest.getZ());
        helper.getLevel().destroyBlock(helper.absolutePos(TableGameTest.part(3)), false);
        has(helper, host, 70, DieKind.LUCKY);
        has(helper, guest, 0);
        helper.assertValueEqual(TestPlayers.dropped(helper, Items.EMERALD).stream().mapToInt(e -> e.getItem().getCount()).sum(), 64,
                "emeralds where the table was");
        helper.assertValueEqual(TestPlayers.dropped(helper, FarkleMod.DICE.get(DieKind.ODD)).size(), 1, "and the die");
        for (var player : List.of(host, guest)) TestPlayers.leave(player);
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "no stakes")
    public void aWorldCanDoWithout(GameTestHelper helper) {
        var config = FarkleConfig.get();
        try {
            config.stakes = false;
            var host = MatchGameTest.atTable(helper);
            rich(host, 16);
            MatchGameTest.use(helper, host);
            offer(helper, host, List.of(), Stake.of(16, null));
            helper.assertValueEqual(state(host).rival().orElseThrow().stake(), Stake.NONE, "stake");
            helper.assertFalse(Neighbour.of(helper.spawn(EntityType.VILLAGER, new BlockPos(1, 2, 6))).stakes(), "nor with others");
            TestPlayers.leave(host);
        } finally {
            config.reset(true);
        }
        helper.succeed();
    }

    // --- with those who live in the world ---

    private static Villager neighbour(GameTestHelper helper, String skill) {
        for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        var villager = helper.spawn(EntityType.VILLAGER, new BlockPos(5, 2, 6));
        villager.addTag("farkle." + skill);
        return villager;
    }

    /** The goal is so far away that the neighbour cannot win before the player has had a turn. */
    private static MatchState play(GameTestHelper helper, ServerPlayer player, Villager villager, int emeralds) {
        MatchGameTest.use(helper, player);
        MatchGameTest.SENT.remove(player.getUUID());
        var far = new MatchSettings(10000, MatchSettings.Difficulty.NORMAL, MatchSettings.Style.BALANCED);
        TableNet.receive(player, Request.ask(table(helper), far, List.of(), villager.getUUID()).playingFor(Stake.of(emeralds, null)));
        return state(player).match().orElseThrow();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH, timeoutTicks = 500)
    public void aNeighbourPlaysForStakesOnceADay(GameTestHelper helper) {
        var player = MatchGameTest.atTable(helper);
        var villager = neighbour(helper, "normal");
        rich(player, 50);
        helper.assertTrue(play(helper, player, villager, 32).stakes().equals(Stake.NOTHING), "that is too much for them");
        ask(helper, player, Request.Kind.LEAVE);
        helper.assertValueEqual(play(helper, player, villager, 16).stakes(), Collections.nCopies(2, Stake.of(16, null)), "stakes");
        has(helper, player, 34);
        ask(helper, player, Request.Kind.LEAVE); // before they have come
        has(helper, player, 50);
        helper.assertTrue(Neighbour.of(villager).stakes(), "nothing has been played for yet");
        play(helper, player, villager, 16);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(entity(helper).isAttended(villager.getUUID()), "not there yet"))
                .thenIdle(2).thenExecute(() -> {
            helper.assertFalse(Neighbour.of(villager).stakes(), "enough for today");
            for (int turn = 0; turn < 400; turn++) {
                var state = match(helper, player);
                if (state == null) break;
                bank(helper, player, state);
            }
            int now = Purse.emeralds(player);
            helper.assertTrue(match(helper, player) == null && (now == 34 || now == 66), "won or lost all: " + now);
            helper.assertTrue(play(helper, player, villager, 4).stakes().equals(Stake.NOTHING), "only for fun after that");
            has(helper, player, now);
            helper.getLevel().setDayTime(helper.getLevel().getDayTime() + 24000);
            helper.assertTrue(Neighbour.of(villager).stakes(), "another day");
            TestPlayers.leave(player);
        }).thenSucceed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH, timeoutTicks = 500)
    public void whoeverGivesUpPays(GameTestHelper helper) {
        var player = MatchGameTest.atTable(helper);
        var villager = neighbour(helper, "hard");
        rich(player, 32);
        play(helper, player, villager, 32);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(entity(helper).isAttended(villager.getUUID()), "not there yet"))
                .thenIdle(2).thenExecute(() -> {
            ask(helper, player, Request.Kind.GIVE_UP);
            has(helper, player, 0);
            TestPlayers.leave(player);
        }).thenSucceed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = BATCH, timeoutTicks = 500)
    public void nothingGoesToTheDead(GameTestHelper helper) {
        var player = MatchGameTest.atTable(helper);
        var villager = neighbour(helper, "easy");
        rich(player, 4);
        play(helper, player, villager, 4);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(entity(helper).isAttended(villager.getUUID()), "not there yet"))
                .thenIdle(2).thenExecute(() -> {
            has(helper, player, 0);
            villager.discard();
            ask(helper, player, Request.Kind.GIVE_UP);
            has(helper, player, 4);
            TestPlayers.leave(player);
        }).thenSucceed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void messagesAboutStakesArriveUnchanged(GameTestHelper helper) {
        var at = new BlockPos(5, 6, 7);
        var stake = Stake.of(64, DieKind.WEIGHTED);
        var plain = Collections.nCopies(6, DieKind.ORDINARY);
        var state = new MatchState(SHORT, plain, List.of(1, 2), List.of(1, 2, 3, 4, 5, 6), 0, 0, 1, 1, true, plain, 0,
                List.of(stake, Stake.of(64, DieKind.EVEN)), List.of(PouchKind.END, PouchKind.OCEAN));
        MatchGameTest.travels(helper, Request.CODEC, Request.start(at, SHORT, plain, true).playingFor(stake));
        MatchGameTest.travels(helper, TableNet.State.CODEC, new TableNet.State(at, true, Optional.of(state),
                Optional.of(new Rival(Rival.Phase.INVITED, "rival", Optional.of(new UUID(7, -9)), 4000, 3, stake))));
        MatchGameTest.travels(helper, TableNet.Steps.CODEC, new TableNet.Steps(at, 9, List.of(), Optional.of(DieKind.PIE)));
        helper.succeed();
    }
}
