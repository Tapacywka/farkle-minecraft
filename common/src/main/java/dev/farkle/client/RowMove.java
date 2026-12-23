package dev.farkle.client;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.List;

/** Carries picked dice to their player's row without passing them through the dice that stay. In table space. */
final class RowMove {
    /** Two dice whose middles are this far apart do not touch, however they are turned; most need less. */
    static final float ROOM = 1.4f * Board.DIE;
    private static final float PASS = 1.24f * Board.DIE;
    /** The arc over an empty board, and the one over other dice. */
    static final float LOW = .052f, HIGH = .175f;

    private RowMove() {
    }

    /** Whether a die on its way has to be lifted over another one. */
    static boolean blocked(Vector3f from, Vector3f to, Iterable<Vector3f> lying) {
        for (Vector3f other : lying) {
            for (int i = 0; i <= 50; i++) {
                float u = i / 50f;
                double x = from.x + (to.x - from.x) * u - other.x, z = from.z + (to.z - from.z) * u - other.z;
                if (x * x + z * z < PASS * PASS) return true;
            }
        }
        return false;
    }

    /** Height above the board after this part of the way. Over other dice it goes up at once and comes down at the end. */
    static float height(float u, boolean over) {
        float side = (2 * u - 1) * (2 * u - 1);
        return over ? HIGH * (1 - side * side * side * side) : LOW * (1 - side);
    }

    /** Where a die goes that lies on a place of the row: the nearest free spot, or null if it may stay. */
    static @Nullable Vector3f makeRoom(Vector3f die, List<Vector3f> row, List<Vector3f> lying) {
        if (free(die, row)) return null;
        for (int step = 1; step <= 20; step++) {
            for (int turn = 0; turn < 24; turn++) {
                double angle = turn * Math.PI / 12;
                Vector3f p = new Vector3f(die).add(step * .015f * (float) Math.cos(angle), 0,
                        step * .015f * (float) Math.sin(angle));
                float edge = DiceMotion.EDGE - .72f * Board.DIE;
                if (Math.abs(p.x) <= edge && Math.abs(p.z) <= edge && free(p, row) && free(p, lying)
                        && Math.hypot(p.x - CupThrow.REST.x, p.z - CupThrow.REST.z) >= DiceMotion.CUP_ROOM) return p;
            }
        }
        return null;
    }

    private static boolean free(Vector3f die, List<Vector3f> others) {
        for (Vector3f other : others) {
            if (Math.hypot(die.x - other.x, die.z - other.z) < ROOM) return false;
        }
        return true;
    }
}
