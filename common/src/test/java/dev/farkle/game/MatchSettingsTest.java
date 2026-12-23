package dev.farkle.game;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;

import static dev.farkle.game.MatchSettings.*;
import static org.junit.jupiter.api.Assertions.*;

class MatchSettingsTest {
    @Test void allPresetsBankAWinningRollAndUseTheConfiguredGoal() {
        for (int target : TARGETS) for (Difficulty level : Difficulty.values()) for (Style style : Style.values()) {
            var game = new FarkleGame(new Random(176), new MatchSettings(target, level, style));
            game.current = FarkleGame.RIVAL;
            game.totals[game.current] = target - 100;
            game.roll();
            game.botChoose();
            assertTrue(game.botWantsToBank());
            game.bank();
            assertEquals(FarkleGame.RIVAL, game.winner);
            assertEquals(FarkleGame.Phase.OVER, game.phase);
        }
    }

    @Test void longMatchContinuesPastOriginalGoal() {
        var game = new FarkleGame(new Random(176), new MatchSettings(10000, Difficulty.NORMAL, Style.BALANCED));
        game.totals[0] = 3950;
        game.roll();
        game.toggle(0);
        game.bank();
        assertEquals(4000, game.totals[0]);
        assertEquals(FarkleGame.Phase.START, game.phase);
        assertEquals(-1, game.winner);
    }

    @Test void skillAndRiskChangeDecisionsWithoutConsumingTheRollGenerator() {
        for (Difficulty level : Difficulty.values()) for (Style style : Style.values()) {
            var game = new FarkleGame(new Random(176), new MatchSettings(4000, level, style));
            var reference = new Random(176);
            game.roll();
            for (int d : game.dice) assertEquals(reference.nextInt(6) + 1, d);
            game.dice[5] = 4; // two fives and a one, no straight
            game.botChoose();
            assertTrue(game.selectionScore() > 0);
            if (level == Difficulty.EASY) assertEquals(style != Style.BOLD, game.botWantsToBank());
            if (level == Difficulty.NORMAL) {
                game.turnScore = 200;
                assertEquals(style == Style.CAUTIOUS, game.botWantsToBank());
            }
            game.bank();
            game.roll();
            for (int d : game.dice) assertEquals(reference.nextInt(6) + 1, d);
        }
    }

    @Test void expertCanTradeFiftyPointsForAnExtraDieButBanksAWin() {
        var game = new FarkleGame(new Random(1), new MatchSettings(4000, Difficulty.HARD, Style.BALANCED));
        game.roll();
        assertArrayEquals(new int[]{4, 5, 2, 4, 3, 5}, game.dice);
        game.botChoose();
        assertEquals(50, game.selectionScore());
        assertFalse(game.botWantsToBank());
        game.turnScore = 3900;
        game.botChoose();
        assertEquals(100, game.selectionScore());
        assertTrue(game.botWantsToBank());
    }

    @Test void expertIgnoresKeptDiceAndRecognizesHotDice() {
        var game = new FarkleGame(new Random(176), new MatchSettings(4000, Difficulty.HARD, Style.BALANCED));
        game.roll();
        Arrays.fill(game.kept, true);
        game.kept[0] = false;
        game.botChoose();
        assertEquals(50, game.selectionScore());
        assertFalse(game.botWantsToBank());
        assertTrue(game.setAside());
        assertTrue(game.hotDice);
    }
}
