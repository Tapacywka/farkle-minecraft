package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A place at the table: the middle of the board relative to the block, and the turn of its owner's table space. */
record TableSide(Vec3 middle, Quaternionf turn) {
    /** The place of somebody who looks this way from their seat. */
    static TableSide facing(Vec3 middle, Direction look) {
        return new TableSide(middle,
                new Quaternionf().rotationY(Mth.PI - (float) Mth.atan2(-look.getStepX(), look.getStepZ())));
    }

    /** A point of their table space, relative to the block. */
    Vec3 at(Vector3f p) {
        Vector3f w = turn.transform(new Vector3f(p));
        return middle.add(w.x, w.y, w.z);
    }

    /** The other way round. */
    Vector3f from(Vec3 p) {
        Vec3 v = p.subtract(middle);
        return turn.transformInverse(new Vector3f((float) v.x, (float) v.y, (float) v.z));
    }

    /** Turns the space of the block into theirs. */
    void enter(PoseStack pose) {
        pose.translate(middle.x, middle.y, middle.z);
        pose.last().rotate(turn);
    }

    float surface() {
        return (float) middle.y;
    }
}
