package dev.farkle.game;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class DieKindTest {
    @Test void allTicketsMatchReference() {
        int[][] weights = {{1, 1, 1, 1, 1, 1}, {6, 1, 2, 3, 4, 6}, {10, 1, 1, 1, 1, 1},
                {6, 0, 1, 1, 6, 4}, {2, 8, 2, 8, 2, 8}, {8, 2, 8, 2, 8, 2}, {6, 1, 3, 3, 0, 0}};
        for (DieKind kind : DieKind.values()) {
            int[] expected = weights[kind.ordinal()];
            int sum = Arrays.stream(expected).sum();
            var tickets = new Random() {
                int next;
                @Override
                public int nextInt(int bound) {
                    assertEquals(sum, bound);
                    return next++;
                }
            };
            int[] actual = new int[6];
            for (int i = 0; i < sum; i++) actual[kind.roll(tickets) - 1]++;
            assertArrayEquals(expected, actual);
        }
    }

    @Test void displayedOddsMatchTheRollDistribution() {
        int[][] tenths = {
                {167, 167, 167, 167, 167, 167},
                {273, 45, 91, 136, 182, 273},
                {667, 67, 67, 67, 67, 67},
                {333, 0, 56, 56, 333, 222},
                {67, 267, 67, 267, 67, 267},
                {267, 67, 267, 67, 267, 67},
                {462, 77, 231, 231, 0, 0}
        };
        for (DieKind kind : DieKind.values()) {
            for (int face = 1; face <= 6; face++)
                assertEquals(tenths[kind.ordinal()][face - 1], kind.tenthsOfPercent(face));
        }
    }

    @Test void duplicateDiceAndOrdinaryFillBelongToHumanOnly() {
        var game = new FarkleGame(new Random(5), MatchSettings.DEFAULT,
                List.of(DieKind.PIE, DieKind.PIE, DieKind.WEIGHTED));
        game.roll();
        assertTrue(game.dice[0] <= 4 && game.dice[1] <= 4);
        assertEquals(DieKind.ORDINARY, game.kind(3));
        game.current = FarkleGame.RIVAL;
        for (int i = 0; i < 6; i++) assertEquals(DieKind.ORDINARY, game.kind(i));
        game.current = FarkleGame.HOST;
        assertEquals(DieKind.WEIGHTED, game.kind(2));
    }
}
