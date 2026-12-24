package dev.farkle.client;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class RowMoveTest {
    private static Vector3f place(int slot) {
        return new Vector3f((slot - 2) * .17f - .25f, Board.DIE / 2, (float) Board.KEPT_ROW);
    }

    @Test void pickedDicePassOverTheOthers() {
        var a = new DieHull();
        var b = new DieHull();
        var normal = new Vector3f();
        int over = 0;
        Random rng = new Random(77);
        for (int seed = 0; seed < 600; seed++) {
            var motion = new DiceMotion(rng, 63, true, List.of());
            Vector3f from = motion.tracks[0].position(motion.duration), to = place(seed % 5).sub(0, Board.DIE / 2, 0);
            List<Vector3f> lying = new ArrayList<>();
            for (int i = 1; i < 6; i++) lying.add(motion.tracks[i].position(motion.duration));
            boolean blocked = RowMove.blocked(from, to, lying);
            if (blocked) over++;
            for (float u = 0; u <= 1; u += .01f) {
                Vector3f p = new Vector3f(from).lerp(to, u).add(0, RowMove.height(u, blocked), 0);
                a.set(motion.tracks[0].rotation(motion.duration));
                for (int i = 1; i < 6; i++) {
                    b.set(motion.tracks[i].rotation(motion.duration));
                    Vector3f q = lying.get(i - 1);
                    // the places in the row are not cleared here, so leave out the landing
                    if (u < .85f && a.contact(b, p.x - q.x, p.y - q.y, p.z - q.z, normal)) {
                        assertTrue(a.penetration < .035f, "seed " + seed + " at " + u);
                    }
                }
            }
        }
        assertTrue(over > 60 && over < 500, "carried over others: " + over);
        for (boolean high : new boolean[]{true, false}) {
            assertEquals(0, RowMove.height(0, high), 1e-6f);
            assertEquals(0, RowMove.height(1, high), 1e-6f);
        }
        assertTrue(RowMove.height(.5f, true) > Board.DIE);
    }

    @Test void dieOnAPlaceOfTheRowIsPushedAside() {
        List<Vector3f> row = List.of(place(0), place(1), place(2));
        Vector3f away = new Vector3f(.3f, .053f, .2f);
        assertNull(RowMove.makeRoom(away, row, List.of()));
        for (int i = 0; i <= 20; i++) {
            Vector3f die = new Vector3f(-.62f + i * .02f, .053f, .7f), neighbour = new Vector3f(die).sub(0, 0, .16f);
            Vector3f room = RowMove.makeRoom(die, row, List.of(neighbour));
            assertNotNull(room);
            for (Vector3f place : row) assertTrue(room.distance(place) >= RowMove.ROOM - 1e-5f);
            assertTrue(room.distance(neighbour) >= RowMove.ROOM - 1e-5f);
            assertTrue(room.distance(die) < .31f && Math.abs(room.z) < DiceMotion.EDGE);
        }
    }
}
