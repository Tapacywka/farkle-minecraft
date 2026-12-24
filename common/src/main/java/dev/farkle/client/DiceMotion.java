package dev.farkle.client;

import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Fixed-step table-space motion. Samples are computed once, never during rendering. */
final class DiceMotion {
    // One sample a millisecond, the clock of the renderer.
    private static final float DT = .001f;
    static final float EDGE = (float) Board.FIELD_EDGE;
    /** The middle of no die comes closer than this to the side of a standing cup. */
    static final float CUP_ROOM = .085f;
    private final DieHull held = new DieHull();
    private final Vector3f contact = new Vector3f();
    private static final float GRAVITY = 10.5f;
    /** Dice without a cup fly in from beyond the edge of the board for this long before their tracks begin. */
    static final int TOSS_MS = 320;

    enum Contact { BOARD, DIE, RAIL }
    record Impact(int ms, Contact kind, float x, float z, float speed) {
    }

    final List<Impact> impacts = new ArrayList<>();
    final Track[] tracks = new Track[6];
    final Recoil[] row;
    final int duration;
    final float strength;
    /** The dice come out of a cup, not from the edge of the board. */
    private final boolean cup;

    // Kept dice can give a little under a strike, but never leave their slots.
    static final class Recoil {
        private final float homeX, homeZ;
        private final float[] dx, dz;
        private float x, z, vx, vz;

        Recoil(Vector3f home, int duration) {
            x = homeX = home.x;
            z = homeZ = home.z;
            dx = new float[duration + 1];
            dz = new float[duration + 1];
        }

        private void advance(int ms) {
            vx += (-540 * (x - homeX) - 31 * vx) * DT;
            vz += (-540 * (z - homeZ) - 31 * vz) * DT;
            float limit = .014f * Math.min(1, (dx.length - 1 - ms) / 80f);
            dx[ms] = Math.clamp(x - homeX + vx * DT, -limit, limit);
            dz[ms] = Math.clamp(z - homeZ + vz * DT, -limit, limit);
            x = homeX + dx[ms];
            z = homeZ + dz[ms];
        }

        Vector3f offset(long ms) {
            int i = Math.clamp(ms, 0, dx.length - 1);
            return new Vector3f(dx[i], 0, dz[i]);
        }
    }

    static final class Track {
        private static final int RETURN_MS = 82;
        private static final int REST_MS = 65;
        private static final int MAX_TIP_MS = 250;
        static final int SETTLE_MS = MAX_TIP_MS + RETURN_MS + REST_MS;
        private final Vector3f[] points;
        private final Quaternionf[] turns;
        private final DieHull hull = new DieHull();
        private final Quaternionf pose = new Quaternionf();
        private final Quaternionf flat = new Quaternionf();
        private final Vector3f rockAxis = new Vector3f();
        private int settle = -1, tipMs;
        private float rockAngle, angularX, angularZ;
        private float x, z, vx, vz, h, vy, spin;
        /** The speed one that is thrown without a cup begins with. */
        private @Nullable Vector3f toss;
        float yaw;

        Track(int steps) {
            points = new Vector3f[steps + 1];
            turns = new Quaternionf[steps + 1];
        }

        /** @return y is the clearance of the lowest corner, not the height of the centre */
        Vector3f position(long ms) {
            Vector3f first = points[0];
            if (ms >= 0 || toss == null) return new Vector3f(points[Math.clamp(ms, 0, points.length - 1)]);
            float u = Math.max(0, 1 + ms / (float) TOSS_MS), back = 1 - u, time = TOSS_MS * DT;
            Vector3f from = new Vector3f(.3f * first.x, .1f, 1.02f), speed = new Vector3f(first).sub(from).mul(1.3f / time);
            // It arrives with the speed the tumble begins with, at the top of its arc.
            Vector3f p = new Vector3f(from).mul(back * back * (1 + 2 * u)).fma(u * back * back * time, speed)
                    .fma(u * u * (3 - 2 * u), first).fma(-u * u * back * time, toss);
            return p.setComponent(1, first.y + (from.y - first.y) * back * back);
        }

        Quaternionf rotation(long ms) {
            Quaternionf first = turns[0];
            if (ms >= 0 || toss == null) return new Quaternionf(turns[Math.clamp(ms, 0, turns.length - 1)]);
            Quaternionf step = new Quaternionf(first).conjugate().premul(turns[1]);
            float sin = (float) Math.sqrt(step.x * step.x + step.y * step.y + step.z * step.z);
            if (sin < 1e-7f) return new Quaternionf(first);
            float angle = 2 * (float) Math.atan2(sin, step.w) * Math.max(ms, -TOSS_MS);
            return new Quaternionf().rotationAxis(angle, step.x / sin, step.y / sin, step.z / sin).mul(first);
        }

        // Follows the velocity in board space and tips onto the nearest face near rest. The whole track is relabelled by a
        // symmetry of the cube: the rolled number ends on top.
        private void orient(int step, int latest) {
            // Slow dice tip first.
            if (settle < 0 && (step >= latest || (step >= latest - 185 && h == 0
                    && angularX * angularX + angularZ * angularZ < 5f))) {
                settle = step;
            }
            if (settle < 0) {
                float rate = (h > 0 ? spin : 1f) / (Board.DIE * .62f);
                float coupling = step == 0 ? 1 : h > 0 ? .013f : .065f;
                angularX += (vz * rate - angularX) * coupling;
                angularZ += (-vx * rate - angularZ) * coupling;
                float speed = (float) Math.hypot(angularX, angularZ);
                if (step > 0 && speed > 1e-5f) {
                    pose.premul(new Quaternionf().rotationAxis(speed * DT, angularX / speed, 0, angularZ / speed)).normalize();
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
                    yaw = (float) Math.atan2(front.x, front.z);
                    flat.rotationY(yaw);
                    rockAxis.set(normal.z, 0, -normal.x);
                    rockAngle = (float) Math.acos(Math.clamp(normal.y, -1f, 1f));
                    // The further a die tips, the longer it takes.
                    tipMs = Math.min(MAX_TIP_MS, 120 + Math.round(130 * rockAngle));
                    if (rockAxis.lengthSquared() > 1e-10f) rockAxis.normalize();
                    else rockAxis.set(1, 0, 0);
                }
                int elapsed = step - settle;
                int back = elapsed - tipMs;
                if (back >= RETURN_MS + REST_MS) {
                    pose.set(flat);
                } else {
                    float tilt = back < 0 ? ease(1, -.092f, elapsed / (float) tipMs)
                            : back < RETURN_MS ? ease(-.092f, .016f, back / (float) RETURN_MS)
                            : ease(.016f, 0, (back - RETURN_MS) / (float) REST_MS);
                    pose.rotationAxis(rockAngle * tilt, rockAxis).mul(flat);
                    // The incoming spin runs out during the tip.
                    if (elapsed < 80) {
                        float remaining = 1 - elapsed / 80f;
                        float drift = elapsed * DT * remaining * remaining;
                        pose.premul(new Quaternionf().rotationXYZ(angularX * drift, 0, angularZ * drift));
                    }
                }
            }
            hull.set(pose);
            turns[step] = new Quaternionf(pose);
        }

        private static float ease(float from, float to, float t) {
            return from + (to - from) * t * t * (3 - 2 * t);
        }
    }

    DiceMotion(Random rng, int mask, boolean cup, List<Vector3f> obstacles) {
        this.cup = cup;
        duration = (cup ? 338 : 744) + Track.SETTLE_MS;
        row = obstacles.stream().map(p -> new Recoil(p, duration)).toArray(Recoil[]::new);
        int steps = duration;
        int count = Integer.bitCount(mask);
        float angle = rng.nextFloat() * (float) (2 * Math.PI);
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
            d.x = (cup ? CupThrow.SPILL.x : 0) + r * (float) Math.cos(a);
            d.z = (cup ? CupThrow.SPILL.z : .35f) + r * (float) Math.sin(a);
            if (cup) {
                d.vx = rng.nextFloat() * 1.48f - .83f;
                d.vz = rng.nextFloat() * 1.48f - .75f;
                d.vy = .54f + .46f * rng.nextFloat();
            } else {
                d.h = .32f + .15f * rng.nextFloat();
                d.vx = (rng.nextFloat() - .5f) * 3.2f;
                d.vz = -1.1f - 1.8f * rng.nextFloat();
            }
            index++;
        }
        for (Track d : tracks) if (d != null) d.spin = .72f + rng.nextFloat() * .3f;
        for (Track d : tracks) if (d != null) d.pose.rotationY(rng.nextFloat() * (float) (2 * Math.PI));
        strength = .84f + .32f * rng.nextFloat();
        for (Track d : tracks) if (d != null) {
            d.vx *= strength;
            d.vz *= strength;
            d.vy *= strength;
            d.h *= strength;
            if (!cup) d.toss = new Vector3f(d.vx, 0, d.vz);
        }
        for (int step = 0; step <= steps; step++) {
            int ms = step;
            for (Track d : tracks) {
                if (d == null) continue;
                if (step > 0) advance(d, ms);
                d.orient(step, steps - Track.SETTLE_MS);
            }
            for (Recoil r : row) r.advance(ms);
            // Resolve chains (including a die squeezed between a neighbour and a rail).
            for (int pass = 0; pass < 64; pass++) {
                boolean moved = false;
                for (int i = 0; i < tracks.length; i++) {
                    Track d = tracks[i];
                    if (d == null) continue;
                    for (int j = 0; j < i; j++) {
                        Track other = tracks[j];
                        if (other != null)
                            moved |= collide(d, other, null, ms);
                    }
                    moved |= avoidCup(d, ms);
                    for (Recoil r : row) moved |= collide(d, null, r, ms);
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

    private void advance(Track d, int ms) {
        d.x += d.vx * DT;
        d.z += d.vz * DT;
        if (d.h > 0 || d.vy > 0) {
            d.h += (d.vy - GRAVITY * DT * .5f) * DT;
            d.vy -= GRAVITY * DT;
            if (d.h <= 0) {
                d.h = 0;
                impact(ms, Contact.BOARD, d.x, d.z, -d.vy);
                d.vy *= -.38f;
                // No rebound that would last beyond the end of the track.
                if (d.vy < .14f || 2 * d.vy > GRAVITY * (duration - ms - 30) * DT) d.vy = 0;
                d.vx *= .61f;
                d.vz *= .61f;
            }
        } else {
            float speed = (float) Math.hypot(d.vx, d.vz);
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

    // The cup of the one who throws is back in its corner before the dice have settled.
    // The only cup on the board of the bot stands across from its edge.
    private boolean avoidCup(Track d, int ms) {
        int side = cup ? 1 : -1;
        Vector3f gap = fromCup(side * d.x, side * d.z);
        float distance = gap.length();
        if (distance >= CUP_ROOM || d.h >= CupThrow.CUP_H) return false;
        if (distance == 0) gap.set(-1, 0, 0);
        else gap.div(distance);
        contact.set(side * gap.x, CUP_ROOM - distance, side * gap.z);
        return resolve(d, null, null, contact.x, 0, contact.z, ms);
    }

    /** The way from the nearest side of the cup in its corner to this place on the board. */
    static Vector3f fromCup(float x, float z) {
        float dx = x - CupThrow.REST.x, dz = z - CupThrow.REST.z, half = CupThrow.CUP_W / 2;
        return new Vector3f(dx - Math.clamp(dx, -half, half), 0, dz - Math.clamp(dz, -half, half));
    }

    private boolean collide(Track a, Track b, Recoil r, int ms) {
        DieHull other = b == null ? held : b.hull;
        float x = b == null ? r.x : b.x, z = b == null ? r.z : b.z;
        float dy = a.h + a.hull.height - (b == null ? 0 : b.h) - other.height;
        if (!a.hull.contact(other, a.x - x, dy, a.z - z, contact)) return false;
        Vector3f n = a.hull.normal;
        return resolve(a, b, r, n.x, n.y, n.z, ms);
    }

    private boolean resolve(Track a, Track b, Recoil r, float nx, float ny, float nz, int ms) {
        // A grazing hit from above lifts the upper die. While the dice settle they part sideways.
        boolean airborne = b != null && Math.abs(ny) > .35f && ms < duration * .55f
                && (ny > 0 ? a.h : b.h) > .01f;
        float push = ((airborne ? a.hull.penetration : contact.y) + .00005f) * (b == null ? 1 : .5f);
        float px = (airborne ? nx : contact.x) * push;
        float pz = (airborne ? nz : contact.z) * push;
        a.x += px;
        a.z += pz;
        float speed = a.vx * nx + a.vy * ny + a.vz * nz;
        if (b != null) {
            b.x -= px;
            b.z -= pz;
            if (airborne) {
                Track upper = ny > 0 ? a : b, lower = ny > 0 ? b : a;
                float lift = Math.abs(ny) * push;
                float drop = Math.min(lift, Math.max(0, lower.h - .00001f));
                lower.h -= drop;
                upper.h += 2 * lift - drop;
            }
            speed -= b.vx * nx + b.vy * ny + b.vz * nz;
        } else if (r != null) {
            speed -= r.vx * nx + r.vz * nz;
        }
        if (speed < 0) {
            float inverseMass = b != null ? 1 : r != null ? .65f : 0;
            float impulse = -1.48f * speed / (1 + inverseMass);
            a.vx += nx * impulse;
            a.vz += nz * impulse;
            verticalImpulse(a, ny * impulse, ms);
            if (b != null) {
                b.vx -= nx * impulse;
                b.vz -= nz * impulse;
                verticalImpulse(b, -ny * impulse, ms);
            } else if (r != null) {
                r.vx -= nx * impulse * inverseMass;
                r.vz -= nz * impulse * inverseMass;
            }
            float reach = Math.abs(nx) * a.hull.width + Math.abs(nz) * a.hull.depth;
            impact(ms, Contact.DIE, a.x - nx * reach, a.z - nz * reach, -speed);
        }
        return true;
    }

    private void verticalImpulse(Track d, float kick, int ms) {
        // A die on the board is not driven below the surface. Late upward kicks are limited by the time that is left.
        float remaining = Math.max(0, duration - ms - 80) * DT;
        float ceiling = remaining > 0 ? .5f * GRAVITY * remaining - d.h / remaining : 0;
        float vy = Math.min(d.vy + kick, Math.max(d.vy, ceiling));
        d.vy = d.h == 0 && vy < .12f ? 0 : vy;
    }

    private void impact(int ms, Contact kind, float x, float z, float speed) {
        if (ms > 0 && speed > .18f) impacts.add(new Impact(ms, kind, x, z, speed));
    }
}
