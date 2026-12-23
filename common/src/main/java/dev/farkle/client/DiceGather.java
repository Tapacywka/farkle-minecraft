package dev.farkle.client;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A single sweep, lift and pour before the next human throw. All times are in milliseconds. */
final class DiceGather {
    private static final Vector3f LOAD = new Vector3f(.36f, .246f, .64f);
    private static final Vector3f PALM = new Vector3f(.13f, .65f, .65f);
    private static final int FEED = 108;
    private static final int DROP = 206;
    /** The other hand has taken the cup by then. */
    final int retreat;
    /** The cup leaves its place: not before the last die has been taken out of its way. */
    final int leave;
    private final Vector3f[] sources;
    private final int[] order = new int[6];
    private final int[] contact = new int[6];
    final int count;
    final long start;
    final int pour, withdraw, duration;

    final boolean stowing;
    final int down;
    /** How much longer everything takes when another person does it. */
    static final float CALM = 1.4f, OWN = 1.18f;
    private final float pace;
    private final int round;

    DiceGather(long start, Vector3f[] sources) {
        this(start,sources,false);
    }

    DiceGather(long start, Vector3f[] sources, boolean stowing) {
        this(start,sources,stowing,1);
    }

    /** @param pace above 1 for a slower and rounder movement */
    DiceGather(long start, Vector3f[] sources, boolean stowing, float pace) {
        this.stowing = stowing;
        this.start = start;
        this.pace = pace;
        round = pace > 1 ? 88 : 42;
        retreat = pace > 1 ? 470 : 285;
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
        pour = Math.max(time + 270 + Math.round(130 * previous.distance(PALM)), pace > 1 ? retreat + 380 : 0);
        leave = Math.max(retreat, time + 60);
        withdraw = pour + (count - 1) * FEED + DROP;
        down = withdraw + FarkleSession.LEAN_MS;
        duration = down + (stowing ? 365 : 0);
    }

    int elapsed(long now) { return Math.round((now - start) / pace); }
    /** The time at which this moment of the movement is shown. */
    long at(int ms) { return start + Math.round(ms * pace); }
    int first() { return order[0]; }
    int landing(int i) { return pour + i * FEED + DROP; }
    int die(int i) { return order[i]; }
    int contact(int die) { return contact[die]; }
    boolean active(int ms) { return ms >= 0 && ms < duration; }

    private int index(int die) {
        for (int i = 0; i < count; i++) if (order[i] == die) return i;
        return -1;
    }

    boolean visible(int die, int ms) {
        return contact[die] != 0 && ms < landing(index(die));
    }

    /** Whether the hand has let this die go into the cup. */
    boolean released(int die, int ms) {
        return contact[die] != 0 && ms >= landing(index(die)) - DROP;
    }

    private static float progress(int ms, int a, int b) {
        return PickingHands.smooth((ms - a) / (float)(b - a));
    }

    // Blend nearby samples so a sweep across the row doesn't stop at each die.
    Vector3f palm(int ms) {
        int r = Math.min(round, Math.max(0, Math.min(ms, pour - ms)));
        Vector3f at = reach(ms);
        if (r > 0 && round < 50) at.mul(.5f).fma(.25f, reach(ms-r)).fma(.25f, reach(ms+r));
        else if (r > 0) at.mul(.3f).fma(.23f, reach(ms-r/2)).fma(.23f, reach(ms+r/2)).fma(.12f, reach(ms-r)).fma(.12f, reach(ms+r));
        float tip = progress(ms, pour, withdraw);
        return at.add(.053f * tip, .11f * tip * (1-tip), -.028f * tip);
    }

    /** How far another person's gathering hand has left its place on the table edge, 0..1. */
    float reaching(int ms) {
        float out = progress(ms, 0, Math.min(295, contact[order[0]]));
        return stowing ? out * (1 - progress(ms, withdraw, down)) : out;
    }

    /** That hand itself: it keeps to the dice, but pours them from no higher than a seated person can. */
    Vector3f fist(int ms) {
        Vector3f p = palm(Math.min(ms, withdraw));
        p.y = Math.min(.56f, p.y);
        return p;
    }

    private Vector3f reach(int ms) {
        Vector3f p = new Vector3f(-.54f, .183f, .864f);
        int last = 0;
        for (int i = 0; i < count; i++) {
            int die = order[i];
            Vector3f target = new Vector3f(sources[die]).add(-.082f, .162f, .024f);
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
        int handTime = Math.min(ms, release);
        float lift = progress(handTime, contact[order[count-1]], pour);
        // Curl the gathered dice back under the wrist, then fan them over the rim.
        int row = (i + 1) % 3 - 1;
        Vector3f offset = new Vector3f(.071f - .114f * (i / 3) - .04f * Math.abs(row),
                -.132f + .012f * row, .115f * row).rotateY(curl(handTime));
        Vector3f held = palm(handTime).add(offset).add(-.07f * (1-lift), 0, .068f * (1-lift));
        if (ms <= release) return new Vector3f(from).lerp(held, progress(ms, contact[die], contact[die] + 88));
        float u = Math.clamp((ms - release) / (float)DROP, 0, 1);
        // Clear the rim horizontally before accelerating down the inside wall.
        Vector3f target = CupLoad.rest(i, count).add(LOAD);
        float y = held.y + .20f * u * (1-u) + (target.y - held.y) * u * u;
        return held.lerp(target, PickingHands.smooth(u * 2.2f)).setComponent(1, y);
    }

    private float curl(int ms) {
        return -.31f + .62f * progress(ms, contact[order[count-1]], withdraw);
    }

    float yaw(int die, int ms, float initial) {
        float quarter = (float)Math.PI / 2;
        float aligned = Math.round(initial / quarter) * quarter;
        int release = landing(index(die)) - DROP;
        float turn = curl(ms) * (1 - progress(ms, release, release + 90));
        return initial + (aligned + turn - initial) * progress(ms, contact[die], contact[die] + 88);
    }

    Matrix4f cup(int ms) {
        return cup(ms, false);
    }

    Matrix4f cup(int ms, boolean outside) {
        // It gets under the hand just before the first die crosses the rim, so that no die is in its way.
        float lift = progress(ms, leave, pour + 70);
        float back = progress(ms, withdraw, down);
        Matrix4f end = stowing ? CupCycle.parked() : CupCycle.throwPose(0, true, outside);
        Vector3f at = new Vector3f(CupThrow.REST).lerp(LOAD, lift)
                .lerp(end.getTranslation(new Vector3f()), back);
        at.y += .26f * lift * (1-lift) + .38f * back * (1-back);
        return new Matrix4f().translate(at).rotate(new Quaternionf().slerp(
                end.getNormalizedRotation(new Quaternionf()), back));
    }

    Matrix4f arm(boolean left, int ms) {
        if (!left) {
            Matrix4f grip = CupThrow.holdingArm(cup(ms), 0);
            if (stowing && ms > down) return grip.translateLocal(0,.05f*progress(ms,down,duration),progress(ms,down,duration));
            if (ms >= retreat) return grip;
            Vector3f p = new Vector3f(.54f, .183f, .836f);
            Vector3f dir = new Vector3f(p).sub(.78f, .55f, 1.62f).normalize();
            float take = progress(ms, 0, retreat);
            p.lerp(grip.transformPosition(new Vector3f(-6/16f,.75f,0)),take);
            p.y += .3f*take*(1-take);
            dir.lerp(grip.transformDirection(new Vector3f(0,1,0)).normalize(),take).normalize();
            CupThrow.clearRim(cup(ms),dir,p);
            return CupThrow.reach(p,dir,false);
        }
        Vector3f p = palm(ms);
        Vector3f dir = new Vector3f(p).sub(-.78f, .55f, 1.62f).normalize();
        Matrix4f cup = cup(ms);
        if (stowing && ms > withdraw) {
            float u = progress(ms,withdraw,down);
            p.lerp(new Vector3f(-.51f,.20f,1.58f),u);
            dir.set(p).sub(-.78f,.55f,1.62f).normalize();
        } else if (ms > withdraw) {
            Matrix4f end = CupThrow.supportingArm(cup, 0);
            float u = progress(ms, withdraw, withdraw + 325);
            p.lerp(end.transformPosition(new Vector3f(6/16f, .75f, 0)), u)
                    .add(-.24f * u * (1-u), 0, 0);
            dir.lerp(end.transformDirection(new Vector3f(0, 1, 0)).normalize(), u).normalize();
        }
        if (cup != null && ms < withdraw + 325) CupThrow.clearRim(cup, dir, p);
        return CupThrow.reach(p, dir, true);
    }
}
