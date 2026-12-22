package dev.farkle.client;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The viewer's own hands over the board. A click counts at once; the hand follows it without haste. */
final class PickingHands {
    /** They are quicker than those of others, whose owners nobody waits for. */
    static final float PACE = .64f;
    private final QuietHands hands = new QuietHands(home(true), home(false));
    private final Vector3f[] drawn = {new Vector3f(), new Vector3f()};
    private final long[] lastFrame = {-1, -1};

    /** Where they rest, on both sides of the picture. */
    static Vector3f home(boolean left) {
        return left ? new Vector3f(-.54f, .183f, .864f) : new Vector3f(.54f, .183f, .836f);
    }

    static float smooth(float t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** @return how long it takes until a hand is at the die */
    int touch(Vector3f at, float shift, long now) {
        return hands.touch(at, shift, PACE, now);
    }

    /** Carries a die to its row, over the others if need be. */
    void carry(Vector3f from, Vector3f to, boolean over, boolean useLeft, long now) {
        hands.carry(from, to, over, useLeft, PACE, now);
    }

    /** How far a hand still is from its place of rest, where the next movement expects it. */
    Vector3f away(boolean useLeft, long now) {
        return hands.point(useLeft, null, now).sub(home(useLeft));
    }

    /** The end of the wrist. A hand at rest moves a little towards the die that is looked at. */
    private Vector3f point(boolean useLeft, Vector3f hover, long now) {
        int i = useLeft ? 0 : 1;
        Vector3f tip = hands.point(useLeft, null, now);
        Vector3f lean = new Vector3f();
        if (hover != null && hover.x < 0 == useLeft && !hands.busy(useLeft, now)) {
            lean.set((hover.x - tip.x) * .18f, .042f, -.072f);
        }
        float dt = Math.clamp(now - lastFrame[i], 0L, 100L);
        lastFrame[i] = now;
        drawn[i].lerp(lean, 1 - (float) Math.exp(-dt / 130));
        float breath = (float) Math.sin(now * .0021 + (useLeft ? -.38 : .38));
        return tip.add(drawn[i]).add(0, breath * .005f, 0);
    }

    Matrix4f pose(boolean useLeft, Vector3f hover, float presence, long now) {
        int side = useLeft ? -1 : 1;
        Vector3f tip = point(useLeft, hover, now);
        // Opposing clicks can overlap. Keep the two sleeves on their own side of the gap.
        float gap = side * (tip.x - hands.point(!useLeft, null, now).x);
        if (gap < .245f) tip.x += side * (.245f - gap) / 2;
        Vector3f direction = new Vector3f(tip).sub(side * .78f, .55f, 1.62f).normalize();
        tip.z += .94f * (1 - smooth(presence));
        return CupThrow.reach(tip, direction, useLeft);
    }
}
