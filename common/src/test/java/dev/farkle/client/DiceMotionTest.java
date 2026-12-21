package dev.farkle.client;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class DiceMotionTest {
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
                    bounds.max(p.mul(FarkleSession.DIE).rotate(rotation));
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
        float side = FarkleSession.DIE;
        assertFalse(a.contact(b, side + .001f, 0, 0, normal));
        assertTrue(a.contact(b, side - .001f, 0, 0, normal));
        assertEquals(.001f, normal.y, 1e-6);
        assertFalse(a.contact(b, .103f, .103f, .103f, normal));
        assertTrue(a.contact(b, .100f, .100f, .100f, normal));
        b.set(new Quaternionf().rotationY((float)Math.PI / 4));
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
            @Override protected int next(int bits) { return 0; }
        };
        for (Random rng : List.of(new Random(321), repeated)) {
            for (boolean cup : new boolean[]{true, false}) {
                for (int n = 0; n < 630; n++) {
                    int mask = n % 63 + 1;
                    List<Vector3f> held = new ArrayList<>();
                    for (int k = 0; k < 6 - Integer.bitCount(mask); k++) {
                        held.add(new Vector3f((k - 2) * .17f - .25f, 0,
                                (float)FarkleSession.KEPT_ROW * (cup ? 1 : -1)));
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
                            if (cup) assertTrue(Math.hypot(p.x - CupThrow.REST.x, p.z - CupThrow.REST.z) >= .224);
                            for (var fixed : held) {
                                assertFalse(a.contact(fixedHull, p.x - fixed.x,
                                        p.y + a.height - fixedHull.height, p.z - fixed.z, normal));
                            }
                            for (int j = 0; j < i; j++) {
                                if (motion.tracks[j] == null) continue;
                                Vector3f q = motion.tracks[j].position(t);
                                b.set(motion.tracks[j].rotation(t));
                                assertFalse(a.contact(b, p.x - q.x, p.y + a.height - q.y - b.height,
                                        p.z - q.z, normal));
                            }
                        }
                        assertEquals(0f, track.position(motion.duration).y);
                        assertEquals(new Quaternionf().rotationY(track.yaw), track.rotation(motion.duration));
                        assertTrue(track.position(motion.duration).distance(track.position(motion.duration - 5)) < .001);
                    }
                }
            }
        }
    }

    @Test void railReversesTravelAndSamplingDoesNotMoveTheDie() {
        for (int seed = 0; seed < 1000; seed++) {
            var motion = new DiceMotion(new Random(seed), 1, false, List.of());
            for (var hit : motion.impacts) {
                if (hit.kind() != DiceMotion.Contact.RAIL) continue;
                var track = motion.tracks[0];
                int t = hit.ms();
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
            var motion = new DiceMotion(new Random(seed), 63, false, List.of());
            var audio = new TableAudio();
            audio.impacts(100, motion, 6, p -> new Vec3(p.x, p.y, p.z));
            int rolls = 0, clacks = 0;
            for (int t = 0; t <= motion.duration; t++) {
                TableAudio.Cue cue;
                while ((cue = audio.poll(100 + t)) != null) {
                    assertEquals(100 + t, cue.time());
                    if (cue.sound().equals("roll")) rolls++;
                    else clacks++;
                }
            }
            assertEquals(1, rolls);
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
