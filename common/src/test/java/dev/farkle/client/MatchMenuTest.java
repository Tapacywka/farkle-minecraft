package dev.farkle.client;

import dev.farkle.game.MatchSettings;
import org.junit.jupiter.api.Test;

import static dev.farkle.client.MatchMenu.Action.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class MatchMenuTest {
    @Test void arrowsAndWasdChangeOnlyTheDraft() {
        var menu = new MatchMenu(MatchSettings.DEFAULT);
        assertEquals(4000, menu.settings().target());
        menu.key(GLFW_KEY_LEFT);
        menu.key(GLFW_KEY_A);
        menu.key(GLFW_KEY_DOWN);
        menu.key(GLFW_KEY_D);
        menu.key(GLFW_KEY_S);
        menu.key(GLFW_KEY_RIGHT);
        assertEquals(HELP, menu.key(GLFW_KEY_T));
        assertEquals(new MatchSettings(1000, MatchSettings.Difficulty.HARD, MatchSettings.Style.BOLD), menu.settings());
        assertEquals(START, menu.key(GLFW_KEY_ENTER));
        assertEquals(LEAVE, menu.key(GLFW_KEY_ESCAPE));
        assertEquals(4000, MatchSettings.DEFAULT.target());
    }

    @Test void clicksAndKeyboardUseTheSameOptions() {
        var menu = new MatchMenu(MatchSettings.DEFAULT);
        menu.click(265, 55);
        menu.click(55, 96);
        menu.click(38, 133);
        assertEquals(new MatchSettings(10000, MatchSettings.Difficulty.EASY, MatchSettings.Style.CAUTIOUS), menu.settings());
        assertEquals(HELP, menu.click(22, 190));
        assertEquals(START, menu.click(152, 190));
        assertEquals(LEAVE, menu.click(258, 190));
        assertEquals(NONE, menu.click(152, 170));
    }
}
