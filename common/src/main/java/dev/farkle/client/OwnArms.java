package dev.farkle.client;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The viewer's own arms at a table. Whatever they do next begins where they are: the difference fades out while the new
 * movement is under way already. They come into the picture from below and leave it the same way.
 */
final class OwnArms {
    private static final Vector3f BELOW = new Vector3f(0, -.16f, .86f);
    /** From here on towards the viewer a fist is out of the picture. */
    private static final float NEAR = 1.3f;
    private static final float FIRM = 12, STEP = .004f;
    /** No arm is quicker than this, in blocks a second: anything else is another movement that begins somewhere else. */
    private static final float QUICK = 11;
    /** After such a pause in milliseconds nobody remembers where they were. */
    private static final int PAUSE = 250;

    /** A fist and the end of its sleeve. */
    private static final class Arm {
        private final boolean left;
        private @Nullable Object work;
        /** Where the work wants them, how fast that goes, and what is left of the difference to where they were. */
        private Vector3f @Nullable [] aim;
        private final Vector3f[] pace = {new Vector3f(), new Vector3f()}, rest = {new Vector3f(), new Vector3f()},
                drift = {new Vector3f(), new Vector3f()};
        private long seen = Long.MIN_VALUE / 2;

        Arm(boolean left) {
            this.left = left;
        }

        private Vector3f[] ends(Matrix4f arm) {
            float x = (left ? 6 : -6) / 16f;
            return new Vector3f[]{arm.transformPosition(new Vector3f(x, .75f, 0)), arm.transformPosition(new Vector3f(x, 0, 0))};
        }

        @Nullable Matrix4f follow(@Nullable Matrix4f wanted, Object by, long now) {
            float seconds = (now - seen) / 1000f;
            if (now - seen > PAUSE) aim = null;
            seen = now;
            Object next = wanted == null ? null : by;
            Vector3f[] at = wanted == null ? aim : ends(wanted);
            if (at == null) return null;
            boolean other = next != work || aim != null && at[0].distance(aim[0]) > .02f + QUICK * seconds;
            for (int i = 0; i < 2; i++) {
                if (aim == null) {
                    rest[i].set(at[0].z > NEAR ? new Vector3f() : BELOW);
                    drift[i].zero();
                    pace[i].zero();
                } else if (other) {
                    rest[i].add(aim[i]).sub(at[i]);
                    drift[i].add(pace[i]);
                    pace[i].zero();
                } else if (seconds > 0) {
                    pace[i].set(at[i]).sub(aim[i]).div(seconds);
                }
                Vector3f goal = wanted == null ? BELOW : new Vector3f();
                for (float t = aim == null ? 0 : seconds; t > 0; t -= STEP) {
                    float dt = Math.min(STEP, t);
                    drift[i].fma(-dt * FIRM * FIRM, new Vector3f(rest[i]).sub(goal)).mul(1 / (1 + 2 * FIRM * dt));
                    rest[i].fma(dt, drift[i]);
                }
            }
            aim = at;
            work = next;
            if (wanted == null && rest[0].distance(BELOW) < .08f) {
                aim = null;
                return null;
            }
            if (wanted != null && rest[0].length() + rest[1].length() < 1e-3f) return wanted;
            Vector3f fist = new Vector3f(at[0]).add(rest[0]), sleeve = new Vector3f(at[1]).add(rest[1]);
            Vector3f way = fist.sub(sleeve, new Vector3f());
            float length = way.length() / CupThrow.ARM_LENGTH;
            return CupThrow.reach(fist, way.normalize(), left).translate(0, .75f, 0).scale(1, length, 1).translate(0, -.75f, 0);
        }
    }

    private final Arm left = new Arm(true), right = new Arm(false);

    /**
     * @param work   what moves the arms now
     * @param wanted the arm as that has it, in table space, or null while it is not needed
     * @return the arm as it is seen, or null
     */
    @Nullable Matrix4f follow(boolean useLeft, @Nullable Matrix4f wanted, Object work, long now) {
        return (useLeft ? left : right).follow(wanted, work, now);
    }
}
