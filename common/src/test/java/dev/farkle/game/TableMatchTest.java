package dev.farkle.game;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class TableMatchTest {
    private static final List<DieKind> KIT = List.of(DieKind.PIE, DieKind.LUCKY, DieKind.WEIGHTED,
            DieKind.ORDINARY, DieKind.EVEN, DieKind.ODD);

    /** Follows the steps the way a client does. */
    private static void follow(FarkleGame seen, List<TurnStep> steps) {
        for (TurnStep step : steps) {
            if (seen.phase == FarkleGame.Phase.FARKLE) seen.pass();
            if (step.isThrow()) {
                assertEquals(FarkleGame.Phase.START, seen.phase);
                seen.roll(step.faces());
            } else {
                assertEquals(FarkleGame.RIVAL, seen.current);
                seen.select(step.mask());
                if (step.bank()) {
                    assertTrue(seen.canBank());
                    seen.bank();
                } else {
                    assertTrue(seen.setAside());
                }
            }
        }
        if (seen.phase == FarkleGame.Phase.FARKLE) fail("the server stopped at a bust");
    }

    private static void same(FarkleGame seen, MatchState state) {
        assertEquals(state.totals(), List.of(seen.totals[0], seen.totals[1]));
        assertEquals(state.dice(), Arrays.stream(seen.dice).boxed().toList());
        assertEquals(state.kept(), ~seen.freeMask() & 63);
        assertEquals(state.turnScore(), seen.turnScore);
    }

    @Test void clientsFollowWholeMatchesAlsoWhenSavedAfterEveryMove() {
        int[] wins = new int[2];
        Random random = new Random(176);
        for (int target : MatchSettings.TARGETS) for (var level : MatchSettings.Difficulty.values())
            for (var style : MatchSettings.Style.values()) {
                var settings = new MatchSettings(target, level, style);
                var match = new TableMatch(settings, KIT, random);
                var seen = new FarkleGame(new Random(), settings, KIT);
                follow(seen, match.begin());
                while (!match.over()) {
                    same(seen, match.state());
                    match = new TableMatch(match.state(), random);
                    int free = seen.freeMask(), best = FarkleRules.bestSelection(FarkleRules.pick(seen.dice, free));
                    int mask = 0;
                    for (int i = 0, n = 0; i < 6; i++) {
                        if ((free >> i & 1) != 0 && (best >> n++ & 1) != 0) mask |= 1 << i;
                    }
                    boolean bank = random.nextInt(3) == 0;
                    seen.select(mask);
                    if (bank) seen.bank();
                    else assertTrue(seen.setAside());
                    follow(seen, match.play(match.move(), mask, bank));
                }
                assertEquals(FarkleGame.Phase.OVER, seen.phase);
                assertTrue(seen.totals[seen.winner] >= target);
                wins[seen.winner]++;
            }
        assertTrue(wins[0] > 0 && wins[1] > 0, "both sides should win some of the matches");
    }

    @Test void bothPeopleSeeTheSameDuelFromTheirOwnSide() {
        Random random = new Random(176);
        int[] wins = new int[2], starts = new int[2];
        var other = List.of(DieKind.WEIGHTED, DieKind.ORDINARY, DieKind.ORDINARY, DieKind.PIE, DieKind.PIE, DieKind.LUCKY);
        for (int n = 0; n < 60; n++) {
            var match = TableMatch.duel(MatchSettings.DEFAULT, KIT, other, Stake.NOTHING, random);
            FarkleGame[] seen = new FarkleGame[2];
            for (int seat = 0; seat < 2; seat++) seen[seat] = FarkleGame.resume(new Random(), match.state(seat));
            assertEquals(1, seen[0].current ^ seen[1].current);
            starts[match.state().current()]++;
            var steps = match.begin();
            for (FarkleGame game : seen) follow(game, steps);
            while (!match.over()) {
                int seat = match.state().current();
                for (int i = 0; i < 2; i++) {
                    same(seen[i], match.state(i));
                    assertEquals(i ^ seat, seen[i].current);
                    for (int d = 0; d < 6; d++) assertEquals((seat == 0 ? KIT : other).get(d), seen[i].kind(d));
                }
                var actor = seen[seat];
                int free = actor.freeMask(), best = FarkleRules.bestSelection(FarkleRules.pick(actor.dice, free)), mask = 0;
                for (int i = 0, k = 0; i < 6; i++) if ((free >> i & 1) != 0 && (best >> k++ & 1) != 0) mask |= 1 << i;
                boolean bank = random.nextInt(3) == 0;
                assertNull(match.play(1 - seat, match.move(), mask, bank), "not their turn");
                match = new TableMatch(match.state(), random); // saved and loaded
                steps = match.play(seat, match.move(), mask, bank);
                actor.select(mask);
                if (bank) actor.bank();
                else assertTrue(actor.setAside());
                follow(actor, steps);
                follow(seen[1 - seat], TableMatch.seenByRival(mask, bank, steps));
            }
            assertEquals(1, seen[0].winner ^ seen[1].winner);
            wins[seen[0].winner]++;
        }
        assertTrue(wins[0] > 5 && wins[1] > 5 && starts[0] > 5 && starts[1] > 5, "neither side is favoured");
    }

    @Test void eachSideSeesItsOwnCupFirstAlsoAfterSaving() {
        var match = TableMatch.duel(MatchSettings.DEFAULT, KIT, FarkleGame.ORDINARY, Stake.NOTHING, new Random(3));
        assertEquals(PouchKind.BOTH_PLAIN, match.state().cups());
        match.with(PouchKind.NETHER, PouchKind.OCEAN);
        assertEquals(List.of(PouchKind.NETHER, PouchKind.OCEAN), match.state(0).cups());
        assertEquals(List.of(PouchKind.OCEAN, PouchKind.NETHER), match.state(1).cups());
        assertEquals(match.state(), new TableMatch(match.state(), new Random()).state());
    }

    @Test void refusesWhatTheRulesForbidAndChangesNothing() {
        // 1 is set aside; 5 scores, 2 does not
        var state = new MatchState(MatchSettings.DEFAULT, KIT, List.of(500, 0), List.of(1, 5, 2, 3, 4, 6), 1, 100, 7, 9,
                false, FarkleGame.ORDINARY, 0);
        var match = new TableMatch(state, new Random(1));
        assertNull(match.play(8, 2, false), "late request");
        assertNull(match.play(10, 2, false), "request from the future");
        assertNull(match.play(9, 0, false), "throw without setting aside");
        assertNull(match.play(9, 4, false), "a die that does not score");
        assertNull(match.play(9, 6, true), "bank with a die that does not score");
        assertNull(match.play(9, 3, false), "a die set aside before");
        assertNull(match.play(9, 64, false), "no such die");
        assertNull(match.play(9, -1, true), "no such mask");
        assertEquals(state, match.state());

        assertNotNull(match.play(9, 2, true));
        assertEquals(650, match.state().totals().get(0));
        assertNull(match.play(9, 2, true), "the same request twice");
    }

    @Test void passingWithoutAPickKeepsWhatWasSetAside() {
        var state = new MatchState(MatchSettings.DEFAULT, KIT, List.of(500, 0), List.of(1, 5, 2, 3, 4, 6), 1, 100, 7, 9,
                false, FarkleGame.ORDINARY, 0);
        var match = new TableMatch(state, new Random(1));
        assertNotNull(match.play(9, 0, true));
        assertEquals(600, match.state().totals().get(0));
    }

    @Test void winningBankEndsTheMatchWithoutAnotherThrow() {
        var state = new MatchState(MatchSettings.DEFAULT, KIT, List.of(3950, 0), List.of(1, 5, 2, 3, 4, 6), 0, 0, 7, 9,
                false, FarkleGame.ORDINARY, 0);
        var match = new TableMatch(state, new Random(1));
        assertEquals(List.of(), match.play(9, 2, true));
        assertTrue(match.over());
        assertNull(match.play(10, 1, false));
    }
}
