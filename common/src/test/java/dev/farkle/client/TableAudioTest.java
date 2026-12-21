package dev.farkle.client;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TableAudioTest {
    private final TableAudio audio = new TableAudio();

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
