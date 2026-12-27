package dev.farkle.client;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * People walk up to their seat, sit down and get up again as people do: feet stand where they are put, joints bend like real
 * ones, and nothing is in a hurry. Depths are in pixels of the model, speeds in blocks a second.
 */
class SitDownTest {
    private static final float UNIT = Sitting.UNIT, FRAME = .01f;
    private static final List<Sitting> WAYS = Stream.concat(Sitting.STOOL.stream(), Sitting.GROUND.stream()).toList();
    /** Where they come from, for the right side of a seat, and how far they are turned to the left there. */
    private static final float[][] FROM = {{.5f, 1.95f, 0}, {0, 1.45f, 0}, {.9f, 1.4f, 1}, {-.35f, 2.3f, -.4f}, {1.4f, 3.4f, .4f},
            {.15f, 1.33f, .2f}, {.6f, 1.45f, 0}, {.9f, 1.9f, 3.1f}};
    private static final Map<String, Float> MOST = Map.ofEntries(
            Map.entry("leg in the table", 2.3f), Map.entry("arm in the table", 2.8f),
            Map.entry("limb in the stool", 2.7f), Map.entry("arm in the chest", 3f), Map.entry("arm in the head", 2.2f),
            Map.entry("legs in each other", 4.3f), Map.entry("foot below the floor", .6f), Map.entry("foot sliding", .35f),
            Map.entry("foot speed", 3.7f), Map.entry("hand speed", 2.65f), Map.entry("body speed", 1.6f),
            Map.entry("knee speed", 3.9f),
            Map.entry("knee", 148f), Map.entry("elbow", 145f), Map.entry("knee bent back", .1f), Map.entry("jump", .05f));

    private static final class Worst {
        final Map<String, Float> most = new TreeMap<>();
        final Map<String, String> where = new TreeMap<>();

        void add(String what, float value, String at) {
            if (value <= most.getOrDefault(what, 0f)) return;
            most.put(what, value);
            where.put(what, at);
        }
    }

    private static int[] sides(Sitting way) {
        return way.floor() ? new int[]{1} : new int[]{1, -1, 0};
    }

    private static Posture seated(Sitting way) {
        return new Seated(way, UNIT, 1).at(null, 0, 0);
    }

    private static SitDown walk(Sitting way, int side, float[] from, boolean pouch) {
        return walk(way, side, from, 0, pouch);
    }

    /** @param bench how far out of their place it ends */
    private static SitDown walk(Sitting way, int side, float[] from, float bench, boolean pouch) {
        int turn = side < 0 ? -1 : 1;
        return new SitDown(way, side, new Vector3f(from[0] * turn, floor(way), from[1]), from[2] * turn, bench, pouch);
    }

    private static float floor(Sitting way) {
        return way.floor() ? Sitting.FLOOR : -1;
    }

    private static Worst play(Sitting way, int side, float[] from) {
        var worst = new Worst();
        SitDown walk = walk(way, side, from, false);
        Posture seat = seated(way);
        List<Box> table = SittingTest.table(way.floor());
        Vector3f[] last = null;
        for (float t = walk.start; t <= walk.end + FRAME; t += FRAME) {
            Posture p = walk.at(t, seat);
            String at = String.format("way %d side %d from %.2f %.2f at %.2f", WAYS.indexOf(way), side, from[0], from[1], t);
            Limb[] legs = p.legs(), arms = {p.arm(1, 6), p.arm(-1, 6)};
            Box[][] boxes = {legs[0].boxes(4, UNIT), legs[1].boxes(4, UNIT), arms[0].boxes(4, UNIT), arms[1].boxes(4, UNIT)};
            Box chest = p.chest(), head = Posture.head(p.torso().neck(), p.head(), UNIT);
            for (int i = 0; i < 4; i++) for (Box part : boxes[i]) {
                for (Box thing : table) worst.add(i < 2 ? "leg in the table" : "arm in the table", part.depth(thing) / UNIT, at);
                if (walk.stool(t) >= 1) {
                    for (Box thing : SittingTest.STOOL) worst.add("limb in the stool", part.depth(thing) / UNIT, at);
                }
                if (i > 1) worst.add("arm in the head", part.depth(head) / UNIT, at);
            }
            for (int i = 2; i < 4; i++) worst.add("arm in the chest", boxes[i][1].depth(chest) / UNIT, at);
            for (Box a : boxes[0]) for (Box b : boxes[1]) worst.add("legs in each other", a.depth(b) / UNIT, at);
            Vector3f ahead = new Vector3f(0, 0, -1).rotateY(p.hips());
            for (Limb leg : legs) {
                worst.add("knee", (float) Math.toDegrees(leg.bend()), at);
                worst.add("foot below the floor", (floor(way) - leg.end().y) / UNIT, at);
                // A knee is before the line from the hip to the foot.
                if (t < 0) worst.add("knee bent back", new Vector3f(leg.start()).lerp(leg.end(), .5f).sub(leg.joint()).dot(ahead), at);
            }
            for (Limb arm : arms) worst.add("elbow", (float) Math.toDegrees(arm.bend()), at);
            Vector3f[] now = {legs[0].end(), legs[1].end(), arms[0].end(), arms[1].end(), p.torso().waist(), legs[0].joint(),
                    legs[1].joint()};
            String[] names = {"foot speed", "foot speed", "hand speed", "hand speed", "body speed", "knee speed", "knee speed"};
            for (int i = 0; i < 7 && last != null; i++) {
                worst.add(names[i], now[i].distance(last[i]) / FRAME, at);
                worst.add("jump", now[i].distance(last[i]), at);
                if (i < 2 && t < 0 && Math.max(now[i].y, last[i].y) < floor(way) + 1.05f * UNIT) {
                    worst.add("foot sliding", (float) Math.hypot(now[i].x - last[i].x, now[i].z - last[i].z) / FRAME, at);
                }
            }
            last = now;
        }
        return worst;
    }

    @Test void everybodySitsDownLikeAPerson() {
        List<String> wrong = new ArrayList<>();
        for (Sitting way : WAYS) for (int side : sides(way)) {
            List<Worst> all = IntStream.range(0, FROM.length).parallel().mapToObj(i -> play(way, side, FROM[i])).toList();
            for (Worst worst : all) worst.most.forEach((what, much) -> {
                if (much > MOST.get(what)) wrong.add(what + " " + much + ", " + worst.where.get(what));
            });
        }
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    /** With all that a real person does meanwhile no joint twitches, on the way to the seat and back, with a pouch and without. */
    @Test void nothingTwitches() {
        List<String> wrong = new ArrayList<>();
        for (Sitting way : WAYS) for (int side : sides(way)) for (float[] from : FROM) {
            twitches(way, side, from, 0, false, wrong);
            twitches(way, side, from, 0, true, wrong);
        }
        assertTrue(wrong.isEmpty(), wrong.size() + "\n" + String.join("\n", wrong));
    }

    /** Stairs or blocks in place of a stool: nobody walks through them, they sit down at the end and move up. */
    @Test void aBenchIsWalkedAround() {
        float[][] behind = {{.35f, 2.4f, 0}, {0, 2.6f, .3f}, {-.4f, 2.9f, -.5f}, {1.6f, 2.4f, 1}, {.9f, 3.4f, 0}, {1.4f, 1.3f, .2f}};
        List<String> wrong = new ArrayList<>();
        for (Sitting way : Sitting.STOOL) for (int side = -1; side <= 1; side += 2) for (float half : new float[]{1, 2}) {
            for (float[] from : behind) {
                float bench = half - .237f;
                SitDown walk = walk(way, side, from, bench, true);
                Posture seat = seated(way);
                Vector3f last = null;
                for (float t = walk.start; t < 0; t += .02f) {
                    Vector3f at = walk.at(t, seat).torso().waist();
                    if (Math.abs(at.x) < half + .1f && at.z > 1 && at.z < 2.15f && from[1] > 1.6f) {
                        wrong.add("in the bench at " + t + ": " + at);
                    }
                    if (last != null && at.distance(last) > .035f) wrong.add("too fast at " + t + ": " + at.distance(last) / .02f);
                    last = at;
                }
                assertEquals(0, walk.at(walk.end, seat).torso().waist().distance(seat.torso().waist()), 1e-4f, "in their place");
                twitches(way, side, from, bench, false, wrong);
                twitches(way, side, from, bench, true, wrong);
            }
        }
        assertTrue(wrong.isEmpty(), wrong.size() + "\n" + String.join("\n", wrong));
    }

    /** Whoever stands on it already sits down where they are. */
    @Test void onABenchTheyJustSitDown() {
        for (Sitting way : Sitting.STOOL) {
            SitDown walk = new SitDown(way, 0, new Vector3f(.1f, -.5f, 1.4f), 0, 0, false);
            Posture seat = seated(way);
            float low = 9;
            for (float t = walk.start; t < 0; t += .05f) {
                for (Limb leg : walk.at(t, seat).legs()) low = Math.min(low, leg.end().y);
            }
            assertTrue(low > -.5f, "a foot in the bench: " + low);
            assertEquals(0, walk.at(walk.end, seat).torso().waist().distance(seat.torso().waist()), 1e-4f);
        }
    }

    private static void twitches(Sitting way, int side, float[] from, float bench, boolean pouch, List<String> wrong) {
        String who = String.format("way %d side %d from %.2f %.2f%s", WAYS.indexOf(way), side, from[0], from[1],
                (bench > 0 ? " on a bench of " + bench : "") + (pouch ? " with a pouch" : ""));
        SitDown walk = walk(way, side, from, bench, pouch);
        var body = new Seated(way, UNIT, 1);
        Vector3f belt = new Vector3f(-4, 3.2f, -1.6f);
        Vector3f[] last = null, speed = new Vector3f[4];
        var tremble = new Tremble();
        float s = 1 / 60f, there = walk.end - walk.start + 1.5f;
        for (int n = 0; n * s * Tempo.SPEED < 2 * there; n++) {
            float on = n * s * Tempo.SPEED;
            boolean back = on > there;
            float t = back ? Math.min(walk.end, walk.start + 2 * there - on) : Math.min(walk.end, walk.start + on);
            float near = walk.reaches(t);
            Posture p = walk.at(t, body.at(near > 0 ? new Belt.Hanging(way, near) : null, s, Math.round(n * s * 1000)));
            p = Belt.Beside.carrying(p, belt, way.spot(), walk.carried(t), walk.holds(t));
            Limb right = p.arm(1, 6), left = p.arm(-1, 6);
            Vector3f[] now = {right.joint(), left.joint(), right.end(), left.end()};
            tremble.see(n * s, now);
            for (int i = 0; i < 4 && last != null; i++) {
                Vector3f v = new Vector3f(now[i]).sub(last[i]).div(s * Tempo.SPEED);
                float change = speed[i] == null ? 0 : v.distance(speed[i]);
                if (v.length() > 3.6f || change > 1.6f) {
                    wrong.add(String.format("%s at %.2f%s: %s of the %s arm, speed %.1f, changed by %.1f", who, t,
                            back ? " back" : "", i < 2 ? "elbow" : "hand", i % 2 == 0 ? "right" : "left", v.length(), change));
                }
                speed[i] = v;
            }
            last = now;
        }
        if (tremble.most > Tremble.MOST) {
            wrong.add(who + " trembles " + tremble.when + " s after setting out: " + tremble.most + " turns");
        }
    }

    /** They begin where the game has them and end as they sit. */
    @Test void nothingJumpsAtEitherEnd() {
        for (Sitting way : WAYS) for (int side : sides(way)) for (float[] from : FROM) {
            SitDown walk = walk(way, side, from, false);
            Posture seat = seated(way), begin = walk.at(walk.start, seat), end = walk.at(walk.end - .001f, seat);
            int mirror = side < 0 ? -1 : 1;
            Vector3f waist = begin.torso().waist();
            assertEquals(from[0] * mirror, waist.x, .01f);
            assertEquals(from[1], waist.z, .01f);
            assertEquals(0, Math.IEEEremainder(begin.torso().yaw() - from[2] * mirror, 2 * Math.PI), .03f);
            assertTrue(begin.torso().bend() < .1f, "bent by " + begin.torso().bend());
            String who = "way " + WAYS.indexOf(way) + " side " + side;
            for (int i = 0; i < 2; i++) {
                assertTrue(begin.legs()[i].bend() < .5f, who + " does not stand upright: " + begin.legs()[i].bend());
                assertTrue(end.legs()[i].end().distance(seat.legs()[i].end()) < .01f, who + ": a foot jumps");
                assertTrue(end.legs()[i].joint().distance(seat.legs()[i].joint()) < .02f, who + ": a knee jumps");
                assertTrue(end.arm(1 - 2 * i, 6).end().distance(seat.arm(1 - 2 * i, 6).end()) < .01f, who + ": a hand jumps");
            }
            assertTrue(end.torso().neck().distance(seat.torso().neck()) < .01f, who + ": the back jumps");
            assertEquals(0, walk.stool(walk.start));
            assertEquals(way.floor() ? 0 : 1, walk.stool(walk.end));
        }
    }

    /** On a chair or a block the pouch stands beside its owner instead of hanging on a stool. Nothing else changes. */
    @Test void thePouchMayBeSomewhereElse() {
        for (Sitting way : WAYS) for (int side : sides(way)) {
            SitDown one = walk(way, side, FROM[0], true), other = walk(way.with(new Vector3f(-.37f, -.4f, 1.3f)), side, FROM[0], true);
            assertEquals(one.start, other.start);
            assertEquals(one.end, other.end);
        }
    }

    /** One step takes about half a second, and all of it a few seconds, however far they come. */
    @Test void nobodyHurries() {
        for (Sitting way : WAYS) for (int side : sides(way)) for (float[] from : FROM) {
            SitDown walk = walk(way, side, from, false), pouch = walk(way, side, from, true);
            assertTrue(walk.end > 1.4f && walk.end < 2.8f, "sits after " + walk.end);
            assertTrue(walk.start < -1 && walk.start > -4, "sets out at " + walk.start);
            assertEquals(1.3f, pouch.end - walk.end, .01f);
            assertEquals(0, pouch.carried(walk.end));
            assertEquals(0, pouch.reaches(pouch.end));
            assertEquals(1, pouch.carried(pouch.end));
            assertEquals(1, walk.carried(walk.start));
        }
    }
}
