package dev.farkle.client;

import static org.lwjgl.glfw.GLFW.*;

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
            // A fresh press also clears stale state if focus was lost before release.
            if (action == GLFW_REPEAT) return tableEscape || leaving;
            tableEscape = action == GLFW_PRESS && (atTable || leaving);
        }
        // Always let Minecraft clear held movement keys.
        return leaving && action != GLFW_RELEASE;
    }
}
