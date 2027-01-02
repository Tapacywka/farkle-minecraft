package dev.farkle.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static com.mojang.blaze3d.platform.InputConstants.*;

class TableKeysTest {
    private final TableKeys keys = new TableKeys();

    @Test void escapeRepeatsStayAtTheTableUntilRelease() {
        assertFalse(keys.consume(KEY_ESCAPE, PRESS, 0, true, false));
        assertTrue(keys.consume(KEY_ESCAPE, REPEAT, 500, true, false));
        keys.leaving(600);
        assertTrue(keys.consume(KEY_ESCAPE, REPEAT, 610, false, true));
        assertTrue(keys.consume(KEY_ESCAPE, REPEAT, 5000, false, true));
        assertFalse(keys.consume(KEY_ESCAPE, RELEASE, 5100, false, true));
        assertFalse(keys.consume(KEY_ESCAPE, PRESS, 5200, false, true));
    }

    @Test void exitBlocksWorldInputButNeverSwallowsReleases() {
        keys.leaving(100);
        assertTrue(keys.consume(KEY_W, PRESS, 100, false, true));
        assertFalse(keys.consume(KEY_W, RELEASE, 200, false, true));
        assertFalse(keys.consume(KEY_W, PRESS, 200, false, false));
        assertTrue(keys.consume(KEY_ESCAPE, PRESS, 549, false, true));
        assertFalse(keys.consume(KEY_W, PRESS, 550, false, true));
        assertTrue(keys.consume(KEY_ESCAPE, REPEAT, 600, false, true));
        assertFalse(keys.consume(KEY_ESCAPE, PRESS, 700, false, true));
    }
}
