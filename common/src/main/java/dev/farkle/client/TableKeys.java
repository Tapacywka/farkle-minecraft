package dev.farkle.client;

import static com.mojang.blaze3d.platform.InputConstants.*;

/** Keeps the keys of the table from doing something in the world, in the moment after its screen has closed. */
final class TableKeys {
    static final int EXIT_MS = 450;
    private long resumeAt;
    private boolean tableEscape;

    void leaving(long now) {
        resumeAt = now + EXIT_MS;
    }

    boolean consume(int key, int action, long now, boolean atTable, boolean inWorld) {
        boolean leaving = inWorld && now < resumeAt;
        if (key == KEY_ESCAPE) {
            // A fresh press clears the state of an earlier one.
            if (action == REPEAT) return tableEscape || leaving;
            tableEscape = action == PRESS && (atTable || leaving);
        }
        // A release always reaches Minecraft.
        return leaving && action != RELEASE;
    }
}
