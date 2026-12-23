package dev.farkle.client;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;

/**
 * The measures of the playing field. Whatever happens on it is told in the table space of the one who does it: in blocks
 * from the middle of its surface, x to their right, y up and z towards them.
 */
final class Board {
    /** The edge of a die. */
    static final float DIE = .106f;
    /** From the middle to the rails: inside the 28-unit board, each of them takes 1.5 model units. */
    static final double FIELD_EDGE = (14 - 1.5) / 16;
    /** Where dice that have been set aside lie. */
    static final double KEPT_ROW = FIELD_EDGE - .07;
    /** Puts face n (index n-1) on top of a die, whose own faces are +Y=1, +Z=2, +X=3, -X=4, -Z=5, -Y=6. */
    static final Quaternionf[] FACE_UP = {
            new Quaternionf(),
            new Quaternionf().rotationX(-Mth.HALF_PI),
            new Quaternionf().rotationZ(Mth.HALF_PI),
            new Quaternionf().rotationZ(-Mth.HALF_PI),
            new Quaternionf().rotationX(Mth.HALF_PI),
            new Quaternionf().rotationX(Mth.PI),
    };

    private Board() {
    }
}
