package dev.farkle.game;

import java.util.List;

/**
 * A match as one side sees it: that side is always player 0. This is what is saved with the table and sent
 * to a player who sits down. The match waits for a decision, or for the opening throw while move is 0.
 *
 * @param duel   two people play; otherwise the opponent is the bot
 * @param stakes what each side has put on the table
 * @param cups   the make of the cup each side plays with
 */
public record MatchState(MatchSettings settings, List<DieKind> kit, List<Integer> totals, List<Integer> dice,
                         int kept, int turnScore, long seed, int move,
                         boolean duel, List<DieKind> rivalKit, int current, List<Stake> stakes, List<PouchKind> cups) {
    /** Without stakes, and with ordinary cups. */
    public MatchState(MatchSettings settings, List<DieKind> kit, List<Integer> totals, List<Integer> dice, int kept,
            int turnScore, long seed, int move, boolean duel, List<DieKind> rivalKit, int current) {
        this(settings, kit, totals, dice, kept, turnScore, seed, move, duel, rivalKit, current, Stake.NOTHING,
                PouchKind.BOTH_PLAIN);
    }
}
