package dev.farkle.client;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A single sweep, lift and pour before the next human throw. All times are in milliseconds. */
final class DiceGather {
    private static final Vector3f LOAD = new Vector3f(.36f, .246f, .64f);
    private static final Vector3f PALM = new Vector3f(.185f, .566f, .64f);
    private static final int FEED = 95;
    private static final int DROP = 168;
    private static final int RETREAT = 180;
    private final Vector3f[] sources;
    private final int[] order = new int[6];
    private final int[] contact = new int[6];
    private final int count;
    final long start;
    final int pour, withdraw, duration;

    DiceGather(long start, Vector3f[] sources) {
        this.start = start;
        this.sources = sources;
        // Begin at the left edge, then take the nearest remaining die.
        int n = 0, time = 0;
        Vector3f previous = new Vector3f(-.54f, .183f, .85f);
        while (true) {
            int next = -1;
            float best = Float.POSITIVE_INFINITY;
            for (int i = 0; i < sources.length; i++) {
                if (sources[i] == null || contact[i] != 0) continue;
                float cost = n == 0 ? sources[i].x : previous.distanceSquared(sources[i]);
                if (cost < best) {
                    best = cost;
                    next = i;
                }
            }
            if (next < 0) break;
            time += (n == 0 ? 190 : 72) + Math.round(158 * previous.distance(sources[next]));
            contact[next] = time;
            order[n++] = next;
            previous = sources[next];
        }
        count = n;
        pour = time + 230 + Math.round(130 * previous.distance(PALM));
        withdraw = pour + (count - 1) * FEED + DROP;
        duration = withdraw + FarkleSession.LEAN_MS;
    }

    int elapsed(long now) { return (int)(now - start); }
    int first() { return order[0]; }
    int firstLanding() { return pour + DROP; }
    int loaded(int ms, boolean upper) {
        if (ms < firstLanding()) return -1;
        if (!upper) return order[0];
        int i = Math.min(count - 1, (ms - firstLanding()) / FEED);
        // The next falling die occludes the previous top face at the rim.
        if (i == 0 || (i < count - 1 && ms >= firstLanding() + (i + 1) * FEED - 40)) return -1;
        return order[i];
    }
    int contact(int die) { return contact[die]; }
    boolean active(int ms) { return ms >= 0 && ms < duration; }

    private int index(int die) {
        for (int i = 0; i < count; i++) if (order[i] == die) return i;
        return -1;
    }

    boolean visible(int die, int ms) {
        return contact[die] != 0 && ms < pour + index(die) * FEED + DROP;
    }

    private static float progress(int ms, int a, int b) {
        return PickingHands.smooth((ms - a) / (float)(b - a));
    }

    private Vector3f palm(int ms) {
        Vector3f p = new Vector3f(-.54f, .183f, .864f);
        int last = 0;
        for (int i = 0; i < count; i++) {
            int die = order[i];
            Vector3f target = new Vector3f(sources[die]).add(-.072f, .156f, .024f);
            if (ms < contact[die]) {
                float u = progress(ms, last, contact[die]);
                return p.lerp(target, u).add(0, (i == 0 ? .31f : .07f) * u * (1-u), 0);
            }
            p = target;
            last = contact[die];
        }
        float u = progress(ms, last, pour);
        return p.lerp(PALM, u).add(0, .22f * u * (1-u), 0);
    }

    Vector3f position(int die, int ms) {
        int i = index(die);
        Vector3f from = sources[die];
        if (ms <= contact[die]) return new Vector3f(from);
        int release = pour + i * FEED;
        Vector3f held = palm(Math.min(ms, release)).add(.072f - .116f * (i / 3),
                -.136f, .116f * ((i + 1) % 3 - 1));
        if (ms <= release) return new Vector3f(from).lerp(held, progress(ms, contact[die], contact[die] + 88));
        float u = Math.clamp((ms - release) / (float)DROP, 0, 1);
        // Clear the rim horizontally before accelerating down the inside wall.
        float target = LOAD.y + CupThrow.loadHeight(i > 0, 0);
        float y = held.y + .195f * u * (1-u) + (target - held.y) * u * u;
        return held.lerp(LOAD, PickingHands.smooth(u * 2.45f)).setComponent(1, y);
    }

    float yaw(int die, int ms, float initial) {
        float quarter = (float)Math.PI / 2;
        float aligned = Math.round(initial / quarter) * quarter;
        return initial + (aligned - initial) * progress(ms, contact[die], contact[die] + 88);
    }

    Matrix4f cup(int ms) {
        if (ms < RETREAT) return null;
        float lift = progress(ms, RETREAT, pour - 40);
        float back = progress(ms, withdraw, duration);
        Matrix4f end = CupThrow.cup(0);
        Vector3f at = new Vector3f(.60f, .26f, 1.64f).lerp(LOAD, lift)
                .lerp(end.getTranslation(new Vector3f()), back);
        at.y += .31f * lift * (1-lift) + .38f * back * (1-back);
        return new Matrix4f().translate(at).rotate(new Quaternionf().slerp(
                end.getNormalizedRotation(new Quaternionf()), back));
    }

    Matrix4f arm(boolean left, int ms) {
        if (!left) {
            if (ms >= RETREAT) return CupThrow.holdingArm(cup(ms), 0);
            Vector3f p = new Vector3f(.54f, .183f, .836f);
            Vector3f dir = new Vector3f(p).sub(.78f, .55f, 1.62f).normalize();
            return CupThrow.reach(p.add(0, 0, progress(ms, 0, RETREAT)), dir, false);
        }
        Vector3f p = palm(ms);
        Vector3f dir = new Vector3f(p).sub(-.78f, .55f, 1.62f).normalize();
        if (ms > withdraw) {
            Matrix4f end = CupThrow.leftArm(0);
            float u = progress(ms, withdraw, duration);
            p.lerp(end.transformPosition(new Vector3f(6/16f, .75f, 0)), u);
            dir.lerp(end.transformDirection(new Vector3f(0, 1, 0)).normalize(), u).normalize();
        }
        return CupThrow.reach(p, dir, true);
    }
}
