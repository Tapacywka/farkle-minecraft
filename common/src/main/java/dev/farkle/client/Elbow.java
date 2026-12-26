package dev.farkle.client;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Where the elbow of one arm points. It turns about the line from the shoulder to the hand; when that line moves the elbow
 * goes along with it, and every change of its own takes time. It never gets where no shoulder lets it go.
 */
final class Elbow {
    private static final int ROUND = 24;
    private static final float FIRM = 11, INCH = .035f;
    /** No elbow turns faster than this, in radians a second. */
    private static final float QUICK = 12;
    private final Vector3f way = new Vector3f(0, -1, 0), out = new Vector3f(0, 0, 1);
    private float spin;
    private boolean started;

    /** What can be said about a direction of the elbow. */
    interface Says {
        float of(Vector3f out);
    }

    /** The same for something that takes long: it may stop as soon as it comes to more than this. */
    interface Adds {
        float of(Vector3f out, float most);
    }

    /** The direction it has when nothing turns it while the arm gets this way. */
    private Vector3f carried(Vector3f to) {
        Vector3f now = new Vector3f(out).rotate(new Quaternionf().rotationTo(way, to));
        return now.fma(-now.dot(to), to).normalize();
    }

    private static Vector3f turned(Vector3f out, Vector3f way, float angle) {
        return new Vector3f(out).rotateAxis(angle, way.x, way.y, way.z);
    }

    /** Where it would point then. */
    Vector3f turned(Vector3f to, float angle) {
        return turned(carried(to), to, angle);
    }

    /**
     * How far it is best turned from where it is for an arm that goes this way.
     *
     * @param pain   what speaks against a direction, never below 0
     * @param beyond how far the shoulder would have to be turned too far for it
     */
    float best(Vector3f to, Adds pain, Says beyond) {
        Vector3f now = carried(to);
        float[] wrong = new float[ROUND];
        float step = 2 * (float) Math.PI / ROUND, best = 0, least = Float.POSITIVE_INFINITY;
        for (int i = 0; i < ROUND; i++) {
            float angle = i <= ROUND / 2 ? i * step : (i - ROUND) * step;
            Vector3f at = turned(now, to, angle);
            wrong[i] = beyond.of(at);
            float cost = .1f * angle * angle + 300 * wrong[i] * wrong[i];
            if (cost < least) cost += pain.of(at, least - cost);
            if (cost < least) {
                least = cost;
                best = angle;
            }
        }
        for (float fine = step / 2; fine > .04f; fine /= 2) {
            float middle = best;
            for (int side = -1; side <= 1; side += 2) {
                float angle = middle + side * fine;
                Vector3f at = turned(now, to, angle);
                float far = beyond.of(at), cost = .1f * angle * angle + 300 * far * far;
                if (cost < least) cost += pain.of(at, least - cost);
                if (cost < least) {
                    least = cost;
                    best = angle;
                }
            }
        }
        // The other way around when this one leads through what the shoulder cannot do.
        float other = best > 0 ? best - 2 * (float) Math.PI : best + 2 * (float) Math.PI;
        return Math.abs(best) > .5f && worst(wrong, step, best) > worst(wrong, step, other) + .3f ? other : best;
    }

    private static float worst(float[] wrong, float step, float angle) {
        float most = 0;
        int steps = (int) (Math.abs(angle) / step), side = angle > 0 ? 1 : -1;
        for (int i = 0; i <= steps; i++) most = Math.max(most, wrong[Math.floorMod(side * i, ROUND)]);
        return most;
    }

    /**
     * Goes along with the arm and a part of the way it still has to turn.
     *
     * @param to     from the shoulder to the hand now, a unit vector
     * @param angle  see best
     * @param beyond see best
     */
    Vector3f step(Vector3f to, float angle, float seconds, Says beyond) {
        Vector3f now = carried(to);
        if (!started || seconds > .35f) {
            spin = 0;
            now = turned(now, to, angle);
            started = true;
        } else {
            spin = (spin + seconds * FIRM * FIRM * angle) / (1 + 2 * FIRM * seconds);
            now = turned(now, to, spin * seconds);
        }
        now = allowed(now, to, beyond, started && seconds <= .35f ? QUICK * seconds : (float) Math.PI);
        way.set(to);
        out.set(now);
        return now;
    }

    // The nearest direction that a shoulder allows, or a part of the way there.
    private static Vector3f allowed(Vector3f now, Vector3f to, Says beyond, float most) {
        if (beyond.of(now) <= 0) return now;
        for (float off = INCH; off < Math.PI; off += INCH) {
            for (int side = -1; side <= 1; side += 2) {
                float in = off;
                if (beyond.of(turned(now, to, side * in)) > 0) continue;
                // Exactly to the limit, not a step past it.
                float out = off - INCH;
                for (int i = 0; i < 6; i++) {
                    float middle = (in + out) / 2;
                    if (beyond.of(turned(now, to, side * middle)) > 0) out = middle;
                    else in = middle;
                }
                return turned(now, to, side * Math.min(in, most));
            }
        }
        return now;
    }
}
