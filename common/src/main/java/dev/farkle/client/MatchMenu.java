package dev.farkle.client;

import dev.farkle.DicePouch;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.TableMatch;
import dev.farkle.table.Neighbour;
import dev.farkle.table.TableNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;

import static org.lwjgl.glfw.GLFW.*;

/**
 * Edits a draft, leaving the previous match untouched until Start. The opponent is a person, somebody who stands near
 * the table, if there is anyone, or the stranger with the chosen skill and style.
 */
final class MatchMenu {
    private enum Opponent { PERSON, NEARBY, STRANGER }

    /** As many names fit beside each other. */
    private static final int NAMES = 3;

    enum Action { NONE, START, HELP, LEAVE, BACK }

    private static final int WIDTH = 300, HEIGHT = 251, STEP = 38, BUTTONS = 212;
    private static final String[] ROWS = {"goal", "opponent", "skill", "style"};
    private static final MatchSettings.Difficulty[] LEVELS = MatchSettings.Difficulty.values();
    private static final MatchSettings.Style[] STYLES = MatchSettings.Style.values();
    private final Supplier<List<Neighbour>> around;
    private Opponent opponent = Opponent.STRANGER;
    private int goal, skill, style, focus;
    /** The one who is asked, even when they are out of sight for a moment, and the first name on show. */
    private UUID asked;
    private int firstName;
    private float scale = 1;
    private int left, top;
    private static final int NOTICE_BUTTONS = 82;

    MatchMenu(MatchSettings settings, Supplier<List<Neighbour>> around) {
        this.around = around;
        goal = MatchSettings.TARGETS.indexOf(settings.target());
        skill = settings.difficulty().ordinal();
        style = settings.style().ordinal();
    }

    MatchSettings settings() {
        return new MatchSettings(MatchSettings.TARGETS.get(goal), LEVELS[skill], STYLES[style]);
    }

    /** The opponent will be another player. */
    boolean person() {
        return opponent == Opponent.PERSON;
    }

    /** The one who will be asked to play, or null when the opponent is another player or the bot. */
    @Nullable Neighbour neighbour() {
        List<Neighbour> all = around.get();
        if (opponent != Opponent.NEARBY || all.isEmpty()) return null;
        return all.get(place(all));
    }

    private int place(List<Neighbour> all) {
        for (int i = 0; i < all.size(); i++) if (all.get(i).id().equals(asked)) return i;
        return 0;
    }

    /** Somebody has offered a match: the menu opens with them. */
    void ask(UUID neighbour) {
        asked = neighbour;
        opponent = Opponent.NEARBY;
    }

    private List<Opponent> opponents() {
        return around.get().isEmpty() ? List.of(Opponent.PERSON, Opponent.STRANGER) : List.of(Opponent.values());
    }

    private int rows() {
        return switch (opponent) {
            case PERSON -> 2;
            case NEARBY -> 3;
            case STRANGER -> 4;
        };
    }

    private int size(int row) {
        return row == 0 ? MatchSettings.TARGETS.size() : row == 1 ? opponents().size() : row == 3 ? STYLES.length
                : opponent == Opponent.NEARBY ? around.get().size() : LEVELS.length;
    }

    private int chosen(int row) {
        return row == 0 ? goal : row == 1 ? opponents().indexOf(opponent) : row == 3 ? style
                : opponent == Opponent.NEARBY ? place(around.get()) : skill;
    }

    private void choose(int row, int i) {
        switch (row) {
            case 0 -> goal = i;
            case 1 -> opponent = opponents().get(i);
            case 2 -> {
                if (opponent == Opponent.NEARBY) asked = around.get().get(i).id();
                else skill = i;
            }
            default -> style = i;
        }
    }

    // Whoever was chosen may have gone away since.
    private void follow() {
        List<Neighbour> all = around.get();
        if (opponent == Opponent.NEARBY && all.isEmpty()) opponent = Opponent.STRANGER;
        if (opponent != Opponent.NEARBY) return;
        int at = place(all);
        if (asked == null) asked = all.get(at).id();
        firstName = Math.clamp(firstName, Math.max(0, at - NAMES + 1), at);
        firstName = Math.clamp(firstName, 0, Math.max(0, all.size() - NAMES));
    }

    /** The first of the buttons of this row that are on show, and how many are. */
    private int first(int row) {
        return row == 2 && opponent == Opponent.NEARBY ? firstName : 0;
    }

    private int shown(int row) {
        return row == 2 && opponent == Opponent.NEARBY ? Math.min(NAMES, size(row)) : size(row);
    }

    Action key(int key) {
        follow();
        switch (key) {
            case GLFW_KEY_ESCAPE -> { return Action.LEAVE; }
            case GLFW_KEY_T -> { return Action.HELP; }
            case GLFW_KEY_ENTER, GLFW_KEY_KP_ENTER -> { return Action.START; }
            case GLFW_KEY_UP, GLFW_KEY_W -> focus = Math.floorMod(focus - 1, rows());
            case GLFW_KEY_DOWN, GLFW_KEY_S, GLFW_KEY_TAB -> focus = (focus + 1) % rows();
            case GLFW_KEY_LEFT, GLFW_KEY_A -> choose(focus, Math.floorMod(chosen(focus) - 1, size(focus)));
            case GLFW_KEY_RIGHT, GLFW_KEY_D -> choose(focus, (chosen(focus) + 1) % size(focus));
        }
        return Action.NONE;
    }

    private static Component text(String key) {
        return Component.translatable("farkle.setup." + key);
    }

    private static Component named(Enum<?> value) {
        return text(value.name().toLowerCase(Locale.ROOT));
    }

    private Component label(Font font, int row, int i, int width) {
        if (row == 0) return Component.literal(MatchSettings.TARGETS.get(i).toString());
        if (row == 1) return named(opponents().get(i));
        if (row == 3) return named(STYLES[i]);
        return opponent == Opponent.STRANGER ? named(LEVELS[i])
                : Component.literal(Hud.shortName(font, around.get().get(i).name(), width - 6));
    }

    private static boolean inside(double x, double y, int l, int t, int w) {
        return x >= l && x < l + w && y >= t && y < t + 20;
    }

    Action click(double mouseX, double mouseY) {
        double x = (mouseX - left) / scale, y = (mouseY - top) / scale;
        follow();
        for (int row = 0; row < rows(); row++) {
            int step = WIDTH / shown(row);
            for (int i = 0; i < shown(row); i++) {
                if (inside(x, y, i * step + 2, 45 + row * STEP, step - 4)) {
                    focus = row;
                    choose(row, first(row) + i);
                    return Action.NONE;
                }
            }
        }
        if (inside(x, y, 2, BUTTONS, 74)) return Action.HELP;
        if (inside(x, y, 80, BUTTONS, 140)) return Action.START;
        if (inside(x, y, 224, BUTTONS, 74)) return Action.LEAVE;
        return Action.NONE;
    }

    // The board both the menu and the notices are drawn on. Leaves the pose scaled for the caller to pop.
    private void frame(GuiGraphics g, Font font, int width, int height, int guiScale, int tall) {
        int pixels = Math.max(1, (int) (guiScale * Math.min(width / 336f, height / (HEIGHT + 11f))));
        scale = pixels / (float) guiScale;
        left = Math.round((width - WIDTH * scale) / 2);
        top = Math.round((height - tall * scale) / 2);
        g.fill(0, 0, width, height, 0x81080604);
        g.pose().pushPose();
        g.pose().translate(left, top, 0);
        g.pose().scale(scale, scale, 1);
        Hud.panel(g, -4, -2, WIDTH + 8, tall + 4);
        g.fill(-5, -4, WIDTH + 5, tall + 4, 0xC217110C);
        g.fill(-5, -5, WIDTH + 5, -4, 0xFFAF8849);
        g.fill(-5, tall + 4, WIDTH + 5, tall + 5, 0xFFAF8849);
        RulesPages.die(g, 5, 6, 1, 16);
        RulesPages.die(g, WIDTH - 21, 6, 5, 16);
        g.pose().pushPose();
        g.pose().scale(2, 2, 1);
        g.drawCenteredString(font, text("title"), WIDTH / 4, 3, 0xFFF2E1B0);
        g.pose().popPose();
    }

    void renderNotice(GuiGraphics g, Font font, int width, int height, int guiScale, int mx, int my, TableNet.Rival rival) {
        frame(g, font, width, height, guiScale, 112);
        float x = (mx - left) / scale, y = (my - top) / scale;
        String key = rival.phase().name().toLowerCase(Locale.ROOT);
        String name = Hud.shortName(font, rival.name(), 170);
        g.drawCenteredString(font, Component.translatable("farkle.rival." + key, name), 150, 38, Hud.TEXT);
        g.drawCenteredString(font, Component.translatable("farkle.rival." + key + ".more", rival.target()), 150, 54, Hud.NOTE);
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
        boolean hasDice = !DicePouch.atTable(Minecraft.getInstance().player).isEmpty();
        return hasDice ? Component.translatable("farkle.pouch.open") : text("start");
    }

    void render(GuiGraphics g, Font font, int width, int height, int guiScale, int mx, int my) {
        frame(g, font, width, height, guiScale, HEIGHT);
        follow();
        focus = Math.min(focus, rows() - 1);
        float x = (mx - left) / scale, y = (my - top) / scale;
        Neighbour neighbour = neighbour();
        for (int row = 0; row < rows(); row++) {
            int step = WIDTH / shown(row), ty = 45 + row * STEP;
            Component title = text(row == 2 && neighbour != null ? "neighbour" : ROWS[row]);
            g.drawString(font, title, 3, ty - 12, Hud.GOLD);
            if (focus == row) {
                int start = 10 + font.width(title);
                g.fill(start, ty - 9, WIDTH - 3, ty - 8, 0x558D753D);
                g.fill(start, ty - 9, start + 28, ty - 8, 0xFFEAC675);
            }
            for (int i = 0; i < shown(row); i++) {
                int l = step * i + 2, option = first(row) + i;
                button(g, font, label(font, row, option, step - 4), l, ty, step - 4, chosen(row) == option ? 0xFF745125 : 0,
                        inside(x, y, l, ty, step - 4));
            }
        }
        if (person()) {
            g.drawCenteredString(font, text("person_desc"), 150, 136, Hud.TEXT);
            g.drawCenteredString(font, text("person_desc2"), 150, 148, Hud.NOTE);
            g.drawCenteredString(font, Component.translatable("farkle.setup.person_desc3", TableMatch.DECISION_SECONDS), 150, 160,
                    Hud.NOTE);
        } else if (neighbour != null) {
            // Their own skill and temper, the same whenever one meets them.
            g.drawCenteredString(font,
                    Component.translatable("farkle.setup.character", Hud.shortName(font, neighbour.name(), 120),
                    named(neighbour.difficulty()), named(neighbour.style())), 150, 185, Hud.TEXT);
            g.drawCenteredString(font, text(neighbour.style().name().toLowerCase(Locale.ROOT) + "_desc"), 150, 197, Hud.NOTE);
        } else {
            g.drawCenteredString(font, text(LEVELS[skill].name().toLowerCase(Locale.ROOT) + "_desc"), 150, 185,
                    Hud.TEXT);
            g.drawCenteredString(font, text(STYLES[style].name().toLowerCase(Locale.ROOT) + "_desc"), 150, 197, Hud.NOTE);
        }
        button(g, font, text("help"), 2, BUTTONS, 74, 0, inside(x, y, 2, BUTTONS, 74));
        button(g, font, startLabel(), 80, BUTTONS, 140, 0xFF325A3C, inside(x, y, 80, BUTTONS, 140));
        button(g, font, text("leave"), 224, BUTTONS, 74, 0, inside(x, y, 224, BUTTONS, 74));
        g.drawCenteredString(font, text("controls"), 150, BUTTONS + 26, 0xFFC1B49D);
        g.pose().popPose();
    }

    private static void button(GuiGraphics g, Font font, Component label, int x, int y, int w, int fill, boolean hover) {
        int edge = hover ? 0xFFFFF3CE : fill == 0 ? 0xFF635543 : fill == 0xFF325A3C ? 0xFF88B780 : 0xFFEAC675;
        g.fill(x, y, x + w, y + 20, edge);
        g.fill(x + 1, y + 1, x + w - 1, y + 19, fill == 0 ? 0xFF2C251E : fill);
        if (hover) g.fill(x + 1, y + 1, x + w - 1, y + 19, 0x22FFFFFF);
        g.drawCenteredString(font, label, x + w / 2, y + 6, Hud.TEXT);
    }
}
