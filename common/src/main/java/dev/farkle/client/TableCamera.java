package dev.farkle.client;

import dev.farkle.FarkleConfig;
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
    private static final int OPEN_MS = 950;
    /** How deep the eyes go with every step to the seat, and when they get up onto it. */
    private static final float STEP = .03f, DIP = .045f;
    /** The table is framed the same whatever the player's own setting. */
    private static final double FOV = 70;

    /** What somebody looks at and from where; angles in degrees. */
    public record View(Vec3 pos, float yaw, float pitch) {
    }

    private final Glide opened = new Glide(0), lean = new Glide(0), walks = new Glide(0);

    void open(long now) {
        opened.go(1, OPEN_MS, now);
        walks.go(1, 1, now);
    }

    void close(long now) {
        opened.go(0, TableKeys.EXIT_MS, now);
        walks.go(0, 150, now);
    }

    /** 0 = the player's own view, 1 = that at the table. */
    float opened(long now) {
        return opened.at(now);
    }

    void lean(boolean wanted, long now) {
        lean.go(wanted ? 1 : 0, LEAN_MS, now);
    }

    /** How far they lean over the table, 0..1. */
    float lean(long now) {
        return lean.at(now);
    }

    boolean leaning() {
        return lean.end() > 0;
    }

    double zoom(double fov, long now) {
        return Mth.lerp(opened(now), fov, FOV);
    }

    /** Where the viewer's hands have to be to be seen by them. */
    OwnGesture.Eyes eyes(long now) {
        float amount = lean(now);
        return new OwnGesture.Eyes(new Vector3f(CupThrow.SEAT).lerp(PICK_EYE, amount),
                Mth.lerp(amount, CupThrow.SEAT_PITCH, PICK_PITCH) * Mth.DEG_TO_RAD);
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
        Vec3 there = table.add(seat.at(eye));
        float down = FarkleConfig.get().sway ? walks.at(now) * steps(open, (float) own.pos.distanceTo(there)) : 0;
        return new View(own.pos.lerp(there, open).subtract(0, down, 0), own.yaw + Mth.wrapDegrees(yaw - own.yaw) * open,
                Mth.lerp(open, own.pitch, pitch));
    }

    /** Nobody glides to a table: two steps, and then up onto the seat. How far the eyes are below the straight way. */
    static float steps(float open, float far) {
        float walk = Math.clamp(open / .6f, 0, 1), sit = Math.clamp((open - .6f) / .4f, 0, 1);
        return STEP * Math.min(1, far) * Mth.square(Mth.sin(walk * Mth.TWO_PI)) + DIP * Mth.square(Mth.sin(sit * Mth.PI));
    }
}
