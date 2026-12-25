package dev.farkle.client;

import dev.farkle.game.DieKind;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.Stake;
import dev.farkle.table.Neighbour;
import dev.farkle.table.TableNet;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static dev.farkle.client.MatchMenu.Action.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class MatchMenuTest {
    @Test void arrowsAndWasdChangeOnlyTheDraft() {
        var menu = new MatchMenu(MatchSettings.DEFAULT, List::of);
        assertEquals(4000, menu.settings().target());
        menu.key(GLFW_KEY_LEFT);
        menu.key(GLFW_KEY_A);
        menu.key(GLFW_KEY_DOWN);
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

    @Test void aPersonHasNeitherSkillNorStyle() {
        var menu = new MatchMenu(MatchSettings.DEFAULT, List::of);
        assertFalse(menu.person(), "the bot always has time");
        menu.click(38, 92);
        assertTrue(menu.person());
        menu.click(38, 130); // the rows below are gone
        menu.click(38, 168);
        menu.key(GLFW_KEY_DOWN);
        menu.key(GLFW_KEY_RIGHT);
        assertEquals(new MatchSettings(10000, MatchSettings.Difficulty.NORMAL, MatchSettings.Style.BALANCED), menu.settings());
        menu.click(200, 92);
        assertFalse(menu.person());
        menu.click(38, 130);
        assertEquals(MatchSettings.Difficulty.EASY, menu.settings().difficulty());
    }

    private static Neighbour neighbour(int id) {
        return new Neighbour(new UUID(0, id), "N" + id, MatchSettings.Difficulty.EASY, MatchSettings.Style.BOLD, true);
    }

    @Test void whoeverStandsNearbyCanBeAsked() {
        var around = new ArrayList<Neighbour>();
        var menu = new MatchMenu(MatchSettings.DEFAULT, () -> around);
        menu.key(GLFW_KEY_DOWN);
        menu.key(GLFW_KEY_LEFT);
        assertTrue(menu.person(), "nobody is there between the bot and a person");
        for (int i = 0; i < 5; i++) around.add(neighbour(i));
        menu.key(GLFW_KEY_RIGHT);
        assertEquals(neighbour(0), menu.neighbour());
        menu.key(GLFW_KEY_DOWN);
        for (int i = 0; i < 4; i++) menu.key(GLFW_KEY_RIGHT);
        assertEquals(neighbour(4), menu.neighbour(), "also those who do not fit on the board at once");
        menu.click(50, 130);
        assertEquals(neighbour(2), menu.neighbour(), "the first of the three names on show");
        around.removeFirst();
        menu.key(GLFW_KEY_UP);
        assertEquals(neighbour(2), menu.neighbour(), "the same one when others come and go");
        around.clear();
        assertNull(menu.neighbour());
        menu.key(GLFW_KEY_ENTER);
        assertFalse(menu.person());
        assertEquals(MatchSettings.Difficulty.NORMAL, menu.settings().difficulty(),
                "the bot plays when everybody has gone");
    }

    @Test void anInvitationOpensTheMenuWithItsAuthor() {
        var menu = new MatchMenu(MatchSettings.DEFAULT, () -> List.of(neighbour(1), neighbour(2)));
        menu.ask(new UUID(0, 2));
        assertEquals(neighbour(2), menu.neighbour());
        assertEquals(START, menu.key(GLFW_KEY_ENTER));
        menu.key(GLFW_KEY_DOWN);
        menu.key(GLFW_KEY_RIGHT);
        assertNull(menu.neighbour(), "another opponent can still be chosen");
        assertFalse(menu.person());
    }

    @Test void onlyWhatThePlayerHasCanBePlayedFor() {
        var has = new MatchMenu.Means[]{new MatchMenu.Means(true, 20, List.of(DieKind.LUCKY, DieKind.PIE))};
        var around = List.of(neighbour(1), new Neighbour(new UUID(0, 2), "tired", MatchSettings.Difficulty.HARD,
                MatchSettings.Style.BOLD, false));
        var menu = new MatchMenu(MatchSettings.DEFAULT, () -> around, () -> has[0]);
        assertEquals(Stake.NONE, menu.stake(), "nothing against the bot");
        menu.key(GLFW_KEY_DOWN);
        menu.key(GLFW_KEY_RIGHT);
        assertTrue(menu.person());
        menu.key(GLFW_KEY_DOWN);
        for (int i = 0; i < 3; i++) menu.key(GLFW_KEY_RIGHT);
        assertEquals(Stake.of(16, null), menu.stake());
        menu.key(GLFW_KEY_RIGHT);
        assertEquals(Stake.NONE, menu.stake(), "more than that is not there, so it begins anew");
        menu.key(GLFW_KEY_LEFT);
        assertEquals(Stake.of(16, null), menu.stake());
        menu.click(330, 130);
        assertEquals(Stake.of(16, null), menu.stake(), "nor with a click");
        menu.key(GLFW_KEY_DOWN);
        menu.key(GLFW_KEY_LEFT);
        assertEquals(Stake.of(16, DieKind.PIE), menu.stake());
        has[0] = new MatchMenu.Means(true, 9, List.of(DieKind.LUCKY));
        assertEquals(Stake.of(8, null), menu.stake(), "what has been spent since is left out");

        has[0] = new MatchMenu.Means(true, 64, List.of(DieKind.LUCKY));
        menu.ask(new UUID(0, 1));
        assertEquals(Stake.of(4, null), menu.stake(), "a beginner dares no more");
        menu.ask(new UUID(0, 2));
        assertEquals(Stake.NONE, menu.stake(), "enough for today");
        has[0] = new MatchMenu.Means(false, 64, List.of(DieKind.LUCKY));
        menu.ask(new UUID(0, 1));
        assertEquals(Stake.NONE, menu.stake(), "not in this world");
    }

    @Test void anOfferIsAnsweredWithTheSame() {
        var has = new MatchMenu.Means[]{new MatchMenu.Means(true, 20, List.of(DieKind.LUCKY, DieKind.PIE))};
        var menu = new MatchMenu(MatchSettings.DEFAULT, List::of, () -> has[0]);
        var offer = new TableNet.Rival(TableNet.Rival.Phase.INVITED, "host", Optional.empty(), 4000, 0, Stake.of(16, DieKind.ODD));
        assertEquals(Stake.of(16, DieKind.LUCKY), menu.answer(offer.stake()));
        menu.keyNotice(GLFW_KEY_RIGHT, offer);
        assertEquals(Stake.of(16, DieKind.PIE), menu.answer(offer.stake()));
        assertEquals(START, menu.keyNotice(GLFW_KEY_ENTER, offer));
        has[0] = new MatchMenu.Means(true, 20, List.of());
        assertNull(menu.answer(offer.stake()), "a die for a die");
        assertEquals(NONE, menu.keyNotice(GLFW_KEY_ENTER, offer));
        has[0] = new MatchMenu.Means(true, 15, List.of(DieKind.PIE));
        assertEquals(NONE, menu.keyNotice(GLFW_KEY_ENTER, offer), "not enough emeralds");
        assertEquals(LEAVE, menu.keyNotice(GLFW_KEY_ESCAPE, offer));
    }

    @Test void clicksAndKeyboardUseTheSameOptions() {
        var menu = new MatchMenu(MatchSettings.DEFAULT, List::of);
        menu.click(265, 55);
        menu.click(38, 130);
        menu.click(38, 168);
        assertEquals(new MatchSettings(10000, MatchSettings.Difficulty.EASY, MatchSettings.Style.CAUTIOUS), menu.settings());
        assertEquals(NONE, menu.click(22, 220), "nothing has been drawn there yet");
        menu.layOut(47, 60, 97, 50);
        assertEquals(HELP, menu.click(22, 220));
        assertEquals(SETTINGS, menu.click(100, 220));
        assertEquals(START, menu.click(220, 220));
        assertEquals(LEAVE, menu.click(300, 220));
        assertEquals(NONE, menu.click(152, 200));
    }
}
