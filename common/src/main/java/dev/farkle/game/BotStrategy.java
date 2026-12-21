package dev.farkle.game;

import java.util.ArrayList;
import java.util.List;

/** Expected value of finishing this turn, using only the visible dice and score. */
final class BotStrategy {
    private static final int UNIT = 50;
    private record Outcome(int weight, int[] scores) {}
    private static final List<List<Outcome>> ROLLS = rolls();

    // Enumerate each multiset once. Its weight is the number of ordered rolls
    // it represents. A bust contributes zero but stays in the denominator.
    private static List<List<Outcome>> rolls() {
        List<List<Outcome>> rows = new ArrayList<>();
        for (int n = 1; n <= 6; n++) {
            List<Outcome> row = new ArrayList<>();
            enumerate(row, new int[n], 0, 1, 0, 1);
            rows.add(row);
        }
        return rows;
    }

    private static void enumerate(List<Outcome> row, int[] dice, int i, int min, int run, int weight) {
        if (i < dice.length) {
            for (int face = min; face <= 6; face++) {
                dice[i] = face;
                int copies = face == min ? run + 1 : 1;
                enumerate(row, dice, i + 1, face, copies, weight * (i + 1) / copies);
            }
            return;
        }
        if (!FarkleRules.hasScoring(dice)) return;
        int[] scores = new int[dice.length + 1];
        for (int mask = 1; mask < 1 << dice.length; mask++) {
            int used = Integer.bitCount(mask);
            scores[used] = Math.max(scores[used], FarkleRules.score(FarkleRules.pick(dice, mask)));
        }
        row.add(new Outcome(weight, scores));
    }

    private final double[][] roll;
    private final double[] bank;
    private final int goal;

    BotStrategy(int remaining, MatchSettings.Style style) {
        goal = remaining;
        int steps = (remaining + UNIT - 1) / UNIT;
        roll = new double[steps + 1][7];
        bank = new double[steps + 1];
        double exponent = switch (style) {
            case CAUTIOUS -> .72;
            case BALANCED -> 1;
            case BOLD -> 1.32;
        };
        // Every legal pick adds at least 50. Work down from a winning bank
        // so every possible continuation has already been evaluated.
        bank[steps] = 1;
        for (int s = steps - 1; s >= 0; s--) {
            bank[s] = Math.pow(s / (double)steps, exponent);
            for (int n = 1; n <= 6; n++) {
                double total = 0;
                for (Outcome outcome : ROLLS.get(n - 1)) {
                    double best = 0;
                    for (int used = 1; used <= n; used++) {
                        int score = outcome.scores[used];
                        if (score > 0) best = Math.max(best, value(s * UNIT + score, n - used));
                    }
                    total += best * outcome.weight;
                }
                roll[s][n] = total / Math.pow(6, n);
            }
        }
    }

    private double value(int points, int left) {
        if (points >= goal) return 1;
        int s = points / UNIT;
        return Math.max(bank[s], roll[s][left == 0 ? 6 : left]);
    }

    int choose(int[] dice, int turn) {
        int best = 0, high = 0;
        double value = 0;
        for (int mask = 1; mask < 1 << dice.length; mask++) {
            int score = FarkleRules.score(FarkleRules.pick(dice, mask));
            if (score == 0) continue;
            double v = value(turn + score, dice.length - Integer.bitCount(mask));
            if (v > value || v == value && score > high) {
                value = v;
                high = score;
                best = mask;
            }
        }
        return best;
    }

    boolean bank(int points, int left) {
        return points >= goal || bank[points / UNIT] >= roll[points / UNIT][left];
    }
}
