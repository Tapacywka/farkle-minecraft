package dev.farkle.client;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TableAudioTest {
    private final TableAudio audio = new TableAudio();

    @Test void throwSoundsFollowTheWristAndTheRim() {
        audio.throwCup(700, 6, p -> new Vec3(p.x, p.y, p.z));
        var cues = new java.util.ArrayList<TableAudio.Cue>();
        for (int time = 700; time < 3700; time += 16) {
            TableAudio.Cue cue;
            while ((cue = audio.poll(time)) != null) cues.add(cue);
        }
        assertEquals(java.util.List.of("leather", "rattle", "rattle", "rattle", "slam",
                "rattle", "rim", "single", "spill", "down", "leather"),
                cues.stream().map(TableAudio.Cue::sound).toList());
        float[] beats = {CupThrow.SHAKE_UP, CupThrow.SHAKE_BACK, CupThrow.FLIP,
                CupThrow.SLAM, CupThrow.SLAM + 0.032f, CupThrow.SWEEP, CupThrow.TURN,
                CupThrow.SPILL_START, CupThrow.SET_DOWN, CupThrow.RELEASE};
        for (int i = 0; i < beats.length; i++) {
            var cue = cues.get(i + 1);
            assertEquals(700 + Math.round(1000 * beats[i]), cue.time());
            var p = cue.sound().equals("spill") ? CupThrow.SPILL
                    : CupThrow.cup(beats[i]).getTranslation(new org.joml.Vector3f());
            assertEquals(new Vec3(p.x, p.y, p.z), cue.point());
        }
        assertTrue(cues.get(1).point().y > cues.get(2).point().y);
        assertTrue(cues.get(2).point().y < cues.get(3).point().y);
        assertTrue(CupThrow.cup(CupThrow.SPILL_START).m31() > FarkleSession.DIE + CupThrow.CUP_H / 2);
    }

    @Test void simultaneousImpactsUseTheEnergyWeightedLocation() {
        var a = new TableAudio.Cue(110, "clack", Vec3.ZERO, 0.3f);
        var b = new TableAudio.Cue(115, "clack", new Vec3(1,0,0), 0.4f);
        var merged = TableAudio.mergeImpacts(a, b);
        assertEquals(0.5f, merged.volume(), 1e-6);
        assertEquals(0.64, merged.point().x, 1e-6);
        assertEquals(115, merged.time());
    }

    @Test void sixDiceShareOneRecordedTumbleAfterSeparateImpacts() {
        audio.tumble(0, 900, Vec3.ZERO, 6);
        for (int i = 0; i < 6; i++)
            audio.land(i * 20, 900, Vec3.ZERO, Vec3.ZERO, false, 6);
        for (int i = 0; i < 6; i++)
            assertEquals("clack", audio.poll(300 + i * 20).sound());
        assertNull(audio.poll(575));
        assertEquals("roll", audio.poll(576).sound());
        assertNull(audio.poll(700));
    }

    @Test void moreDiceReduceIndividualPeaksAndHarderThrowsSoundLouder() {
        audio.land(0, 300, Vec3.ZERO, Vec3.ZERO, true, 6);
        float crowded = audio.poll(144).volume();
        audio.clear();
        audio.land(0, 300, Vec3.ZERO, Vec3.ZERO, true, 1);
        float fast = audio.poll(144).volume();
        audio.clear();
        audio.land(0, 400, Vec3.ZERO, Vec3.ZERO, true, 1);
        float slow = audio.poll(192).volume();
        assertTrue(fast > slow && fast > crowded);
    }

    @Test void singleDieDoesNotRattleAgainstOtherDice() {
        audio.throwCup(100, 1, p -> new Vec3(p.x, p.y, p.z));
        boolean slam = false, down = false, single = false;
        for (int time = 0; time <= 3000; time += 5) {
            TableAudio.Cue cue;
            while ((cue = audio.poll(time)) != null) {
                assertNotEquals("rattle", cue.sound());
                assertNotEquals("spill", cue.sound());
                assertNotEquals("clack", cue.sound(), "A lone die only clicks on actual landings");
                if (cue.sound().equals("slam")) slam = cue.time() == 910;
                if (cue.sound().equals("down")) down = cue.time() == 2060;
                if (cue.sound().equals("single")) single = true;
            }
        }
        assertTrue(slam && down && single);
    }

    @Test void impactsFollowTheThreeHopsAndLoseEnergy() {
        Vec3 end = new Vec3(1,0,0);
        audio.land(100, 400, Vec3.ZERO, end, true, 6);
        assertNull(audio.poll(291));
        var a = audio.poll(292);
        assertTrue(a.point().x > .8 && a.point().x < 1);
        assertNull(audio.poll(419));
        var b = audio.poll(420);
        var c = audio.poll(500);
        assertTrue(a.point().x < b.point().x && b.point().x < 1);
        assertEquals(end, c.point());
        assertTrue(a.volume() > b.volume() && b.volume() > c.volume());
        assertNull(audio.poll(501));
    }

    @Test void fastClicksAreIndependentAndOldSoundsDoNotLeak() {
        audio.touch(110, Vec3.ZERO, false);
        audio.touch(100, Vec3.ZERO, true);
        assertEquals(100, audio.poll(115).time());
        assertEquals(110, audio.poll(115).time());
        audio.touch(200, Vec3.ZERO, false);
        assertNull(audio.poll(400));
        audio.throwCup(500, 6, p -> Vec3.ZERO);
        audio.clear();
        assertNull(audio.poll(580));
    }
}
