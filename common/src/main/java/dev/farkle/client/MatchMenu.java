package dev.farkle.client;

import dev.farkle.game.MatchSettings;
import dev.farkle.table.TableNet;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.Locale;

import static org.lwjgl.glfw.GLFW.*;

/** Edits a draft, leaving the previous match untouched until Start. The first of the opponents is a person. */
final class MatchMenu {
    enum Action { NONE, START, HELP, LEAVE, BACK }
    private static final int WIDTH = 300, HEIGHT = 222, STEP = 42;
    private static final String[] ROWS = {"goal", "difficulty", "style"};
    private static final MatchSettings.Difficulty[] LEVELS = MatchSettings.Difficulty.values();
    private static final MatchSettings.Style[] STYLES = MatchSettings.Style.values();
    private static final int[] SIZES = {MatchSettings.TARGETS.size(), LEVELS.length + 1, STYLES.length};
    private final int[] choice;
    private int focus;
    private float scale = 1;
    private int left, top;

    MatchMenu(MatchSettings settings) {
        choice = new int[]{MatchSettings.TARGETS.indexOf(settings.target()),
                settings.difficulty().ordinal() + 1, settings.style().ordinal()};
    }

    MatchSettings settings() {
        return new MatchSettings(MatchSettings.TARGETS.get(choice[0]), LEVELS[person() ? 1 : choice[1] - 1], STYLES[choice[2]]);
    }

    /** The opponent will be another player, so skill and style mean nothing. */
    boolean person() {
        return choice[1] == 0;
    }

    private int rows() {
        return person() ? 2 : 3;
    }

    Action key(int key) {
        switch (key) {
            case GLFW_KEY_ESCAPE -> { return Action.LEAVE; }
            case GLFW_KEY_T -> { return Action.HELP; }
            case GLFW_KEY_ENTER, GLFW_KEY_KP_ENTER -> { return Action.START; }
            case GLFW_KEY_UP, GLFW_KEY_W -> focus = Math.floorMod(focus - 1, rows());
            case GLFW_KEY_DOWN, GLFW_KEY_S, GLFW_KEY_TAB -> focus = (focus + 1) % rows();
            case GLFW_KEY_LEFT, GLFW_KEY_A -> choice[focus] = Math.floorMod(choice[focus] - 1, SIZES[focus]);
            case GLFW_KEY_RIGHT, GLFW_KEY_D -> choice[focus] = (choice[focus] + 1) % SIZES[focus];
        }
        return Action.NONE;
    }

    private static Component text(String key) {
        return Component.translatable("farkle.setup." + key);
    }

    private static Component label(int row, int i) {
        if (row == 0) return Component.literal(MatchSettings.TARGETS.get(i).toString());
        if (row == 1 && i == 0) return text("person");
        return text((row == 1 ? LEVELS[i - 1].name() : STYLES[i].name()).toLowerCase(Locale.ROOT));
    }

    private static boolean inside(double x, double y, int l, int t, int w) {
        return x >= l && x < l + w && y >= t && y < t + 20;
    }

    Action click(double mouseX, double mouseY) {
        double x = (mouseX - left) / scale, y = (mouseY - top) / scale;
        for (int row = 0; row < rows(); row++) {
            int step = WIDTH / SIZES[row];
            for (int i = 0; i < SIZES[row]; i++) {
                if (inside(x, y, i * step + 2, 45 + row * STEP, step - 4)) {
                    focus = row;
                    choice[row] = i;
                    return Action.NONE;
                }
            }
        }
        if (inside(x, y, 2, 183, 74)) return Action.HELP;
        if (inside(x, y, 80, 183, 140)) return Action.START;
        if (inside(x, y, 224, 183, 74)) return Action.LEAVE;
        return Action.NONE;
    }

    // The board both the menu and the notices are drawn on. Leaves the pose scaled for the caller to pop.
    private void frame(GuiGraphics g, Font font, int width, int height, int guiScale, int tall) {
        int pixels = Math.max(1, (int)(guiScale * Math.min(width / 336f, height / 244f)));
        scale = pixels / (float)guiScale;
        left = Math.round((width - WIDTH * scale) / 2);
        top = Math.round((height - tall * scale) / 2);
        g.fill(0, 0, width, height, 0x81080604);
        g.pose().pushPose();
        g.pose().translate(left, top, 0);
        g.pose().scale(scale, scale, 1);
        FarkleScreen.panel(g, -4, -2, WIDTH + 8, tall + 4);
        g.fill(-5, -4, WIDTH+5, tall+4, 0xC217110C);
        g.fill(-5, -5, WIDTH+5, -4, 0xFFAF8849);
        g.fill(-5, tall+4, WIDTH+5, tall+5, 0xFFAF8849);
        RulesPages.die(g, 5, 6, 1, 16);
        RulesPages.die(g, WIDTH-21, 6, 5, 16);
        g.pose().pushPose();
        g.pose().scale(2, 2, 1);
        g.drawCenteredString(font, text("title"), WIDTH/4, 3, 0xFFF2E1B0);
        g.pose().popPose();
    }

    private static final int NOTICE_BUTTONS = 82;

    void renderNotice(GuiGraphics g, Font font, int width, int height, int guiScale, int mx, int my, TableNet.Rival rival) {
        frame(g, font, width, height, guiScale, 112);
        float x = (mx - left) / scale, y = (my - top) / scale;
        String key = rival.phase().name().toLowerCase(Locale.ROOT);
        String name = FarkleScreen.shortName(font, rival.name(), 170);
        g.drawCenteredString(font, Component.translatable("farkle.rival." + key, name), 150, 38, FarkleScreen.TEXT);
        g.drawCenteredString(font, Component.translatable("farkle.rival." + key + ".more", rival.target()), 150, 54, 0xFFD4C19E);
        if (rival.phase() == TableNet.Rival.Phase.INVITED) {
            button(g, font, startLabel(), 2, NOTICE_BUTTONS, 200, 0xFF325A3C, inside(x, y, 2, NOTICE_BUTTONS, 200));
            button(g, font, text("leave"), 210, NOTICE_BUTTONS, 88, 0, inside(x, y, 210, NOTICE_BUTTONS, 88));
        } else {
            boolean waiting = rival.phase() == TableNet.Rival.Phase.WAITING;
            button(g, font, waiting ? Component.translatable("farkle.rival.cancel") : text("leave"), 80, NOTICE_BUTTONS, 140, 0,
                    inside(x, y, 80, NOTICE_BUTTONS, 140));
        }
        g.pose().popPose();
    }

    Action clickNotice(double mouseX, double mouseY, TableNet.Rival rival) {
        double x = (mouseX - left) / scale, y = (mouseY - top) / scale;
        if (rival.phase() == TableNet.Rival.Phase.INVITED) {
            if (inside(x, y, 2, NOTICE_BUTTONS, 200)) return Action.START;
            return inside(x, y, 210, NOTICE_BUTTONS, 88) ? Action.LEAVE : Action.NONE;
        }
        return inside(x, y, 80, NOTICE_BUTTONS, 140) ? keyNotice(GLFW_KEY_ESCAPE, rival) : Action.NONE;
    }

    static Action keyNotice(int key, TableNet.Rival rival) {
        if (key == GLFW_KEY_ESCAPE) return rival.phase() == TableNet.Rival.Phase.WAITING ? Action.BACK : Action.LEAVE;
        boolean enter = key == GLFW_KEY_ENTER || key == GLFW_KEY_KP_ENTER;
        return enter && rival.phase() == TableNet.Rival.Phase.INVITED ? Action.START : Action.NONE;
    }

    private static Component startLabel() {
        boolean hasDice = !dev.farkle.DicePouch.atTable(net.minecraft.client.Minecraft.getInstance().player).isEmpty();
        return hasDice ? Component.translatable("farkle.pouch.open") : text("start");
    }

    void render(GuiGraphics g, Font font, int width, int height, int guiScale, int mx, int my) {
        frame(g, font, width, height, guiScale, HEIGHT);
        float x = (mx - left) / scale, y = (my - top) / scale;
        for (int row = 0; row < rows(); row++) {
            int step = WIDTH / SIZES[row], ty = 45 + row * STEP;
            g.drawString(font, text(ROWS[row]), 3, ty - 12, FarkleScreen.GOLD);
            if (focus == row) {
                int start = 10 + font.width(text(ROWS[row]));
                g.fill(start, ty-9, WIDTH-3, ty-8, 0x558D753D);
                g.fill(start, ty-9, start+28, ty-8, 0xFFEAC675);
            }
            for (int i = 0; i < SIZES[row]; i++) {
                int l = step*i + 2;
                button(g, font, label(row, i), l, ty, step-4, choice[row] == i ? 0xFF745125 : 0,
                        inside(x, y, l, ty, step-4));
            }
        }
        if (person()) {
            g.drawCenteredString(font, text("person_desc"), 150, 133, FarkleScreen.TEXT);
            g.drawCenteredString(font, text("person_desc2"), 150, 145, 0xFFD4C19E);
            g.drawCenteredString(font, Component.translatable("farkle.setup.person_desc3", dev.farkle.game.TableMatch.DECISION_SECONDS), 150, 157, 0xFFD4C19E);
        } else g.drawCenteredString(font, text(LEVELS[choice[1] - 1].name().toLowerCase(Locale.ROOT) + "_desc"), 150, 156, FarkleScreen.TEXT);
        if (!person()) g.drawCenteredString(font, text(STYLES[choice[2]].name().toLowerCase(Locale.ROOT) + "_desc"), 150, 168, 0xFFD4C19E);
        button(g, font, text("help"), 2, 183, 74, 0, inside(x, y, 2, 183, 74));
        button(g, font, startLabel(), 80, 183, 140, 0xFF325A3C, inside(x, y, 80, 183, 140));
        button(g, font, text("leave"), 224, 183, 74, 0, inside(x, y, 224, 183, 74));
        g.drawCenteredString(font, text("controls"), 150, 210, 0xFFC1B49D);
        g.pose().popPose();
    }

    private static void button(GuiGraphics g, Font font, Component label, int x, int y, int w, int fill, boolean hover) {
        int edge = hover ? 0xFFFFF3CE : fill == 0 ? 0xFF635543 : fill == 0xFF325A3C ? 0xFF88B780 : 0xFFEAC675;
        g.fill(x, y, x + w, y + 20, edge);
        g.fill(x+1, y+1, x+w-1, y+19, fill == 0 ? 0xFF2C251E : fill);
        if (hover) g.fill(x+1, y+1, x+w-1, y+19, 0x22FFFFFF);
        g.drawCenteredString(font, label, x+w/2, y+6, FarkleScreen.TEXT);
    }
}
