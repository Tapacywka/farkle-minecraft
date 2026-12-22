package dev.farkle.game;

import java.util.List;

/** A match waiting for the player's decision: what is saved with the table and sent to a returning player. */
public record MatchState(MatchSettings settings, List<DieKind> kit, List<Integer> totals, List<Integer> dice,
                         int kept, int turnScore, long seed, int move) {
}
