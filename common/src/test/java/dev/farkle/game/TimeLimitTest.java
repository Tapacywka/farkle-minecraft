package dev.farkle.game;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Between two people nobody waits forever. */
class TimeLimitTest {
    @Test void timeUpCostsTheTurnAndNothingElse() {
        var match = TableMatch.duel(MatchSettings.DEFAULT, FarkleGame.ORDINARY, FarkleGame.ORDINARY, Stake.NOTHING, new Random(4));
        match.begin();
        int late = 0;
        for (int i = 0; i < 200; i++) {
            MatchState before = match.state();
            int seat = match.turn(), move = match.move();
            assertNull(match.expire(1 - seat, move), "it is not their time that runs");
            assertNull(match.expire(seat, move - 1), "too late to be too late");
            // Now and then somebody sets a die aside first: those points are lost as well.
            if (i % 3 == 0) {
                var state = match.state(seat);
                int[] dice = state.dice().stream().mapToInt(d -> d).toArray();
                int free = ~state.kept() & 63, one = 0;
                for (int d = 0; d < 6; d++) if ((free >> d & 1) != 0 && (dice[d] == 1 || dice[d] == 5)) one = 1 << d;
                if (one != 0) match.play(seat, move, one, false);
                if (match.turn() != seat) continue;
                move = match.move();
            }
            var steps = match.expire(seat, move);
            late++;
            assertTrue(steps.getFirst().late() && !steps.getFirst().isThrow() && steps.get(1).isThrow());
            assertTrue(steps.stream().skip(1).allMatch(TurnStep::isThrow), "only throws without points follow");
            assertEquals(before.totals(), match.state().totals());
            assertEquals(0, match.state().turnScore());
            assertEquals(move + 1, match.move());
            // Every throw but the last one has brought nothing, and each passes the turn once more.
            assertEquals(steps.size() % 2 == 0 ? 1 - seat : seat, match.turn());
        }
        assertTrue(late > 100);
    }

    @Test void theBotDoesNotHurryAnybody() {
        var match = new TableMatch(MatchSettings.DEFAULT, FarkleGame.ORDINARY, new Random(1));
        match.begin();
        assertNull(match.expire(0, match.move()));
    }
}
