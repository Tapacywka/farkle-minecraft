package dev.farkle.client;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Two independent gestures in board coordinates. A click never waits for a wrist to return. */
final class PickingHands {
    static final int CONTACT = 175;
    static final int SLIDE = 120;
    static final int GATHER = 650;
    private final Hand left = new Hand(-1);
    private final Hand right = new Hand(1);

    static float smooth(float t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private Hand nearest(float x, long now) {
        if (Math.abs(x) < 0.12f && left.busy(now) != right.busy(now)) {
            return left.busy(now) ? right : left;
        }
        return x < 0 ? left : right;
    }

    void touch(Vector3f at, float shift, long now) {
        nearest(at.x, now).begin(at, new Vector3f(at).add(0,0,shift), false, now);
    }

    void gather(Vector3f from, Vector3f to, boolean useLeft, long now) {
        (useLeft ? left : right).begin(from, to, true, now);
    }

    Matrix4f pose(boolean useLeft, Vector3f hover, float presence, long now) {
        Hand h = useLeft ? left : right;
        Vector3f aim = hover != null && nearest(hover.x, now) == h ? hover : null;
        Vector3f tip = h.position(aim, now);
        // Opposing clicks can overlap. Keep the two sleeves on their own side of the gap.
        Vector3f other = (useLeft ? right : left).sample(now);
        float gap = h.side * (tip.x - other.x);
        if (gap < 0.245f) tip.x += h.side * (0.245f - gap) / 2;
        Vector3f direction = new Vector3f(tip).sub(h.side * 0.78f, 0.55f, 1.62f).normalize();
        tip.z += 0.94f * (1 - smooth(presence));
        return CupThrow.reach(tip, direction, useLeft);
    }

    private static final class Hand {
        final int side;
        final Vector3f ready = new Vector3f();
        final Vector3f start = new Vector3f();
        final Vector3f contact = new Vector3f();
        final Vector3f release = new Vector3f();
        long lastFrame = -1;
        long began = Long.MIN_VALUE / 2;
        boolean gathering;

        Hand(int side) {
            this.side = side;
            ready.set(rest(0));
        }

        Vector3f rest(long now) {
            float breath = (float) Math.sin(now * 0.0021 + side * 0.38);
            return new Vector3f(side * 0.54f, 0.183f + breath * 0.005f, 0.85f - side * 0.014f);
        }

        boolean busy(long now) {
            return now - began < (gathering ? GATHER : 450);
        }

        void begin(Vector3f from, Vector3f to, boolean gather, long now) {
            start.set(sample(now));
            gathering = gather;
            began = now;
            // Use the inside corner of the wrist to keep the top face readable.
            contact.set(from.x + side * 0.119f, 0.195f, from.z + 0.038f);
            release.set(to.x + side * 0.119f, 0.198f, to.z + 0.038f);
        }

        Vector3f position(Vector3f hover, long now) {
            Vector3f target = rest(now);
            if (hover != null) {
                target.x += (hover.x - target.x) * 0.18f;
                target.y += 0.042f;
                target.z -= 0.072f;
            }
            float dt = Math.clamp(now - lastFrame, 0L, 100L);
            ready.lerp(target, 1 - (float)Math.exp(-dt / 68));
            lastFrame = now;
            return sample(now);
        }

        Vector3f sample(long now) {
            float age = now - began;
            if (!busy(now)) return new Vector3f(ready);
            if (age < CONTACT) return arc(start, contact, age / CONTACT, 0.078f);
            int releaseAt = gathering ? GATHER - 160 : CONTACT + SLIDE;
            if (age < releaseAt) {
                return arc(contact, release, (age - CONTACT) / (releaseAt - CONTACT), gathering ? 0.052f : 0.012f);
            }
            return arc(release, ready, (age - releaseAt) / (gathering ? 160 : 155), 0.083f);
        }

        private Vector3f arc(Vector3f a, Vector3f b, float t, float height) {
            float u = smooth(t);
            return new Vector3f(a).lerp(b, u).add(0, 4 * u * (1 - u) * height, 0);
        }
    }
}
