package dev.farkle.game;

import java.util.List;
import java.util.Objects;

/** Fixed for the duration of a match. */
public record MatchSettings(int target, Difficulty difficulty, Style style) {
    public enum Difficulty { EASY, NORMAL, HARD }
    public enum Style { CAUTIOUS, BALANCED, BOLD }

    public static final List<Integer> TARGETS = List.of(1000, 2000, FarkleRules.TARGET, 10000);
    public static final MatchSettings DEFAULT = new MatchSettings(FarkleRules.TARGET, Difficulty.NORMAL, Style.BALANCED);

    public MatchSettings {
        if (!TARGETS.contains(target)) throw new IllegalArgumentException("Invalid match target " + target);
        Objects.requireNonNull(difficulty);
        Objects.requireNonNull(style);
    }
}
