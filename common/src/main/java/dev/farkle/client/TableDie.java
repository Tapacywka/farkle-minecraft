package dev.farkle.client;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** One of the six dice in play, as it moves over the board. Places are relative to the table's block. */
final class TableDie {
    /** Drawn at all; dice going back into the cup are taken off the table. */
    boolean onTable;
    /** Where it lies after the roll, where it leaves the cup, and where it is drawn, on its way to a target. */
    Vec3 rest = Vec3.ZERO, from = Vec3.ZERO, shown = Vec3.ZERO;
    float yaw;

    // How it rolls, and how one that is set aside gives way when it is hit.
    long rollStart = Long.MIN_VALUE / 2, lastFrame;
    int duration;
    DiceMotion.Track track;
    @Nullable DiceMotion.Recoil recoil;
    long recoilStart;

    // Set aside: a fixed place in its player's row, reached with a short hop.
    int slot = -1;
    long moveStart;
    Vec3 moveFrom = Vec3.ZERO;
    float yawFrom;
    /** Carried over other dice on the way to the row. */
    boolean over;
    /** From its new place back to the one where it was in the way of the row. */
    @Nullable Vector3f nudge;
    long nudgeStart;

    // Picked: a hand draws it a little towards its owner.
    float slide, slideFrom, slideTo;
    long contactAt;
    int slideTime = 1;

    /** Where the mouse finds it, now and where it lay before it was picked. */
    final ScreenSpot spot = new ScreenSpot(), restSpot = new ScreenSpot();

    void takeOff() {
        onTable = false;
        slot = -1;
        nudge = null;
    }

    /** The turn it had on the way to its row, rounded to a side of the table. */
    float aligned() {
        return Math.round(yawFrom / Mth.HALF_PI) * Mth.HALF_PI;
    }
}
