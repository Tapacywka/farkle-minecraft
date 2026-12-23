package dev.farkle.game;

import java.util.Arrays;
import java.util.List;

/**
 * One thing that happened at the table and that a client cannot work out by itself. Everything else
 * (a bust passes the turn, a banked goal ends the match) follows from the rules.
 *
 * @param faces all six dice after a throw; empty when this step is the opponent's decision
 * @param seed  drives the visible tumble of a throw, never its result
 * @param mask  dice the opponent picked
 * @param bank  the opponent scores the pick and passes, otherwise it throws the rest
 * @param late  no decision came in time: the turn passes and its points are lost
 */
public record TurnStep(List<Integer> faces, long seed, int mask, boolean bank, boolean late) {
    public TurnStep(List<Integer> faces, long seed, int mask, boolean bank) {
        this(faces, seed, mask, bank, false);
    }

    static TurnStep thrown(int[] dice, long seed) {
        return new TurnStep(Arrays.stream(dice).boxed().toList(), seed, 0, false);
    }

    static TurnStep picked(int mask, boolean bank) {
        return new TurnStep(List.of(), 0, mask, bank);
    }

    static TurnStep timeUp() {
        return new TurnStep(List.of(), 0, 0, false, true);
    }

    public boolean isThrow() {
        return !faces.isEmpty();
    }
}
