package dev.farkle.client;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class DiceMotionTest {
    @Test void upperRightDiceInSlowMotionTakeTipGraduallyAtThirtyFps() {
        Random rng = new Random(205);
        var first = new DiceMotion(rng, 63, true, List.of());
        var held = new ArrayList<Vector3f>();
        for (int k = 0; k < 4; k++)
            held.add(new Vector3f((k - 2) * .17f - .25f, 0, (float) Board.KEPT_ROW));
        var second = new DiceMotion(rng, 3, true, held);
        var hull = new DieHull();
        for (var track : List.of(first.tracks[1], second.tracks[0])) {
            for (int t = 180; t < first.duration; t++) {
                Quaternionf a = track.rotation(t), b = track.rotation(t + 34);
                double degrees = Math.toDegrees(2 * Math.acos(Math.min(1, Math.abs(a.dot(b)))));
                assertTrue(degrees < 14, "Sudden turn at " + t);
                hull.set(a);
                float height = track.position(t).y + hull.height;
                hull.set(b);
                float drop = height - track.position(t + 34).y - hull.height;
                assertTrue(drop < .13f * Board.DIE, "Sudden drop at " + t);
            }
        }
    }

    @Test void airborneContactChangesBothVerticalVelocities() {
        for (int seed = 0; seed < 100; seed++) {
            var motion = new DiceMotion(new Random(seed), 3, true, List.of());
            for (var hit : motion.impacts) {
                int t = hit.ms();
                if (hit.kind() != DiceMotion.Contact.DIE || t < 5 || t > 170) continue;
                float a = changeInVerticalSpeed(motion.tracks[0], t);
                float b = changeInVerticalSpeed(motion.tracks[1], t);
                if (Math.abs(a) < .05f) continue;
                assertEquals(-a, b, .005f);
                return;
            }
        }
        fail("No airborne vertical impulse");
    }

    // Sample before and after the contact and subtract the effect of gravity.
    private static float changeInVerticalSpeed(DiceMotion.Track d, int t) {
        float before = d.position(t - 1).y - d.position(t - 2).y;
        float after = d.position(t + 2).y - d.position(t + 1).y;
        return (after - before) * 1000 + .0315f;
    }

    @Test void keptDiceRecoilAndReturnWithoutJoiningTheRoll() {
        var held = new ArrayList<Vector3f>();
        for (int k = 0; k < 4; k++)
            held.add(new Vector3f((k - 2) * .17f - .25f, 0, (float) Board.KEPT_ROW));
        float peak = 0;
        for (int seed = 0; seed < 300; seed++) {
            var motion = new DiceMotion(new Random(seed), 3, true, held);
            for (int i = 0; i < 4; i++) {
                assertNull(motion.tracks[i + 2]);
                for (int t = 0; t <= motion.duration; t++)
                    peak = Math.max(peak, motion.row[i].offset(t).length());
                assertEquals(0f, motion.row[i].offset(motion.duration).length());
            }
        }
        assertTrue(peak > .005f && peak < .02f, "the strongest push was " + peak);
    }

    @Test void rockingCrossesLevelThenDecaysToTheScoredFace() {
        var motion = new DiceMotion(new Random(94), 1, true, List.of());
        var track = motion.tracks[0];
        Vector3f axis = new Vector3f();
        float back = 0, forward = 0;
        // The slow die in this throw begins tipping before the latest allowed time.
        for (int t = 250; t <= motion.duration; t++) {
            var normal = track.rotation(t).transformPositiveY(new Vector3f());
            normal.y = 0;
            if (axis.lengthSquared() == 0) axis.set(normal).normalize();
            float tilt = normal.dot(axis);
            back = Math.min(back, tilt);
            if (back < 0) forward = Math.max(forward, tilt);
        }
        assertTrue(back < -.03f && forward > .002f && forward < -back * .3f);
        assertTrue(track.rotation(motion.duration).transformPositiveY(new Vector3f())
                .distance(0, 1, 0) < 1e-6f);
    }

    @Test void projectedExtentsMatchTheTwentyFourMeshCorners() {
        Random rng = new Random(531);
        var hull = new DieHull();
        for (int i = 0; i < 200; i++) {
            var rotation = new Quaternionf().rotationXYZ(rng.nextFloat() * 6, rng.nextFloat() * 6,
                    rng.nextFloat() * 6);
            hull.set(rotation);
            var bounds = new Vector3f();
            for (int axis = 0; axis < 3; axis++) {
                for (int signs = 0; signs < 8; signs++) {
                    var p = new Vector3f();
                    for (int k = 0; k < 3; k++) {
                        float radius = k == axis ? .5f - TableMeshes.CUT : .5f;
                        p.setComponent(k, (signs & (1 << k)) == 0 ? radius : -radius);
                    }
                    bounds.max(p.mul(Board.DIE).rotate(rotation));
                }
            }
            assertEquals(bounds.x, hull.width, 1e-6);
            assertEquals(bounds.y, hull.height, 1e-6);
            assertEquals(bounds.z, hull.depth, 1e-6);
        }
    }

    @Test void contactsFollowFacesEdgesAndClippedCorners() {
        var a = new DieHull();
        var b = new DieHull();
        var normal = new Vector3f();
        float side = Board.DIE;
        assertFalse(a.contact(b, side + .001f, 0, 0, normal));
        assertTrue(a.contact(b, side - .001f, 0, 0, normal));
        assertEquals(.001f, normal.y, 1e-6);
        assertFalse(a.contact(b, .103f, .103f, .103f, normal));
        assertTrue(a.contact(b, .1f, .1f, .1f, normal));
        b.set(new Quaternionf().rotationY((float) Math.PI / 4));
        assertTrue(a.contact(b, .12f, 0, 0, normal));
        assertFalse(a.contact(b, .12f, .12f, 0, normal));
        assertFalse(a.contact(b, .12f, 0, .12f, normal));
    }

    @Test void tracksRespectNeighboursRailsCupAndKeptRow() {
        var a = new DieHull();
        var b = new DieHull();
        var fixedHull = new DieHull();
        var normal = new Vector3f();
        Random repeated = new Random() {
            @Override
            protected int next(int bits) {
                return 0;
            }
        };
        for (Random rng : List.of(new Random(321), repeated)) for (boolean cup : new boolean[]{true, false}) {
            // The bot has no cup, and that of its opponent stands across from it.
            int side = cup ? 1 : -1;
            for (int n = 0; n < 315; n++) {
                int mask = n % 63 + 1;
                List<Vector3f> held = new ArrayList<>();
                for (int k = 0; k < 6 - Integer.bitCount(mask); k++) {
                    held.add(new Vector3f((k - 2) * .17f - .25f, 0,
                            (float) Board.KEPT_ROW));
                }
                var motion = new DiceMotion(rng, mask, cup, held);
                for (int i = 0; i < 6; i++) {
                    var track = motion.tracks[i];
                    assertEquals((mask & (1 << i)) != 0, track != null);
                    if (track == null) continue;
                    for (int t = 0; t <= motion.duration; t++) {
                        Vector3f p = track.position(t);
                        a.set(track.rotation(t));
                        assertTrue(p.y >= 0 && Math.max(Math.abs(p.x) + a.width,
                                Math.abs(p.z) + a.depth) <= DiceMotion.EDGE + 1e-6);
                        assertTrue(Math.hypot(p.x - side * CupThrow.REST.x, p.z - side * CupThrow.REST.z) >= .224);
                        for (int k = 0; k < held.size(); k++) {
                            Vector3f fixed = motion.row[k].offset(t).add(held.get(k));
                            assertFalse(a.contact(fixedHull, p.x - fixed.x,
                                    p.y + a.height - fixedHull.height, p.z - fixed.z, normal)
                                    && normal.y > 1e-6f);
                        }
                        for (int j = 0; j < i; j++) {
                            if (motion.tracks[j] == null) continue;
                            Vector3f q = motion.tracks[j].position(t);
                            b.set(motion.tracks[j].rotation(t));
                            assertFalse(a.contact(b, p.x - q.x, p.y + a.height - q.y - b.height,
                                    p.z - q.z, normal) && normal.y > 1e-6f);
                        }
                    }
                    assertEquals(0f, track.position(motion.duration).y);
                    assertEquals(new Quaternionf().rotationY(track.yaw), track.rotation(motion.duration));
                    assertTrue(track.position(motion.duration).distance(track.position(motion.duration - 5)) < .001);
                }
            }
        }
    }

    @Test void railReversesTravelAndSamplingDoesNotMoveTheDie() {
        for (int seed = 0; seed < 1000; seed++) {
            var motion = new DiceMotion(new Random(seed), 63, true, List.of());
            for (var hit : motion.impacts) {
                int t = hit.ms();
                // Only a die that nobody pushes on its way there and back shows what the rail does.
                if (hit.kind() != DiceMotion.Contact.RAIL || motion.impacts.stream().anyMatch(other -> other != hit
                        && other.kind() == DiceMotion.Contact.DIE && Math.abs(other.ms() - t) < 12)) continue;
                var track = Arrays.stream(motion.tracks).min(Comparator.comparingDouble(
                        d -> Math.hypot(d.position(t).x - hit.x(), d.position(t).z - hit.z()))).orElseThrow();
                var p = track.position(t);
                DieHull hull = new DieHull();
                hull.set(track.rotation(t));
                int axis = Math.abs(p.x) + hull.width > Math.abs(p.z) + hull.depth ? 0 : 2;
                assertEquals(DiceMotion.EDGE, Math.abs(p.get(axis)) + (axis == 0 ? hull.width : hull.depth), 1e-5);
                assertTrue(Math.abs(track.position(t - 5).get(axis)) < Math.abs(p.get(axis)));
                assertTrue(Math.abs(track.position(t + 5).get(axis)) < Math.abs(p.get(axis)));
                var orientation = track.rotation(t);
                for (int frame = 0; frame < motion.duration; frame += 17) {
                    track.position(frame);
                    assertEquals(1f, track.rotation(frame).lengthSquared(), 1e-4);
                }
                assertEquals(p, track.position(t));
                assertEquals(orientation, track.rotation(t));
                return;
            }
        }
        fail("No rail rebound");
    }

    @Test void reboundsAndPairContactsProduceTimedImpacts() {
        boolean rail = false, pair = false;
        for (int seed = 0; seed < 100; seed++) {
            var motion = new DiceMotion(new Random(seed), 63, true, List.of());
            var audio = new TableAudio();
            audio.impacts(100, motion, 6, p -> new Vec3(p.x, p.y, p.z));
            int clacks = 0;
            for (int t = 0; t <= motion.duration; t++) {
                TableAudio.Cue cue;
                while ((cue = audio.poll(100 + t)) != null) {
                    assertEquals(100 + t, cue.time());
                    clacks++;
                }
            }
            assertEquals(motion.impacts.size(), clacks);
            for (var hit : motion.impacts) {
                rail |= hit.kind() == DiceMotion.Contact.RAIL;
                pair |= hit.kind() == DiceMotion.Contact.DIE;
            }
        }
        assertTrue(rail && pair);
    }

    @Test void solitaryDieLosesEnergyAndSoundsOnlyOnContact() {
        var motion = new DiceMotion(new Random(94), 1, true, List.of());
        var audio = new TableAudio();
        audio.impacts(100, motion, 1, p -> new Vec3(p.x, p.y, p.z));
        float last = Float.MAX_VALUE;
        assertTrue(motion.impacts.size() >= 2);
        for (var hit : motion.impacts) {
            assertEquals(DiceMotion.Contact.BOARD, hit.kind());
            assertEquals(0, motion.tracks[0].position(hit.ms()).y);
            assertNull(audio.poll(99 + hit.ms()));
            var cue = audio.poll(100 + hit.ms());
            assertTrue(cue.volume() < last);
            last = cue.volume();
        }
    }
}
