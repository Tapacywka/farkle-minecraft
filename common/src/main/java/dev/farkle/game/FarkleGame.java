package dev.farkle.game;

import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** One game of Farkle between two sides, whoever plays them. Pure logic, no Minecraft classes. */
public final class FarkleGame {
    public enum Phase { START, CHOOSING, FARKLE, OVER }

    /** The side that has set up the match, and the one across: another person, somebody of this world or the bot. */
    public static final int HOST = 0, RIVAL = 1;
    public static final List<DieKind> ORDINARY = Collections.nCopies(6, DieKind.ORDINARY);

    public final MatchSettings settings;
    public final int[] totals = new int[2];
    public final int[] dice = new int[6];
    /** Set aside earlier this turn. */
    public final boolean[] kept = new boolean[6];
    /** Picked from the latest roll, not yet set aside. */
    public final boolean[] selected = new boolean[6];
    public int current = HOST;
    public int turnScore;
    public int winner = -1;
    public boolean hotDice;
    public Phase phase = Phase.START;
    private final Random random;
    private final DieKind[][] kits = new DieKind[2][6];
    /** Worked out for one turn, when it is needed. */
    private @Nullable BotStrategy strategy;

    public FarkleGame(Random random) {
        this(random, MatchSettings.DEFAULT);
    }

    public FarkleGame(Random random, MatchSettings settings) {
        this(random, settings, List.of());
    }

    public FarkleGame(Random random, MatchSettings settings, List<DieKind> own) {
        this(random, settings, own, ORDINARY);
    }

    public FarkleGame(Random random, MatchSettings settings, List<DieKind> own, List<DieKind> rival) {
        if (own.size() > 6 || rival.size() > 6) throw new IllegalArgumentException("Only six dice fit");
        for (DieKind[] kit : kits) Arrays.fill(kit, DieKind.ORDINARY);
        for (int i = 0; i < own.size(); i++) kits[HOST][i] = own.get(i);
        for (int i = 0; i < rival.size(); i++) kits[RIVAL][i] = rival.get(i);
        this.random = random;
        this.settings = settings;
    }

    /** Continues a stored match at the decision it waits for, or at its opening throw. */
    public static FarkleGame resume(Random random, MatchState state) {
        FarkleGame game = new FarkleGame(random, state.settings(), state.kit(), state.rivalKit());
        for (int i = 0; i < 2; i++) game.totals[i] = state.totals().get(i);
        for (int i = 0; i < 6; i++) {
            game.dice[i] = state.dice().get(i);
            game.kept[i] = (state.kept() >> i & 1) != 0;
        }
        game.turnScore = state.turnScore();
        game.current = state.current();
        game.phase = state.move() == 0 ? Phase.START : Phase.CHOOSING;
        return game;
    }

    /** What this die of the one on turn is. */
    public DieKind kind(int die) {
        return kind(current, die);
    }

    public DieKind kind(int side, int die) {
        return kits[side][die];
    }

    public int selectionScore() {
        return FarkleRules.score(FarkleRules.pick(dice, selectedMask()));
    }

    public int selectedMask() {
        int mask = 0;
        for (int i = 0; i < 6; i++) {
            if (selected[i]) mask |= 1 << i;
        }
        return mask;
    }

    public void select(int mask) {
        for (int i = 0; i < 6; i++) selected[i] = (mask >> i & 1) != 0;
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
        if (phase == Phase.CHOOSING && !kept[die]) selected[die] = !selected[die];
    }

    /**
     * Sets the selected dice aside without throwing yet; the next {@link #roll()} throws the rest. Returns false if the
     * selection does not score.
     */
    public boolean setAside() {
        if (phase != Phase.CHOOSING || selectionScore() == 0) return false;
        keepSelection();
        phase = Phase.START; // ready to throw the free dice; the turn score is kept
        return true;
    }

    /** Sets the selection aside (if any) and rolls every die that is not kept. */
    public void roll() {
        roll(null);
    }

    /** The same with a result decided elsewhere: clients show the faces the server threw. */
    public void roll(@Nullable List<Integer> faces) {
        if (!canRoll()) return;
        if (phase == Phase.CHOOSING) keepSelection();
        for (int i = 0; i < 6; i++) {
            if (!kept[i]) dice[i] = faces == null ? kind(i).roll(random) : faces.get(i);
        }
        phase = FarkleRules.hasScoring(FarkleRules.pick(dice, freeMask())) ? Phase.CHOOSING : Phase.FARKLE;
        if (phase == Phase.FARKLE) turnScore = 0;
    }

    public void bank() {
        if (!canBank()) return;
        keepSelection();
        totals[current] += turnScore;
        turnScore = 0;
        if (totals[current] >= settings.target()) {
            winner = current;
            phase = Phase.OVER;
        } else {
            nextTurn();
        }
    }

    /** No decision came in time: the points of this turn are lost, as after a farkle. */
    public void expire() {
        if (phase != Phase.CHOOSING) return;
        Arrays.fill(selected, false);
        turnScore = 0;
        phase = Phase.FARKLE;
    }

    /** The match ends early, whatever the score. */
    public void end(int winner) {
        if (phase == Phase.OVER) return;
        Arrays.fill(selected, false);
        turnScore = 0;
        this.winner = winner;
        phase = Phase.OVER;
    }

    /** Ends the turn after a farkle. */
    public void pass() {
        if (phase == Phase.FARKLE) nextTurn();
    }

    /** Dice still in play: not kept. */
    public int freeMask() {
        int mask = 0;
        for (int i = 0; i < 6; i++) {
            if (!kept[i]) mask |= 1 << i;
        }
        return mask;
    }

    public void botChoose() {
        int free = freeMask();
        int[] roll = FarkleRules.pick(dice, free);
        int best = settings.difficulty() == MatchSettings.Difficulty.HARD
                ? strategy().choose(roll, turnScore)
                : FarkleRules.bestSelection(roll);
        Arrays.fill(selected, false);
        for (int i = 0, n = 0; i < 6; i++) {
            if ((free >> i & 1) != 0 && (best >> n++ & 1) != 0) selected[i] = true;
        }
    }

    private int remaining() {
        return settings.target() - totals[current];
    }

    private BotStrategy strategy() {
        if (strategy == null) strategy = new BotStrategy(remaining(), settings.style());
        return strategy;
    }

    public boolean botWantsToBank() {
        int turn = turnScore + selectionScore();
        int left = Integer.bitCount(freeMask()) - countSelected();
        if (left == 0) {
            left = 6; // hot dice
        }
        if (turn >= remaining()) return true;
        if (settings.difficulty() == MatchSettings.Difficulty.HARD) return strategy().bank(turn, left);
        int threshold = settings.difficulty() == MatchSettings.Difficulty.EASY
                ? 150 : left >= 4 ? 1000 : left == 3 ? 500 : 300;
        return turn >= switch (settings.style()) {
            case CAUTIOUS -> threshold * 2 / 3;
            case BALANCED -> threshold;
            case BOLD -> threshold * 3 / 2;
        };
    }

    private int countSelected() {
        int n = 0;
        for (boolean s : selected) n += s ? 1 : 0;
        return n;
    }

    private void keepSelection() {
        turnScore += selectionScore();
        for (int i = 0; i < 6; i++) {
            kept[i] |= selected[i];
            selected[i] = false;
        }
        hotDice = freeMask() == 0;
        if (hotDice) Arrays.fill(kept, false);
    }

    private void nextTurn() {
        strategy = null;
        current ^= 1;
        turnScore = 0;
        hotDice = false;
        Arrays.fill(kept, false);
        Arrays.fill(selected, false);
        phase = Phase.START;
    }
}
