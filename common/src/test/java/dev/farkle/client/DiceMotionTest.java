package dev.farkle.client;

import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class DiceMotionTest {
    @Test void tracksRespectNeighboursRailsCupAndKeptRow() {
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
                        for (int t = 0; t <= motion.duration; t += DiceMotion.STEP) {
                            Vector3f p = track.position(t);
                            assertTrue(p.y >= 0 && Math.max(Math.abs(p.x), Math.abs(p.z)) <= DiceMotion.LIMIT);
                            if (cup) assertTrue(Math.hypot(p.x - CupThrow.REST.x, p.z - CupThrow.REST.z) >= .224);
                            for (var fixed : held) {
                                assertTrue(Math.hypot(p.x - fixed.x, p.z - fixed.z) >= .165);
                            }
                            for (int j = 0; j < i; j++) {
                                if (motion.tracks[j] == null) continue;
                                Vector3f q = motion.tracks[j].position(t);
                                assertTrue(Math.hypot(p.x - q.x, p.z - q.z) >= .178);
                            }
                        }
                        assertEquals(0f, track.position(motion.duration).y);
                        assertEquals(1f, track.rotation(motion.duration).w);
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
                int axis = Math.abs(p.x) > Math.abs(p.z) ? 0 : 2;
                assertEquals(DiceMotion.LIMIT, Math.abs(p.get(axis)), 1e-5);
                assertTrue(Math.abs(track.position(t - 5).get(axis)) < DiceMotion.LIMIT);
                assertTrue(Math.abs(track.position(t + 5).get(axis)) < DiceMotion.LIMIT);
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
            for (int t = 0; t <= motion.duration; t += DiceMotion.STEP) {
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
