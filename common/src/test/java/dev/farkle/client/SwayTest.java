package dev.farkle.client;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SwayTest {
    private static final Vec3 STANDS = new Vec3(0, -.0784, 0), WALKS = new Vec3(0, -.0784, .118);

    private static float degrees(float angle) {
        return (float) Math.toDegrees(angle);
    }

    private static Sway hanging() {
        var sway = new Sway();
        for (int i = 0; i < 100; i++) sway.step(STANDS, 0, true, false);
        assertEquals(0, degrees(sway.pitch(1)), .1f, "it hangs straight down");
        return sway;
    }

    /** It is pushed by every change, swings more than once and comes to rest. */
    @Test void itSwingsWithItsOwner() {
        var sway = hanging();
        float most = 0, least = 0;
        for (int i = 0; i < 60; i++) {
            sway.step(i < 20 ? WALKS : STANDS, 0, true, false);
            most = Math.max(most, degrees(sway.pitch(1)));
            least = Math.min(least, degrees(sway.pitch(1)));
        }
        assertTrue(most > 8 && most < 40 && least < -8 && least > -40, "from " + least + " to " + most);
        assertEquals(0, degrees(sway.pitch(1)), 1, "at rest");
        assertEquals(0, sway.roll(1), 1e-4f, "not to the side");
        for (int i = 1; i < 5; i++) sway.step(STANDS, 20 * i, true, false);
        assertTrue(Math.abs(degrees(sway.roll(1))) > 5, "a turn takes it to the side");
    }

    @Test void itHangsInFrontOfABentBack() {
        var sway = hanging();
        for (int i = 0; i < 100; i++) sway.step(STANDS, 0, true, true);
        assertEquals(35, degrees(sway.pitch(1)), .5f);
    }
}
