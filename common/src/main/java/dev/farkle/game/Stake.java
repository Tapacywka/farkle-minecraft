package dev.farkle.game;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** What lies on the table for the winner: emeralds and special dice. Each side adds at most one die. */
public record Stake(int emeralds, List<DieKind> dice) {
    public static final Stake NONE = new Stake(0, List.of());
    /** Neither side has put anything on the table. */
    public static final List<Stake> NOTHING = List.of(NONE, NONE);
    /** The emeralds two people can play for. */
    public static final List<Integer> SUMS = List.of(0, 4, 8, 16, 32, 64);

    /** The emeralds somebody of this world plays for. The better they are, the more they dare. */
    public static List<Integer> sums(MatchSettings.Difficulty skill) {
        int most = switch (skill) {
            case EASY -> 4;
            case NORMAL -> 16;
            case HARD -> 32;
        };
        return IntStream.of(0, most / 8, most / 4, most / 2, most).distinct().boxed().toList();
    }

    public static Stake of(int emeralds, DieKind die) {
        return new Stake(emeralds, die == null ? List.of() : List.of(die));
    }

    public boolean isEmpty() {
        return emeralds == 0 && dice.isEmpty();
    }

    public Stake plus(Stake other) {
        List<DieKind> all = new ArrayList<>(dice);
        all.addAll(other.dice);
        return new Stake(emeralds + other.emeralds, List.copyOf(all));
    }

    /** Whether two people may play for this. */
    public boolean isAllowed() {
        return SUMS.contains(emeralds) && dice.size() <= 1 && !dice.contains(DieKind.ORDINARY);
    }

    /** Whether this answers what somebody else has offered: as many emeralds, and a die for a die. */
    public boolean answers(Stake offer) {
        return isAllowed() && emeralds == offer.emeralds && dice.size() == offer.dice.size();
    }
}
