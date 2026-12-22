package dev.farkle.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The server's side of a match against the bot. Between calls it always rests at a decision of the player
 * or at the end of the match: the bot's turns are played at once and clients animate the returned steps.
 */
public final class TableMatch {
    private final FarkleGame game;
    private final List<DieKind> kit;
    private long seed;
    private int move;

    public TableMatch(MatchSettings settings, List<DieKind> kit, Random random) {
        this.kit = List.copyOf(kit);
        game = new FarkleGame(random, settings, kit);
    }

    public TableMatch(MatchState state, Random random) {
        kit = state.kit();
        game = FarkleGame.resume(random, state);
        seed = state.seed();
        move = state.move();
    }

    public MatchState state() {
        return new MatchState(game.settings, kit, List.of(game.totals[0], game.totals[1]),
                java.util.Arrays.stream(game.dice).boxed().toList(), ~game.freeMask() & 63, game.turnScore, seed, move);
    }

    public boolean over() {
        return game.phase == FarkleGame.Phase.OVER;
    }

    /** Counts the player's decisions, so a late or repeated request is never applied to newer dice. */
    public int move() {
        return move;
    }

    public List<TurnStep> begin() {
        return advance();
    }

    /** Scores the picked dice and throws the rest, or banks. Returns null and changes nothing if the rules forbid it. */
    public List<TurnStep> play(int expectedMove, int mask, boolean bank) {
        if (expectedMove != move || game.phase != FarkleGame.Phase.CHOOSING || game.current != FarkleGame.HUMAN
                || (mask & ~game.freeMask()) != 0) {
            return null;
        }
        game.select(mask);
        if (bank ? !game.canBank() : !game.canRoll()) {
            game.select(0);
            return null;
        }
        if (bank) game.bank();
        else game.setAside();
        return advance();
    }

    private List<TurnStep> advance() {
        move++;
        List<TurnStep> steps = new ArrayList<>();
        while (true) {
            switch (game.phase) {
                case START -> {
                    game.roll();
                    seed = ThreadLocalRandom.current().nextLong(); // must not reveal the state of the dice generator
                    steps.add(TurnStep.thrown(game.dice, seed));
                }
                case FARKLE -> game.pass();
                case CHOOSING -> {
                    if (game.current == FarkleGame.HUMAN) return steps;
                    game.botChoose();
                    boolean bank = game.botWantsToBank();
                    steps.add(TurnStep.picked(game.selectedMask(), bank));
                    if (bank) game.bank();
                    else game.setAside();
                }
                case OVER -> {
                    return steps;
                }
            }
        }
    }
}
