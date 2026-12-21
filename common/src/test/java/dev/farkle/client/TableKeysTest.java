package dev.farkle.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TableKeysTest {
    private final TableKeys keys = new TableKeys();

    @Test void escapeRepeatsStayAtTheTableUntilRelease() {
        assertFalse(keys.consume(GLFW_KEY_ESCAPE, GLFW_PRESS, 0, true, false));
        assertTrue(keys.consume(GLFW_KEY_ESCAPE, GLFW_REPEAT, 500, true, false));
        keys.leaving(600);
        assertTrue(keys.consume(GLFW_KEY_ESCAPE, GLFW_REPEAT, 610, false, true));
        assertTrue(keys.consume(GLFW_KEY_ESCAPE, GLFW_REPEAT, 5000, false, true));
        assertFalse(keys.consume(GLFW_KEY_ESCAPE, GLFW_RELEASE, 5100, false, true));
        assertFalse(keys.consume(GLFW_KEY_ESCAPE, GLFW_PRESS, 5200, false, true));
    }

    @Test void exitBlocksWorldInputButNeverSwallowsReleases() {
        keys.leaving(100);
        assertTrue(keys.consume(GLFW_KEY_W, GLFW_PRESS, 100, false, true));
        assertFalse(keys.consume(GLFW_KEY_W, GLFW_RELEASE, 200, false, true));
        assertFalse(keys.consume(GLFW_KEY_W, GLFW_PRESS, 200, false, false));
        assertTrue(keys.consume(GLFW_KEY_ESCAPE, GLFW_PRESS, 549, false, true));
        assertFalse(keys.consume(GLFW_KEY_W, GLFW_PRESS, 550, false, true));
        assertTrue(keys.consume(GLFW_KEY_ESCAPE, GLFW_REPEAT, 600, false, true));
        assertFalse(keys.consume(GLFW_KEY_ESCAPE, GLFW_PRESS, 700, false, true));
    }
}
