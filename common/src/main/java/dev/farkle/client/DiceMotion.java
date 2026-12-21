package dev.farkle.client;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Fixed-step table-space motion. Samples are computed once, never during rendering. */
final class DiceMotion {
    static final int STEP = 5; // milliseconds
    private static final float DT = STEP / 1000f;
    // Conservative horizontal envelopes for the bevelled corners during a tumble.
    static final float RADIUS = 0.090f;
    static final float LIMIT = (float)FarkleSession.FIELD_EDGE - RADIUS;
    private static final float GRAVITY = 10.5f;

    enum Contact { BOARD, DIE, RAIL }
    record Impact(int ms, Contact kind, float x, float z, float speed) {}
    final List<Impact> impacts = new ArrayList<>();
    final Track[] tracks = new Track[6];
    final int duration;
    final boolean fromCup;

    static final class Track {
        private final Vector3f[] points;
        private final Quaternionf[] turns;
        private float x, z, vx, vz, h, vy;

        Track(int steps) {
            points = new Vector3f[steps + 1];
            turns = new Quaternionf[steps + 1];
        }

        // y is the clearance of the lowest corner, not the height of the centre.
        Vector3f position(long ms) {
            int t = (int)Math.clamp(ms, 0, (points.length - 1) * STEP);
            int i = Math.min(t / STEP, points.length - 2);
            return new Vector3f(points[i]).lerp(points[i + 1], (t - i * STEP) / (float) STEP);
        }

        Quaternionf rotation(long ms) {
            int t = (int)Math.clamp(ms, 0, (turns.length - 1) * STEP);
            int i = Math.min(t / STEP, turns.length - 2);
            return new Quaternionf(turns[i]).slerp(turns[i + 1], (t - i * STEP) / (float) STEP);
        }

        // Integrate backwards from a flat face. Rolling axes follow the actual
        // travel, including reversals. The game supplies the face and final yaw.
        private void orient(float spin) {
            turns[turns.length - 1] = new Quaternionf();
            for (int i = turns.length - 2; i >= 0; i--) {
                Vector3f a = points[i], b = points[i + 1];
                float dx = b.x - a.x, dz = b.z - a.z;
                float distance = (float)Math.hypot(dx, dz);
                Quaternionf q = new Quaternionf();
                if (distance > 1e-6f) {
                    float angle = -distance * (a.y > 0 ? spin : 1f) / (FarkleSession.DIE * 0.62f);
                    q.rotationAxis(angle, dz / distance, 0, -dx / distance);
                }
                turns[i] = q.mul(turns[i + 1]).normalize();
            }
        }
    }

    DiceMotion(Random rng, int mask, boolean cup, List<Vector3f> obstacles) {
        fromCup = cup;
        duration = cup ? 450 : 900;
        int steps = duration / STEP;
        int count = Integer.bitCount(mask);
        float angle = rng.nextFloat() * (float)(2 * Math.PI);
        int index = 0;
        for (int i = 0; i < tracks.length; i++) {
            if ((mask & (1 << i)) == 0) continue;
            Track d = tracks[i] = new Track(steps);
            // Start in a compact cluster. For six dice the sixth fits in the middle.
            double a = angle + index * 2 * Math.PI / Math.min(5, count);
            float r = switch (count) {
                case 1 -> 0;
                case 2 -> .098f;
                case 3 -> .118f;
                case 4 -> .139f;
                default -> index == 5 ? 0 : .182f;
            };
            d.x = (cup ? CupThrow.SPILL.x : 0) + r * (float)Math.cos(a);
            d.z = (cup ? CupThrow.SPILL.z : -.35f) + r * (float)Math.sin(a);
            if (cup) {
                d.vx = rng.nextFloat() * 1.48f - .83f;
                d.vz = rng.nextFloat() * 1.22f - .75f;
                d.vy = .54f + .46f * rng.nextFloat();
            } else {
                d.h = .32f + .15f * rng.nextFloat();
                d.vx = (rng.nextFloat() - .5f) * 3.2f;
                d.vz = 1.10f + 1.8f * rng.nextFloat();
            }
            index++;
        }
        for (int step = 0; step <= steps; step++) {
            int ms = step * STEP;
            if (step > 0) for (Track d : tracks) {
                if (d != null) advance(d, ms, cup);
            }
            // Resolve chains (including a die squeezed between a neighbour and a rail).
            for (int pass = 0; pass < 64; pass++) {
                boolean moved = false;
                for (int i = 0; i < tracks.length; i++) {
                    Track d = tracks[i];
                    if (d == null) continue;
                    for (int j = 0; j < i; j++) {
                        Track other = tracks[j];
                        if (other != null)
                            moved |= collide(d, other, other.x, other.z, 2 * RADIUS, ms);
                    }
                    if (cup) moved |= collide(d, null, CupThrow.REST.x, CupThrow.REST.z, .225f, ms);
                    for (Vector3f p : obstacles)
                        moved |= collide(d, null, p.x, p.z, RADIUS + .076f, ms);
                }
                // Clamp after all pairs, including neighbours moved by later dice.
                for (Track d : tracks) if (d != null) moved |= rails(d, ms);
                if (!moved) break;
            }
            for (Track d : tracks) {
                if (d != null) d.points[step] = new Vector3f(d.x, d.h, d.z);
            }
        }
        for (Track d : tracks) if (d != null) d.orient(.72f + rng.nextFloat() * .30f);
    }

    private void advance(Track d, int ms, boolean cup) {
        d.x += d.vx * DT;
        d.z += d.vz * DT;
        if (d.h > 0 || d.vy > 0) {
            d.h += (d.vy - GRAVITY * DT * .5f) * DT;
            d.vy -= GRAVITY * DT;
            if (d.h <= 0) {
                d.h = 0;
                impact(ms, Contact.BOARD, d.x, d.z, -d.vy);
                d.vy *= -.38f;
                if (d.vy < .14f) d.vy = 0;
                d.vx *= .61f;
                d.vz *= .61f;
            }
        } else {
            float speed = (float)Math.hypot(d.vx, d.vz);
            float drag = (cup ? 2.8f : 4.5f) * DT;
            float scale = speed > drag ? 1 - drag / speed : 0;
            d.vx *= scale;
            d.vz *= scale;
        }
    }

    private boolean rails(Track d, int ms) {
        boolean x = Math.abs(d.x) > LIMIT, z = Math.abs(d.z) > LIMIT;
        if (!x && !z) return false;
        d.x = Math.clamp(d.x, -LIMIT, LIMIT);
        d.z = Math.clamp(d.z, -LIMIT, LIMIT);
        if (x && d.x * d.vx > 0) {
            impact(ms, Contact.RAIL, d.x, d.z, Math.abs(d.vx));
            d.vx *= -.52f;
        }
        if (z && d.z * d.vz > 0) {
            impact(ms, Contact.RAIL, d.x, d.z, Math.abs(d.vz));
            d.vz *= -.52f;
        }
        return true;
    }

    // Equal masses exchange normal momentum. A fixed obstacle takes no displacement.
    private boolean collide(Track a, Track b, float x, float z, float diameter, int ms) {
        float dx = a.x - x, dz = a.z - z;
        float sq = dx * dx + dz * dz;
        if (sq >= diameter * diameter) return false;
        float distance = (float)Math.sqrt(sq);
        float nx = distance > 0 ? dx / distance : 1;
        float nz = distance > 0 ? dz / distance : 0;
        float share = b == null ? 1 : .5f;
        float push = (diameter - distance + .00001f) * share;
        a.x += nx * push;
        a.z += nz * push;
        float speed = a.vx * nx + a.vz * nz;
        if (b != null) {
            b.x -= nx * push;
            b.z -= nz * push;
            speed -= b.vx * nx + b.vz * nz;
        }
        if (speed < 0) {
            float impulse = -1.48f * speed * share;
            a.vx += nx * impulse;
            a.vz += nz * impulse;
            if (b != null) {
                b.vx -= nx * impulse;
                b.vz -= nz * impulse;
            }
            impact(ms, Contact.DIE, a.x - nx * RADIUS, a.z - nz * RADIUS, -speed);
        }
        return true;
    }

    private void impact(int ms, Contact kind, float x, float z, float speed) {
        if (ms > 0 && speed > .18f) impacts.add(new Impact(ms, kind, x, z, speed));
    }
}
