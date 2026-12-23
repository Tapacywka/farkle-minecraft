package dev.farkle.game;

import java.util.Arrays;
import java.util.Locale;
import java.util.Random;

/** The dice one can play with. Each has its own chances for the six faces. */
public enum DieKind {
    ORDINARY(1, 1, 1, 1, 1, 1),
    LUCKY(6, 1, 2, 3, 4, 6),
    WEIGHTED(10, 1, 1, 1, 1, 1),
    FAVOURABLE(6, 0, 1, 1, 6, 4),
    EVEN(2, 8, 2, 8, 2, 8),
    ODD(8, 2, 8, 2, 8, 2),
    PIE(6, 1, 3, 3, 0, 0);

    private final int[] weights;
    private final int total;

    DieKind(int... weights) {
        this.weights = weights;
        total = Arrays.stream(weights).sum();
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT) + "_die";
    }

    public int roll(Random random) {
        int ticket = random.nextInt(total);
        for (int i = 0; i < 6; i++) if ((ticket -= weights[i]) < 0) return i + 1;
        throw new AssertionError();
    }

    /** Display and roll from the same weights. Faces are numbered 1 through 6. */
    public int tenthsOfPercent(int face) {
        return Math.round(1000f * weights[face - 1] / total);
    }
}
