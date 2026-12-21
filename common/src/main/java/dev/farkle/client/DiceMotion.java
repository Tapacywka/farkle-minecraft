package dev.farkle.client;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Fixed-step table-space motion. Samples are computed once, never during rendering. */
final class DiceMotion {
    // Sample on the same integral millisecond clock as the renderer. Interpolating
    // coarser tracks across an edge contact can briefly put corners inside a face.
    private static final float DT = .001f;
    static final float EDGE = (float)FarkleSession.FIELD_EDGE;
    private final DieHull held = new DieHull();
    private final Vector3f contact = new Vector3f();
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
        private final DieHull hull = new DieHull();
        private final Quaternionf pose = new Quaternionf();
        private final Quaternionf flat = new Quaternionf();
        private float x, z, vx, vz, h, vy, spin;
        float yaw;

        Track(int steps) {
            points = new Vector3f[steps + 1];
            turns = new Quaternionf[steps + 1];
        }

        // y is the clearance of the lowest corner, not the height of the centre.
        Vector3f position(long ms) {
            return new Vector3f(points[Math.clamp(ms, 0, points.length - 1)]);
        }

        Quaternionf rotation(long ms) {
            return new Quaternionf(turns[Math.clamp(ms, 0, turns.length - 1)]);
        }

        // Follow velocity in board space. Near rest, tip onto the nearest
        // face. Relabelling the whole track by a symmetry of the cube does
        // not move any vertex, and lets the game choose the upward number.
        private void orient(int step, int settle) {
            if (step < settle) {
                float speed = (float)Math.hypot(vx, vz);
                if (step > 0 && speed > 1e-5f) {
                    float angle = speed * DT * (h > 0 ? spin : 1f) / (FarkleSession.DIE * .62f);
                    pose.premul(new Quaternionf().rotationAxis(angle, vz / speed, 0, -vx / speed)).normalize();
                }
            } else {
                if (step == settle) {
                    Vector3f up = pose.transformInverse(new Vector3f(0, 1, 0));
                    int axis = up.maxComponent();
                    Vector3f face = new Vector3f().setComponent(axis, Math.copySign(1f, up.get(axis)));
                    Quaternionf symmetry = new Quaternionf().rotationTo(new Vector3f(0, 1, 0), face);
                    for (int i = 0; i < step; i++) turns[i].mul(symmetry).normalize();
                    pose.mul(symmetry).normalize();
                    Vector3f normal = pose.transformPositiveY(new Vector3f());
                    Quaternionf level = new Quaternionf().rotationTo(normal, new Vector3f(0, 1, 0)).mul(pose);
                    Vector3f front = level.transformPositiveZ(new Vector3f());
                    yaw = (float)Math.atan2(front.x, front.z);
                    flat.rotationY(yaw);
                }
                int left = turns.length - step;
                if (left == 1) pose.set(flat);
                else pose.slerp(flat, 1 - (left - 1f) * (left - 1f) / (left * left)).normalize();
            }
            hull.set(pose);
            turns[step] = new Quaternionf(pose);
        }
    }

    DiceMotion(Random rng, int mask, boolean cup, List<Vector3f> obstacles) {
        fromCup = cup;
        duration = cup ? 450 : 900;
        int steps = duration;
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
        for (Track d : tracks) if (d != null) d.spin = .72f + rng.nextFloat() * .30f;
        for (Track d : tracks) if (d != null) d.pose.rotationY(rng.nextFloat() * (float)(2 * Math.PI));
        for (int step = 0; step <= steps; step++) {
            int ms = step;
            for (Track d : tracks) {
                if (d == null) continue;
                if (step > 0) advance(d, ms, cup);
                d.orient(step, steps - (cup ? 150 : 210));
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
                            moved |= collide(d, other, other.x, other.z, ms);
                    }
                    if (cup) moved |= avoidCup(d, ms);
                    for (Vector3f p : obstacles)
                        moved |= collide(d, null, p.x, p.z, ms);
                }
                // Clamp after all pairs, including neighbours moved by later dice.
                for (Track d : tracks) if (d != null) moved |= rails(d, ms);
                if (!moved) break;
            }
            for (Track d : tracks) {
                if (d != null) d.points[step] = new Vector3f(d.x, d.h, d.z);
            }
        }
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
        float limitX = EDGE - d.hull.width, limitZ = EDGE - d.hull.depth;
        boolean x = Math.abs(d.x) > limitX, z = Math.abs(d.z) > limitZ;
        if (!x && !z) return false;
        d.x = Math.clamp(d.x, -limitX, limitX);
        d.z = Math.clamp(d.z, -limitZ, limitZ);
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

    private boolean avoidCup(Track d, int ms) {
        float dx = d.x - CupThrow.REST.x, dz = d.z - CupThrow.REST.z;
        float distance = (float)Math.hypot(dx, dz);
        if (distance >= .225f) return false;
        return resolve(d, null, distance == 0 ? 1 : dx / distance,
                distance == 0 ? 0 : dz / distance, .225f - distance, ms);
    }

    private boolean collide(Track a, Track b, float x, float z, int ms) {
        DieHull other = b == null ? held : b.hull;
        float dy = a.h + a.hull.height - (b == null ? 0 : b.h) - other.height;
        if (!a.hull.contact(other, a.x - x, dy, a.z - z, contact)) return false;
        return resolve(a, b, contact.x, contact.z, contact.y, ms);
    }

    // Equal masses exchange normal momentum. A fixed obstacle takes no displacement.
    private boolean resolve(Track a, Track b, float nx, float nz, float overlap, int ms) {
        float share = b == null ? 1 : .5f;
        float push = (overlap + .00005f) * share;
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
            float reach = Math.abs(nx) * a.hull.width + Math.abs(nz) * a.hull.depth;
            impact(ms, Contact.DIE, a.x - nx * reach, a.z - nz * reach, -speed);
        }
        return true;
    }

    private void impact(int ms, Contact kind, float x, float z, float speed) {
        if (ms > 0 && speed > .18f) impacts.add(new Impact(ms, kind, x, z, speed));
    }
}
