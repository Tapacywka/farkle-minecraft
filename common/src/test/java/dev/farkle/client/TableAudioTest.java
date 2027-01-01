package dev.farkle.client;

import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TableAudioTest {
    private final TableAudio audio = new TableAudio();

    @Test void gripPrecedesLiftAndRattleTracksTheSpectatorCup() {
        long lift = 1000 - CupCycle.LIFT_MS;
        audio.pickup(lift, Vec3.ZERO);
        assertNull(audio.poll(lift - 56));
        assertEquals("leather", audio.poll(lift - 55).sound());
        assertNull(audio.poll(lift - 1));
        assertEquals("rim", audio.poll(lift).sound());
        audio.throwCup(1000, 6, p -> new Vec3(p.x, p.y, p.z), true, false, 0, 0);
        assertEquals("leather", audio.poll(1045).sound());
        var cue = audio.poll(1000 + Math.round(1000 * CupThrow.SHAKE_UP));
        var peak = CupCycle.throwPose(CupThrow.SHAKE_UP, false, true);
        assertEquals("rattle", cue.sound());
        assertEquals(new Vec3(peak.m30(), peak.m31(), peak.m32()), cue.point());
    }

    @Test void eachDieSoundsAtItsOwnLandingInsideTheCup() {
        var sources = new Vector3f[6];
        for (int count = 1; count <= 6; count++) {
            sources[count - 1] = new Vector3f(.15f * count - .5f, .053f, .22f);
            var g = new DiceGather(500, sources, false, 1);
            audio.load(g, p -> new Vec3(p.x, p.y, p.z));
            for (int i = 0; i < count; i++) {
                long at = g.start + g.landing(i);
                assertNull(audio.poll(at - 1));
                var hit = audio.poll(at);
                assertEquals(i < 2 ? "single" : "clack", hit.sound());
                var p = g.position(g.die(i), g.landing(i));
                assertEquals(new Vec3(p.x, p.y, p.z), hit.point());
            }
            assertNull(audio.poll(g.start + g.withdraw + 1));
        }
    }

    @Test void throwSoundsFollowTheWristAndTheRim() {
        audio.throwCup(700, 6, p -> new Vec3(p.x, p.y, p.z), false, false, 0, 0);
        var cues = new ArrayList<TableAudio.Cue>();
        for (int time = 700; time < 3700; time += 16) {
            TableAudio.Cue cue;
            while ((cue = audio.poll(time)) != null) cues.add(cue);
        }
        assertEquals(List.of("leather", "rattle", "rattle", "rattle", "rattle", "rattle", "slam",
                "rattle", "rim", "single", "spill", "down", "leather"),
                cues.stream().map(TableAudio.Cue::sound).toList());
        float[] beats = {CupThrow.SHAKE_UP, CupThrow.SHAKE_BACK, CupThrow.SECOND_UP, CupThrow.SECOND_BACK, CupThrow.FLIP,
                CupThrow.SLAM, CupThrow.SLAM + .032f, CupThrow.SWEEP, CupThrow.TURN,
                CupThrow.SPILL_START, CupThrow.SET_DOWN, CupThrow.RELEASE};
        for (int i = 0; i < beats.length; i++) {
            var cue = cues.get(i + 1);
            assertEquals(700 + Math.round(1000 * beats[i]), cue.time());
            var p = cue.sound().equals("spill") ? CupThrow.SPILL
                    : CupThrow.cup(beats[i]).getTranslation(new Vector3f());
            assertEquals(new Vec3(p.x, p.y, p.z), cue.point());
        }
        assertTrue(cues.get(1).point().y > cues.get(2).point().y);
        assertTrue(cues.get(2).point().y < cues.get(3).point().y);
        assertTrue(CupThrow.cup(CupThrow.SPILL_START).m31() > Board.DIE + CupThrow.CUP_H / 2);
    }

    @Test void simultaneousImpactsUseTheEnergyWeightedLocation() {
        var a = new TableAudio.Cue(110, "clack", Vec3.ZERO, .3f);
        var b = new TableAudio.Cue(115, "clack", new Vec3(1, 0, 0), .4f);
        var merged = TableAudio.mergeImpacts(a, b);
        assertEquals(.5f, merged.volume(), 1e-6);
        assertEquals(.64, merged.point().x, 1e-6);
        assertEquals(115, merged.time());
    }

    @Test void singleDieDoesNotRattleAgainstOtherDice() {
        audio.throwCup(100, 1, p -> new Vec3(p.x, p.y, p.z), false, false, 0, 0);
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

    @Test void fastClicksAreIndependentAndOldSoundsDoNotLeak() {
        audio.touch(110, Vec3.ZERO, false);
        audio.touch(100, Vec3.ZERO, true);
        assertEquals(100, audio.poll(115).time());
        assertEquals(110, audio.poll(115).time());
        audio.touch(200, Vec3.ZERO, false);
        assertNull(audio.poll(400));
        audio.throwCup(500, 6, p -> Vec3.ZERO, false, false, 0, 0);
        audio.clear();
        assertNull(audio.poll(580));
    }
}
