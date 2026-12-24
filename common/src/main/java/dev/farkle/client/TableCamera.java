package dev.farkle.client;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** How the viewer sees the table: from their seat, and from above while they lean over the dice. */
public final class TableCamera {
    static final int LEAN_MS = 580;
    /** The view from above: how far down it looks, and the eye in table space. */
    static final float PICK_PITCH = 70;
    static final Vector3f PICK_EYE = new Vector3f(0, 1.535f, .717f);
    private static final int OPEN_MS = 600;
    /** The table is framed the same whatever the player's own setting. */
    private static final double FOV = 70;

    /** What somebody looks at and from where; angles in degrees. */
    public record View(Vec3 pos, float yaw, float pitch) {
    }

    private boolean open;
    private long openedAt, closedAt = Long.MIN_VALUE / 2;
    private boolean leaning;
    private long leanStart = Long.MIN_VALUE / 2;
    private float leanFrom;

    void open(long now) {
        open = true;
        openedAt = now;
    }

    void close(long now) {
        open = false;
        closedAt = now;
    }

    /** 0 = the player's own view, 1 = that at the table. */
    private float opened(long now) {
        return Ease.smooth(open ? (now - openedAt) / (float) OPEN_MS : 1 - (now - closedAt) / (float) TableKeys.EXIT_MS);
    }

    /** Back in the seat at once. */
    void sitUp() {
        leaning = false;
        leanStart = Long.MIN_VALUE / 2;
        leanFrom = 0;
    }

    void lean(boolean wanted, long now) {
        if (wanted == leaning) return;
        leanFrom = lean(now);
        leanStart = now;
        leaning = wanted;
    }

    /** How far they lean over the table, 0..1. */
    float lean(long now) {
        return Mth.lerp(Ease.soft(now - leanStart, 0, LEAN_MS), leanFrom, leaning ? 1f : 0f);
    }

    boolean leaning() {
        return leaning;
    }

    double zoom(double fov, long now) {
        return Mth.lerp(opened(now), fov, FOV);
    }

    /**
     * The view at the table blended with the player's own one, or null when the table is not in use.
     *
     * @param table the block of the table
     * @param yaw   the way its seat faces
     * @param press how far they bend forward with the cup, 0..1
     */
    @Nullable View view(TableSide seat, Vec3 table, float yaw, float press, View own, long now) {
        float open = opened(now), amount = lean(now);
        if (open <= 0) return null;
        // The eye moves and the pitch changes together.
        Vector3f eye = new Vector3f(CupThrow.SEAT).add(.018f * press, -.024f * press, -.07f * press).lerp(PICK_EYE, amount);
        float pitch = Mth.lerp(amount, CupThrow.SEAT_PITCH + 1.65f * press, PICK_PITCH);
        return new View(own.pos.lerp(table.add(seat.at(eye)), open), own.yaw + Mth.wrapDegrees(yaw - own.yaw) * open,
                Mth.lerp(open, own.pitch, pitch));
    }
}
