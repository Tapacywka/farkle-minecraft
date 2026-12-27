package dev.farkle.client;

import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Where some part of a body is at certain moments, and smoothly everything between them. It never goes further than its keys,
 * and where two of them are the same it stands still. Times in seconds.
 */
final class Keys {
    /** A place that may depend on the rest of the body. */
    interface At {
        /** @param i 0 for the right limb, 1 for the left one */
        Vector3f of(SitDown.Body body, int i);

        /** The same on the other side of the seat. */
        default At mirrored() {
            return this;
        }
    }

    private record Key(float time, At at) {
    }

    private final List<Key> keys = new ArrayList<>();

    Keys to(float time, At at) {
        keys.add(new Key(time, at));
        return this;
    }

    /** It stays where it is until then. */
    Keys hold(float time) {
        return to(time, keys.getLast().at);
    }

    void clear() {
        keys.clear();
    }

    At first() {
        return keys.getFirst().at;
    }

    Keys mirrored() {
        Keys other = new Keys();
        for (Key key : keys) other.to(key.time, key.at.mirrored());
        return other;
    }

    /** All of these once more after what is here already, every time taken so many times. */
    Keys then(Keys next, float pace) {
        for (Key key : next.keys) to(key.time * pace, key.at);
        return this;
    }

    Vector3f at(float time, SitDown.Body body, int limb) {
        int last = keys.size() - 1;
        if (time >= keys.get(last).time) return keys.get(last).at.of(body, limb);
        if (time <= keys.getFirst().time) return keys.getFirst().at.of(body, limb);
        int i = 0;
        while (keys.get(i + 1).time < time) i++;
        Key a = keys.get(i), b = keys.get(i + 1);
        Vector3f from = a.at.of(body, limb);
        if (a.at.equals(b.at)) return from;
        Vector3f to = b.at.of(body, limb);
        float long1 = b.time - a.time, u = (time - a.time) / long1, u2 = u * u, u3 = u2 * u;
        return slope(i, body, limb).mul((u3 - 2 * u2 + u) * long1).fma(2 * u3 - 3 * u2 + 1, from).fma(3 * u2 - 2 * u3, to)
                .fma((u3 - u2) * long1, slope(i + 1, body, limb));
    }

    /** The same for the way an elbow points: it turns about its arm at an even pace. */
    Vector3f around(float time, Vector3f arm, SitDown.Body body, int limb) {
        int last = keys.size() - 1, i = 0;
        if (time <= keys.getFirst().time || time >= keys.get(last).time) return at(time, body, limb);
        while (keys.get(i + 1).time < time) i++;
        Key a = keys.get(i), b = keys.get(i + 1);
        Vector3f axis = new Vector3f(arm).normalize(), from = across(a.at.of(body, limb), axis);
        float angle = from.angleSigned(across(b.at.of(body, limb), axis), axis) * Ease.smooth(time, a.time, b.time);
        return from.rotateAxis(angle, axis.x, axis.y, axis.z);
    }

    private static Vector3f across(Vector3f way, Vector3f axis) {
        return way.fma(-way.dot(axis), axis).normalize();
    }

    /** A little of what comes before and after, because a body has weight. */
    Vector3f heavy(float time, float width, SitDown.Body body) {
        Vector3f sum = new Vector3f();
        for (int i = -3; i <= 3; i++) sum.fma(WEIGHTS[i + 3], at(time + i * width / 3, body, 0));
        return sum;
    }

    private static final float[] WEIGHTS = {1 / 36f, 4 / 36f, 8 / 36f, 10 / 36f, 8 / 36f, 4 / 36f, 1 / 36f};

    // The speed at a key: none where it stops or turns around.
    private Vector3f slope(int i, SitDown.Body body, int limb) {
        Vector3f slope = new Vector3f();
        if (i == 0 || i == keys.size() - 1) return slope;
        Key before = keys.get(i - 1), key = keys.get(i), after = keys.get(i + 1);
        if (before.at.equals(key.at) || key.at.equals(after.at)) return slope;
        Vector3f at = key.at.of(body, limb), in = new Vector3f(at).sub(before.at.of(body, limb)).div(key.time - before.time),
                out = after.at.of(body, limb).sub(at, new Vector3f()).div(after.time - key.time);
        for (int k = 0; k < 3; k++) {
            float a = in.get(k), b = out.get(k);
            slope.setComponent(k, a * b <= 0 ? 0 : 2 * a * b / (a + b));
        }
        return slope;
    }
}
