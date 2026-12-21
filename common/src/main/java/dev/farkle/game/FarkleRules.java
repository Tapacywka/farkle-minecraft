package dev.farkle.game;

/** Scoring: 1 = 100, 5 = 50, three of a kind = face x 100 (ones 1000), each extra die doubles; 1-5 = 500, 2-6 = 750, 1-6 = 1500. */
public final class FarkleRules {

    public static final int TARGET = 4000;

    private FarkleRules() {
    }

    /** Points for a selection in which every die must score, or 0 if any die does not. */
    public static int score(int[] faces) {
        int[] counts = new int[7];
        for (int face : faces) {
            counts[face]++;
        }
        return Math.max(0, best(counts));
    }

    /** True if some dice in this roll score, i.e. the roll is not a farkle. */
    public static boolean hasScoring(int[] faces) {
        int[] counts = new int[7];
        for (int face : faces) {
            counts[face]++;
        }
        if (counts[1] > 0 || counts[5] > 0) {
            return true;
        }
        for (int face = 2; face <= 6; face++) {
            if (counts[face] >= 3) {
                return true;
            }
        }
        return false;
    }

    /** Bitmask of the highest-scoring selection (fewest dice on ties), 0 if nothing scores. */
    public static int bestSelection(int[] faces) {
        int bestMask = 0;
        int bestScore = 0;
        for (int mask = 1; mask < 1 << faces.length; mask++) {
            int points = score(pick(faces, mask));
            if (points > bestScore || points == bestScore && points > 0 && Integer.bitCount(mask) < Integer.bitCount(bestMask)) {
                bestScore = points;
                bestMask = mask;
            }
        }
        return bestMask;
    }

    public static int[] pick(int[] faces, int mask) {
        int[] picked = new int[Integer.bitCount(mask)];
        for (int i = 0, n = 0; i < faces.length; i++) {
            if ((mask >> i & 1) != 0) {
                picked[n++] = faces[i];
            }
        }
        return picked;
    }

    // Max points using all dice in counts, or -1 if impossible. At most 6 dice, so plain recursion is cheap.
    private static int best(int[] counts) {
        int dice = 0;
        for (int face = 1; face <= 6; face++) {
            dice += counts[face];
        }
        if (dice == 0) {
            return 0;
        }
        int best = -1;
        best = Math.max(best, straight(counts, 1, 6, 1500));
        best = Math.max(best, straight(counts, 1, 5, 500));
        best = Math.max(best, straight(counts, 2, 6, 750));
        for (int face = 1; face <= 6; face++) {
            for (int n = 3; n <= counts[face]; n++) {
                counts[face] -= n;
                int rest = best(counts);
                counts[face] += n;
                if (rest >= 0) {
                    best = Math.max(best, ((face == 1 ? 1000 : face * 100) << (n - 3)) + rest);
                }
            }
        }
        for (int face : new int[]{1, 5}) {
            if (counts[face] > 0) {
                counts[face]--;
                int rest = best(counts);
                counts[face]++;
                if (rest >= 0) {
                    best = Math.max(best, (face == 1 ? 100 : 50) + rest);
                }
            }
        }
        return best;
    }

    private static int straight(int[] counts, int from, int to, int points) {
        for (int face = from; face <= to; face++) {
            if (counts[face] == 0) {
                return -1;
            }
        }
        for (int face = from; face <= to; face++) {
            counts[face]--;
        }
        int rest = best(counts);
        for (int face = from; face <= to; face++) {
            counts[face]++;
        }
        return rest < 0 ? -1 : points + rest;
    }
}
