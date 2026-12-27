package dev.farkle.game;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The server's side of a match. Between calls it always rests at a decision of a person or at the end of the
 * match: throws and the bot's turns are played at once and clients animate the returned steps.
 */
public final class TableMatch {
    /**
     * Between two people: how long one may think, and how long one who has left the table may take to come back. Somebody
     * of this world waits as long for the player they play with, but then only goes away.
     */
    public static final int DECISION_SECONDS = 20, RETURN_SECONDS = 60;
    private final FarkleGame game;
    private final List<List<DieKind>> kits;
    private final boolean duel;
    /** What each seat has put on the table. */
    private final List<Stake> stakes;
    /** The make of the cup of each seat. */
    private List<PouchKind> cups = PouchKind.BOTH_PLAIN;
    private long seed;
    private int move;

    private TableMatch(MatchSettings settings, List<DieKind> kit, List<DieKind> rivalKit, boolean duel, int starts,
            List<Stake> stakes, Random random) {
        kits = List.of(List.copyOf(kit), List.copyOf(rivalKit));
        this.duel = duel;
        this.stakes = stakes;
        game = new FarkleGame(random, settings, kit, rivalKit);
        game.current = starts;
    }

    public TableMatch(MatchState state, Random random) {
        kits = List.of(state.kit(), state.rivalKit());
        duel = state.duel();
        stakes = List.copyOf(state.stakes());
        cups = List.copyOf(state.cups());
        game = FarkleGame.resume(random, state);
        seed = state.seed();
        move = state.move();
    }

    /** Against the bot, whose dice are ordinary. */
    public TableMatch(MatchSettings settings, List<DieKind> kit, Random random) {
        this(settings, kit, FarkleGame.ORDINARY, false, FarkleGame.HOST, Stake.NOTHING, random);
    }

    /**
     * Against somebody of this world, with the skill and style of the settings. They put as much on the table as the
     * player. The first throw belongs to a random one.
     */
    public static TableMatch guest(MatchSettings settings, List<DieKind> kit, Stake stake, Random random) {
        return new TableMatch(settings, kit, FarkleGame.ORDINARY, false, random.nextInt(2), List.of(stake, stake), random);
    }

    /** Between two people; the first throw belongs to a random one. */
    public static TableMatch duel(MatchSettings settings, List<DieKind> first, List<DieKind> second, List<Stake> stakes,
            Random random) {
        return new TableMatch(settings, first, second, true, random.nextInt(2), stakes, random);
    }

    /** Each seat plays with a cup of this make from now on. */
    public TableMatch with(PouchKind first, PouchKind second) {
        cups = List.of(first, second);
        return this;
    }

    public MatchState state() {
        return state(0);
    }

    /** The match as seen from a seat: 0 for the player who set it up, 1 for the opponent. */
    public MatchState state(int seat) {
        return new MatchState(game.settings, kits.get(seat), List.of(game.totals[seat], game.totals[1 - seat]),
                Arrays.stream(game.dice).map(face -> Math.max(1, face)).boxed().toList(),
                ~game.freeMask() & 63, game.turnScore, seed, move, duel, kits.get(1 - seat), game.current ^ seat,
                List.of(stakes.get(seat), stakes.get(1 - seat)), List.of(cups.get(seat), cups.get(1 - seat)));
    }

    public boolean over() {
        return game.phase == FarkleGame.Phase.OVER;
    }

    /** The seat that has won, once the match is over. */
    public int winner() {
        return game.winner;
    }

    /** What this seat has put on the table. */
    public Stake stake(int seat) {
        return stakes.get(seat);
    }

    /** Everything that lies there. */
    public Stake pot() {
        return stakes.get(0).plus(stakes.get(1));
    }

    /** Counts the decisions. A request for an earlier one is refused. */
    public int move() {
        return move;
    }

    /** The seat whose decision is awaited. */
    public int turn() {
        return game.current;
    }

    public List<TurnStep> begin() {
        return advance();
    }

    public List<TurnStep> play(int expectedMove, int mask, boolean bank) {
        return play(0, expectedMove, mask, bank);
    }

    /** Scores the picked dice and throws the rest, or banks. Returns null and changes nothing if the rules forbid it. */
    public List<TurnStep> play(int seat, int expectedMove, int mask, boolean bank) {
        if (!considers(seat, expectedMove, mask)) return null;
        game.select(mask);
        if (bank ? !game.canBank() : !game.canRoll()) {
            game.select(0);
            return null;
        }
        if (bank) game.bank();
        else game.setAside();
        return advance();
    }

    /** The one on turn has not decided in time. Returns null and changes nothing if that is not so. */
    public List<TurnStep> expire(int seat, int expectedMove) {
        if (!duel || !considers(seat, expectedMove, 0)) return null;
        game.expire();
        List<TurnStep> steps = advance();
        steps.addFirst(TurnStep.timeUp());
        return steps;
    }

    /** Whether this side may be thinking about these dice right now. */
    public boolean considers(int seat, int expectedMove, int mask) {
        return expectedMove == move && game.phase == FarkleGame.Phase.CHOOSING && game.current == seat
                && (mask & ~game.freeMask()) == 0;
    }

    /** The same steps for the opponent of the one who decided and for onlookers, who have yet to see the decision. */
    public static List<TurnStep> seenByRival(int mask, boolean bank, List<TurnStep> steps) {
        List<TurnStep> all = new ArrayList<>();
        all.add(TurnStep.picked(mask, bank));
        all.addAll(steps);
        return all;
    }

    private List<TurnStep> advance() {
        move++;
        List<TurnStep> steps = new ArrayList<>();
        while (true) {
            switch (game.phase) {
                case START -> {
                    game.roll();
                    seed = ThreadLocalRandom.current().nextLong(); // apart from the dice generator
                    steps.add(TurnStep.thrown(game.dice, seed));
                }
                case FARKLE -> game.pass();
                case CHOOSING -> {
                    if (duel || game.current == FarkleGame.HOST) return steps;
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
