package dev.farkle.game;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class FarkleRulesTest {

    @Test
    void scoresSelections() {
        assertEquals(100, FarkleRules.score(new int[]{1}));
        assertEquals(150, FarkleRules.score(new int[]{1, 5}));
        assertEquals(1000, FarkleRules.score(new int[]{1, 1, 1}));
        assertEquals(200, FarkleRules.score(new int[]{2, 2, 2}));
        assertEquals(800, FarkleRules.score(new int[]{2, 2, 2, 2, 2}));
        assertEquals(4800, FarkleRules.score(new int[]{6, 6, 6, 6, 6, 6}));
        assertEquals(1500, FarkleRules.score(new int[]{3, 1, 2, 6, 5, 4}));
        assertEquals(500, FarkleRules.score(new int[]{1, 2, 3, 4, 5}));
        assertEquals(750, FarkleRules.score(new int[]{2, 3, 4, 5, 6}));
        assertEquals(600, FarkleRules.score(new int[]{1, 2, 3, 4, 5, 1}));
        assertEquals(800, FarkleRules.score(new int[]{3, 3, 3, 5, 5, 5}));
        // every die must score
        assertEquals(0, FarkleRules.score(new int[]{1, 2}));
        assertEquals(0, FarkleRules.score(new int[]{2, 2}));
        assertEquals(0, FarkleRules.score(new int[]{}));
    }

    @Test
    void detectsFarkle() {
        assertFalse(FarkleRules.hasScoring(new int[]{2, 3, 4, 6, 6, 2}));
        assertTrue(FarkleRules.hasScoring(new int[]{2, 3, 4, 6, 6, 5}));
        assertTrue(FarkleRules.hasScoring(new int[]{4, 4, 4}));
    }

    @Test
    void bestSelectionTakesMostPointsWithFewestDice() {
        // 1,1,1 = 1000 beats 1+1 = 200; the 3 and 2 never score
        assertEquals(0b000111, FarkleRules.bestSelection(new int[]{1, 1, 1, 3, 2, 4}));
        assertEquals(0, FarkleRules.bestSelection(new int[]{2, 3, 4, 6}));
    }

    @Test
    void setAsideKeepsTheTurnAndThrowsOnlyTheRest() {
        FarkleGame game = new FarkleGame(new Random(3));
        while (game.phase != FarkleGame.Phase.CHOOSING) {
            game.pass();
            game.roll();
        }
        game.botChoose();
        int points = game.selectionScore();
        int picked = 0;
        for (boolean s : game.selected) {
            picked += s ? 1 : 0;
        }
        assertTrue(game.setAside());
        assertEquals(FarkleGame.Phase.START, game.phase);
        assertEquals(points, game.turnScore);
        int kept = 0;
        for (boolean k : game.kept) {
            kept += k ? 1 : 0;
        }
        assertEquals(picked == 6 ? 0 : picked, kept); // six set aside = hot dice, all back in the cup
        int[] before = game.dice.clone();
        game.roll();
        for (int i = 0; i < 6; i++) {
            if (game.kept[i]) {
                assertEquals(before[i], game.dice[i], "kept dice are not rerolled");
            }
        }
        assertTrue(game.phase == FarkleGame.Phase.CHOOSING || game.phase == FarkleGame.Phase.FARKLE);
        assertFalse(game.setAside(), "nothing selected yet");
    }

    @Test
    void passWithNothingSelectedBanksWhatWasSetAside() {
        for (int seed = 0; ; seed++) {
            FarkleGame game = new FarkleGame(new Random(seed));
            game.roll();
            if (game.phase != FarkleGame.Phase.CHOOSING) {
                continue;
            }
            game.botChoose();
            int points = game.selectionScore();
            game.setAside();
            game.roll();
            if (game.phase != FarkleGame.Phase.CHOOSING || points >= FarkleRules.TARGET) {
                continue;
            }
            assertTrue(game.nothingSelected());
            assertTrue(game.canBank(), "pass is allowed with nothing selected");
            for (int i = 0; i < 6; i++) {
                if (!game.kept[i] && game.dice[i] != 1 && game.dice[i] != 5) {
                    game.toggle(i);
                    assertFalse(game.canBank(), "a selection that does not score blocks the pass");
                    game.toggle(i);
                    break;
                }
            }
            game.bank();
            assertEquals(points, game.totals[FarkleGame.HUMAN]);
            assertEquals(FarkleGame.BOT, game.current);
            game.end(FarkleGame.BOT);
            assertEquals(FarkleGame.Phase.OVER, game.phase);
            assertEquals(FarkleGame.BOT, game.winner);
            return;
        }
    }

    @Test
    void surrenderClearsInvalidSelectionAndUnbankedPoints() {
        FarkleGame game = new FarkleGame(new Random(5));
        game.phase = FarkleGame.Phase.CHOOSING;
        game.turnScore = 500;
        game.dice[0] = 2;
        game.toggle(0);
        game.end(FarkleGame.BOT);
        assertTrue(game.nothingSelected());
        assertEquals(0, game.turnScore);
        assertEquals(0, game.totals[0]);
        assertEquals(FarkleGame.BOT, game.winner);
    }

    @Test
    void botGamesAlwaysFinish() {
        for (int seed = 0; seed < 200; seed++) {
            FarkleGame game = new FarkleGame(new Random(seed));
            for (int step = 0; game.phase != FarkleGame.Phase.OVER; step++) {
                assertTrue(step < 100_000, "game did not end, seed " + seed);
                switch (game.phase) {
                    case START -> game.roll();
                    case FARKLE -> game.pass();
                    case CHOOSING -> {
                        game.botChoose();
                        assertTrue(game.selectionScore() > 0);
                        if (game.botWantsToBank()) {
                            game.bank();
                        } else {
                            game.roll();
                        }
                    }
                    default -> fail();
                }
            }
            int winner = game.winner;
            game.end(FarkleGame.BOT);
            assertEquals(winner, game.winner);
            assertEquals(0, game.turnScore);
            assertTrue(game.totals[game.winner] >= FarkleRules.TARGET);
        }
    }
}
