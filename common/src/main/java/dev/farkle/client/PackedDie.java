package dev.farkle.client;

import dev.farkle.game.DieKind;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.Arrays;
import java.util.List;

/** A die in a cup, as it was put there. */
record PackedDie(DieKind kind, Quaternionf rotation) {
    /** Dice that nobody has played with yet. */
    static PackedDie[] fresh(List<DieKind> kit) {
        PackedDie[] dice = new PackedDie[kit.size()];
        for (int i = 0; i < dice.length; i++) dice[i] = new PackedDie(kit.get(i), Board.FACE_UP[i]);
        return dice;
    }

    /** Whether these are the same dice in any order. */
    static boolean same(@Nullable PackedDie[] packed, List<DieKind> kit) {
        return packed != null && Arrays.stream(packed).map(PackedDie::kind).sorted().toList()
                .equals(kit.stream().sorted().toList());
    }
}
