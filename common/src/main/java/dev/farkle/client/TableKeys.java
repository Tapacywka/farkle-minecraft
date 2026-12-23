package dev.farkle.client;

import static org.lwjgl.glfw.GLFW.*;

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
        if (key == GLFW_KEY_ESCAPE) {
            // A fresh press clears the state of an earlier one.
            if (action == GLFW_REPEAT) return tableEscape || leaving;
            tableEscape = action == GLFW_PRESS && (atTable || leaving);
        }
        // A release always reaches Minecraft.
        return leaving && action != GLFW_RELEASE;
    }
}
