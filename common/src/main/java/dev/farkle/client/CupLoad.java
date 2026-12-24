package dev.farkle.client;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Motion in cup space. The hollow fits two dice across and three high. */
final class CupLoad {
    /** Half the width of the hollow, and the bottom of the cup below its middle. */
    static final float HOLLOW = CupThrow.CUP_H * 5 / 16, BOTTOM = CupThrow.CUP_H * (2 - 8) / 16;
    static final int HIDDEN_MS = 710; // mouth faces the board by this point
    private static final float SIZE = Board.DIE;
    private static final float FLOOR = BOTTOM + SIZE / 2 + .001f;
    private static final float TOP = .5f * CupThrow.CUP_H - SIZE / 2 - .001f;
    private static final float TRAVEL = HOLLOW - SIZE / 2 - .001f;
    private static final int STEP = 2;
    private static final float DT = STEP * .001f;
    private final Vector3f[][] samples;

    CupLoad(int count, boolean reloaded) {
        samples = new Vector3f[HIDDEN_MS / STEP + 1][count];
        Vector3f[] velocity = new Vector3f[count];
        for (int i = 0; i < count; i++) {
            samples[0][i] = rest(i, count);
            velocity[i] = new Vector3f();
        }
        Matrix4f current = pose(0, reloaded);
        Matrix4f previous = current;
        Quaternionf rotation = new Quaternionf();
        Vector3f impulse = new Vector3f(), point = new Vector3f();
        for (int frame = 1; frame < samples.length; frame++) {
            Matrix4f next = pose(frame * DT, reloaded);
            current.getNormalizedRotation(rotation);
            Vector3f[] pos = samples[frame];
            for (int i = 0; i < count; i++) {
                // Inertial acceleration at this layer includes the wrist's rotation.
                Vector3f p = samples[frame - 1][i];
                current.transformPosition(p, impulse).mul(2)
                        .sub(previous.transformPosition(p, point))
                        .sub(next.transformPosition(p, point)).div(DT).add(0, -9.81f * DT, 0);
                rotation.transformInverse(impulse);
                Vector3f v = velocity[i].add(impulse).mul(.974f);
                v.x = 0;
                pos[i] = new Vector3f(p).fma(DT, v);
            }
            // Project each column between the base and the retaining hand.
            for (int i = 0; i < count; i++) {
                float min = i < 2 ? FLOOR : pos[i - 2].y + SIZE;
                float max = TOP - ((count - i - 1) / 2) * SIZE;
                Vector3f p = pos[i], v = velocity[i];
                if (p.y < min) {
                    p.y = min;
                    float below = i < 2 ? 0 : velocity[i - 2].y;
                    v.y = below + Math.max(0, below - v.y) * .22f;
                } else if (p.y > max) {
                    p.y = max;
                    v.y *= -.23f;
                }
                if (Math.abs(p.z) > TRAVEL) {
                    p.z = Math.copySign(TRAVEL, p.z);
                    v.z *= -.26f;
                }
            }
            previous = current;
            current = next;
        }
    }

    static Vector3f rest(int i, int count) {
        float x = count == 1 ? 0 : (i % 2 == 0 ? .054f : -.054f);
        return new Vector3f(x, FLOOR + (i / 2) * SIZE, 0);
    }

    private static Matrix4f pose(float t, boolean reloaded) {
        return reloaded ? CupThrow.reloaded(t) : CupThrow.cup(t);
    }

    Vector3f position(int i, int ms) {
        int t = Math.clamp(ms, 0, HIDDEN_MS);
        int frame = Math.min(t / STEP, samples.length - 2);
        return new Vector3f(samples[frame][i]).lerp(samples[frame + 1][i], (t - frame * STEP) / (float) STEP);
    }
}
