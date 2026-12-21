package dev.farkle.game;

import java.util.Arrays;
import java.util.Random;

/** One game of Farkle: player 0 is the human, player 1 the bot. Pure logic, no Minecraft classes. */
public final class FarkleGame {

    public enum Phase { START, CHOOSING, FARKLE, OVER }

    public static final int HUMAN = 0;
    public static final int BOT = 1;

    public final int[] totals = new int[2];
    public final int[] dice = new int[6];
    /** Set aside earlier this turn. */
    public final boolean[] kept = new boolean[6];
    /** Picked from the latest roll, not yet set aside. */
    public final boolean[] selected = new boolean[6];
    public int current = HUMAN;
    public int turnScore;
    public int winner = -1;
    public boolean hotDice;
    public Phase phase = Phase.START;

    private final Random random;

    public FarkleGame(Random random) {
        this.random = random;
    }

    public int selectionScore() {
        int mask = 0;
        for (int i = 0; i < 6; i++) {
            if (selected[i]) {
                mask |= 1 << i;
            }
        }
        return FarkleRules.score(FarkleRules.pick(dice, mask));
    }

    public boolean canRoll() {
        return phase == Phase.START || phase == Phase.CHOOSING && selectionScore() > 0;
    }

    /** Score the selection and pass the turn, or with nothing selected just pass, keeping what was set aside. */
    public boolean canBank() {
        return phase == Phase.CHOOSING && (nothingSelected() || selectionScore() > 0);
    }

    public boolean nothingSelected() {
        return countSelected() == 0;
    }

    public void toggle(int die) {
        if (phase == Phase.CHOOSING && !kept[die]) {
            selected[die] = !selected[die];
        }
    }

    /**
     * Sets the selected dice aside without throwing yet, so the table can be cleared before the throw;
     * the next {@link #roll()} then throws the rest. Returns false if the selection does not score.
     */
    public boolean setAside() {
        if (phase != Phase.CHOOSING || selectionScore() == 0) {
            return false;
        }
        keepSelection();
        phase = Phase.START; // ready to throw the free dice; the turn score is kept
        return true;
    }

    /** Sets the selection aside (if any) and rolls every die that is not kept. */
    public void roll() {
        if (!canRoll()) {
            return;
        }
        if (phase == Phase.CHOOSING) {
            keepSelection();
        }
        for (int i = 0; i < 6; i++) {
            if (!kept[i]) {
                dice[i] = 1 + random.nextInt(6);
            }
        }
        phase = FarkleRules.hasScoring(FarkleRules.pick(dice, freeMask())) ? Phase.CHOOSING : Phase.FARKLE;
        if (phase == Phase.FARKLE) {
            turnScore = 0;
        }
    }

    public void bank() {
        if (!canBank()) {
            return;
        }
        keepSelection();
        totals[current] += turnScore;
        turnScore = 0;
        if (totals[current] >= FarkleRules.TARGET) {
            winner = current;
            phase = Phase.OVER;
        } else {
            nextTurn();
        }
    }

    /** The human leaves the table: the game is lost. */
    public void giveUp() {
        if (phase == Phase.OVER) {
            return;
        }
        Arrays.fill(selected, false);
        turnScore = 0;
        winner = BOT;
        phase = Phase.OVER;
    }

    /** Ends the turn after a farkle. */
    public void pass() {
        if (phase == Phase.FARKLE) {
            nextTurn();
        }
    }

    /** Dice still in play: not kept. */
    public int freeMask() {
        int mask = 0;
        for (int i = 0; i < 6; i++) {
            if (!kept[i]) {
                mask |= 1 << i;
            }
        }
        return mask;
    }

    public void botChoose() {
        int free = freeMask();
        int best = FarkleRules.bestSelection(FarkleRules.pick(dice, free));
        Arrays.fill(selected, false);
        for (int i = 0, n = 0; i < 6; i++) {
            if ((free >> i & 1) != 0 && (best >> n++ & 1) != 0) {
                selected[i] = true;
            }
        }
    }

    /** Bot policy: bank to win, otherwise bank once the turn is worth the risk of the dice left. */
    public boolean botWantsToBank() {
        int turn = turnScore + selectionScore();
        int left = Integer.bitCount(freeMask()) - countSelected();
        if (left == 0) {
            left = 6; // hot dice
        }
        return totals[current] + turn >= FarkleRules.TARGET || turn >= (left >= 4 ? 1000 : left == 3 ? 500 : 300);
    }

    private int countSelected() {
        int n = 0;
        for (boolean s : selected) {
            n += s ? 1 : 0;
        }
        return n;
    }

    private void keepSelection() {
        turnScore += selectionScore();
        for (int i = 0; i < 6; i++) {
            kept[i] |= selected[i];
            selected[i] = false;
        }
        hotDice = freeMask() == 0;
        if (hotDice) {
            Arrays.fill(kept, false);
        }
    }

    private void nextTurn() {
        current ^= 1;
        turnScore = 0;
        hotDice = false;
        Arrays.fill(kept, false);
        Arrays.fill(selected, false);
        phase = Phase.START;
    }
}
