package dev.farkle.table;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.farkle.DicePouch;
import dev.farkle.game.DieKind;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/**
 * A dice pouch that lies open at a table before a match, with six dice beside it.
 *
 * @param dice   what was in the pouch
 * @param row    for each of the six places the die of the pouch that lies there, or -1 for an ordinary one
 * @param held   the die its owner looks at: one of the pouch, or the size of the pouch plus a place in the row; or -1
 * @param yaw    how the held die has been turned
 * @param end    what became of the choice
 * @param opened the game time, which also tells one opening from the next
 */
public record Pouch(List<DieKind> dice, List<Integer> row, int held, float yaw, float pitch, End end, long opened) {
    public static final int ROW = 6;

    public enum End {
        /** Still being chosen from. */
        OPEN,
        /** All dice go back into the pouch. */
        CANCEL,
        /** The six dice go into the cup and are thrown at once. */
        THROW,
        /** The six dice go into the cup, which then waits for the opponent. */
        STOW
    }

    static final Codec<Pouch> CODEC = RecordCodecBuilder.create(i -> i.group(
            TableNet.byName(DieKind.class).listOf(1, DicePouch.CAPACITY).fieldOf("dice").forGetter(Pouch::dice),
            Codec.intRange(-1, DicePouch.CAPACITY - 1).listOf(ROW, ROW).fieldOf("row").forGetter(Pouch::row),
            Codec.INT.optionalFieldOf("held", -1).forGetter(Pouch::held),
            Codec.FLOAT.optionalFieldOf("yaw", 0f).forGetter(Pouch::yaw),
            Codec.FLOAT.optionalFieldOf("pitch", 0f).forGetter(Pouch::pitch),
            TableNet.byName(End.class).optionalFieldOf("end", End.OPEN).forGetter(Pouch::end),
            Codec.LONG.fieldOf("opened").forGetter(Pouch::opened)
    ).apply(i, Pouch::new));

    public static Pouch open(List<DieKind> dice, long time) {
        return new Pouch(List.copyOf(dice), List.of(-1, -1, -1, -1, -1, -1), -1, 0, 0, End.OPEN, time);
    }

    /** The place in the row of a die of the pouch, or -1 while it lies on the leather. */
    public int slot(int die) {
        return row.indexOf(die);
    }

    /** Takes a die for the match in place of an ordinary one, or gives it back. Without a free place nothing changes. */
    public Pouch swap(int die) {
        if (end != End.OPEN || held >= 0 || die < 0 || die >= dice.size()) return this;
        int slot = slot(die);
        boolean taking = slot < 0;
        if (taking) slot = slot(-1);
        if (slot < 0) return this;
        List<Integer> next = new ArrayList<>(row);
        next.set(slot, taking ? die : -1);
        return new Pouch(dice, List.copyOf(next), -1, 0, 0, end, opened);
    }

    public Pouch lift(int die) {
        return end != End.OPEN || held >= 0 || die < 0 || die >= dice.size() + ROW ? this
                : new Pouch(dice, row, die, 0, 0, end, opened);
    }

    public Pouch turn(float yaw, float pitch) {
        return held < 0 || !Float.isFinite(yaw) || !Float.isFinite(pitch) ? this
                : new Pouch(dice, row, held, yaw, pitch, end, opened);
    }

    public Pouch putBack() {
        return held < 0 ? this : new Pouch(dice, row, -1, 0, 0, end, opened);
    }

    public Pouch close(End how) {
        return end != End.OPEN ? this : new Pouch(dice, row, -1, 0, 0, how, opened);
    }

    public DieKind kind(int slot) {
        return row.get(slot) < 0 ? DieKind.ORDINARY : dice.get(row.get(slot));
    }

    public List<DieKind> kit() {
        return IntStream.range(0, ROW).mapToObj(this::kind).toList();
    }

    /** The number on top of the die in this place of the row. */
    public int face(int slot) {
        return row.get(slot) < 0 ? slot + 1 : 1 + row.get(slot) % 6;
    }
}
