package dev.farkle.client;

import dev.farkle.game.MatchSettings;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.Locale;

import static org.lwjgl.glfw.GLFW.*;

/** Edits a draft, leaving the previous match untouched until Start. */
final class MatchMenu {
    enum Action { NONE, START, HELP, LEAVE }
    private static final int WIDTH = 300, HEIGHT = 222, STEP = 42;
    private static final String[] ROWS = {"goal", "difficulty", "style"};
    private static final MatchSettings.Difficulty[] LEVELS = MatchSettings.Difficulty.values();
    private static final MatchSettings.Style[] STYLES = MatchSettings.Style.values();
    private static final int[] SIZES = {MatchSettings.TARGETS.size(), LEVELS.length, STYLES.length};
    private final int[] choice;
    private int focus;
    private float scale = 1;
    private int left, top;

    MatchMenu(MatchSettings settings) {
        choice = new int[]{MatchSettings.TARGETS.indexOf(settings.target()),
                settings.difficulty().ordinal(), settings.style().ordinal()};
    }

    MatchSettings settings() {
        return new MatchSettings(MatchSettings.TARGETS.get(choice[0]), LEVELS[choice[1]], STYLES[choice[2]]);
    }

    Action key(int key) {
        switch (key) {
            case GLFW_KEY_ESCAPE -> { return Action.LEAVE; }
            case GLFW_KEY_T -> { return Action.HELP; }
            case GLFW_KEY_ENTER, GLFW_KEY_KP_ENTER -> { return Action.START; }
            case GLFW_KEY_UP, GLFW_KEY_W -> focus = Math.floorMod(focus - 1, 3);
            case GLFW_KEY_DOWN, GLFW_KEY_S, GLFW_KEY_TAB -> focus = (focus + 1) % 3;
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
        return text((row == 1 ? LEVELS[i].name() : STYLES[i].name()).toLowerCase(Locale.ROOT));
    }

    private static boolean inside(double x, double y, int l, int t, int w) {
        return x >= l && x < l + w && y >= t && y < t + 20;
    }

    Action click(double mouseX, double mouseY) {
        double x = (mouseX - left) / scale, y = (mouseY - top) / scale;
        for (int row = 0; row < 3; row++) {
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

    void render(GuiGraphics g, Font font, int width, int height, int guiScale, int mx, int my) {
        int pixels = Math.max(1, (int)(guiScale * Math.min(width / 336f, height / 244f)));
        scale = pixels / (float)guiScale;
        left = Math.round((width - WIDTH * scale) / 2);
        top = Math.round((height - HEIGHT * scale) / 2);
        float x = (mx - left) / scale, y = (my - top) / scale;
        g.fill(0, 0, width, height, 0x81080604);
        g.pose().pushPose();
        g.pose().translate(left, top, 0);
        g.pose().scale(scale, scale, 1);
        FarkleScreen.panel(g, -4, -2, WIDTH + 8, HEIGHT + 4);
        g.fill(-5, -4, WIDTH+5, HEIGHT+4, 0xC217110C);
        g.fill(-5, -5, WIDTH+5, -4, 0xFFAF8849);
        g.fill(-5, HEIGHT+4, WIDTH+5, HEIGHT+5, 0xFFAF8849);
        RulesPages.die(g, 5, 6, 1, 16);
        RulesPages.die(g, WIDTH-21, 6, 5, 16);
        g.pose().pushPose();
        g.pose().scale(2, 2, 1);
        g.drawCenteredString(font, text("title"), WIDTH/4, 3, 0xFFF2E1B0);
        g.pose().popPose();
        for (int row = 0; row < 3; row++) {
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
        g.drawCenteredString(font, text(LEVELS[choice[1]].name().toLowerCase(Locale.ROOT) + "_desc"), 150, 156, FarkleScreen.TEXT);
        g.drawCenteredString(font, text(STYLES[choice[2]].name().toLowerCase(Locale.ROOT) + "_desc"), 150, 168, 0xFFD4C19E);
        button(g, font, text("help"), 2, 183, 74, 0, inside(x, y, 2, 183, 74));
        boolean hasDice = !dev.farkle.DicePouch.atTable(net.minecraft.client.Minecraft.getInstance().player).isEmpty();
        button(g, font, hasDice ? Component.translatable("farkle.pouch.open") : text("start"), 80, 183, 140, 0xFF325A3C, inside(x, y, 80, 183, 140));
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
