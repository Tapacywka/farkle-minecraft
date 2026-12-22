package dev.farkle.game;

import java.util.List;

/**
 * One thing that happened at the table and that a client cannot work out by itself. Everything else
 * (a bust passes the turn, a banked goal ends the match) follows from the rules.
 *
 * @param faces all six dice after a throw; empty when this step is the opponent's decision
 * @param seed  drives the visible tumble of a throw, never its result
 * @param mask  dice the opponent picked
 * @param bank  the opponent scores the pick and passes, otherwise it throws the rest
 */
public record TurnStep(List<Integer> faces, long seed, int mask, boolean bank) {

    static TurnStep thrown(int[] dice, long seed) {
        return new TurnStep(java.util.Arrays.stream(dice).boxed().toList(), seed, 0, false);
    }

    static TurnStep picked(int mask, boolean bank) {
        return new TurnStep(List.of(), 0, mask, bank);
    }

    public boolean isThrow() {
        return !faces.isEmpty();
    }
}
