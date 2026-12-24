package dev.farkle.client;

import dev.farkle.DicePouch;
import dev.farkle.game.MatchSettings;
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
 * the table, if there is anyone, or nobody but the game with the chosen skill and style.
 */
final class MatchMenu {
    private enum Opponent { PERSON, NEARBY, TRAINING }

    /** As many names fit beside each other. */
    private static final int NAMES = 3;

    enum Action { NONE, START, HELP, SETTINGS, LEAVE, BACK }

    private static final int WIDTH = 340, MIDDLE = WIDTH / 2, HEIGHT = 251, STEP = 38, BUTTONS = 212;
    private static final String[] ROWS = {"goal", "opponent", "skill", "style"};
    private static final MatchSettings.Difficulty[] LEVELS = MatchSettings.Difficulty.values();
    private static final MatchSettings.Style[] STYLES = MatchSettings.Style.values();
    private final Supplier<List<Neighbour>> around;
    private Opponent opponent = Opponent.TRAINING;
    private int goal, skill, style, focus;
    /** The one who is asked, even when they are out of sight for a moment, and the first name on show. */
    private UUID asked;
    private int firstName;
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
        return around.get().isEmpty() ? List.of(Opponent.PERSON, Opponent.TRAINING) : List.of(Opponent.values());
    }

    private int rows() {
        return switch (opponent) {
            case PERSON -> 2;
            case NEARBY -> 3;
            case TRAINING -> 4;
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
        if (opponent == Opponent.NEARBY && all.isEmpty()) opponent = Opponent.TRAINING;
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
            case GLFW_KEY_O -> { return Action.SETTINGS; }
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
        return opponent == Opponent.TRAINING ? named(LEVELS[i])
                : Component.literal(Hud.shortName(font, around.get().get(i).name(), width - 6));
    }

    Action click(double mouseX, double mouseY) {
        double x = mouseX - left, y = mouseY - top;
        follow();
        for (int row = 0; row < rows(); row++) {
            int step = WIDTH / shown(row);
            for (int i = 0; i < shown(row); i++) {
                if (Hud.inside(x, y, i * step + 2, 45 + row * STEP, step - 4)) {
                    focus = row;
                    choose(row, first(row) + i);
                    return Action.NONE;
                }
            }
        }
        if (Hud.inside(x, y, 2, BUTTONS, 62)) return Action.HELP;
        if (Hud.inside(x, y, 68, BUTTONS, 78)) return Action.SETTINGS;
        if (Hud.inside(x, y, 150, BUTTONS, 118)) return Action.START;
        if (Hud.inside(x, y, 272, BUTTONS, 66)) return Action.LEAVE;
        return Action.NONE;
    }

    // The board both the menu and the notices are drawn on. Leaves its pose for the caller to pop.
    private void frame(GuiGraphics g, Font font, int width, int height, int tall) {
        left = (width - WIDTH) / 2;
        top = (height - tall) / 2;
        g.fill(0, 0, width, height, 0x81080604);
        g.pose().pushPose();
        g.pose().translate(left, top, 0);
        Hud.board(g, font, text("title"), WIDTH, tall);
    }

    void renderNotice(GuiGraphics g, Font font, int width, int height, int mx, int my, TableNet.Rival rival) {
        frame(g, font, width, height, 112);
        int x = mx - left, y = my - top;
        String key = rival.phase().name().toLowerCase(Locale.ROOT);
        String name = Hud.shortName(font, rival.name(), 170);
        g.drawCenteredString(font, Component.translatable("farkle.rival." + key, name), MIDDLE, 38, Hud.TEXT);
        g.drawCenteredString(font, Component.translatable("farkle.rival." + key + ".more", rival.target()), MIDDLE, 54, Hud.NOTE);
        if (rival.phase() == TableNet.Rival.Phase.INVITED) {
            Hud.button(g, font, startLabel(), 2, NOTICE_BUTTONS, 236, Hud.GO, Hud.inside(x, y, 2, NOTICE_BUTTONS, 236));
            Hud.button(g, font, text("leave"), 242, NOTICE_BUTTONS, 96, 0, Hud.inside(x, y, 242, NOTICE_BUTTONS, 96));
        } else {
            boolean waiting = rival.phase() == TableNet.Rival.Phase.WAITING;
            Hud.button(g, font, waiting ? Component.translatable("farkle.rival.cancel") : text("leave"), 100, NOTICE_BUTTONS, 140,
                    0,
                    Hud.inside(x, y, 100, NOTICE_BUTTONS, 140));
        }
        g.pose().popPose();
    }

    Action clickNotice(double mouseX, double mouseY, TableNet.Rival rival) {
        double x = mouseX - left, y = mouseY - top;
        if (rival.phase() == TableNet.Rival.Phase.INVITED) {
            if (Hud.inside(x, y, 2, NOTICE_BUTTONS, 236)) return Action.START;
            return Hud.inside(x, y, 242, NOTICE_BUTTONS, 96) ? Action.LEAVE : Action.NONE;
        }
        return Hud.inside(x, y, 100, NOTICE_BUTTONS, 140) ? keyNotice(GLFW_KEY_ESCAPE, rival) : Action.NONE;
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

    void render(GuiGraphics g, Font font, int width, int height, int mx, int my) {
        frame(g, font, width, height, HEIGHT);
        follow();
        focus = Math.min(focus, rows() - 1);
        int x = mx - left, y = my - top;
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
                Hud.button(g, font, label(font, row, option, step - 4), l, ty, step - 4, chosen(row) == option ? Hud.CHOSEN : 0,
                        Hud.inside(x, y, l, ty, step - 4));
            }
        }
        if (person()) {
            g.drawCenteredString(font, text("person_desc"), MIDDLE, 136, Hud.TEXT);
            g.drawCenteredString(font, text("person_desc2"), MIDDLE, 148, Hud.NOTE);
            g.drawCenteredString(font, FarkleClient.rules.decision() == 0 ? text("person_desc4")
                    : Component.translatable("farkle.setup.person_desc3", FarkleClient.rules.decision()), MIDDLE, 160,
                    Hud.NOTE);
        } else if (neighbour != null) {
            // Their own skill and temper, the same whenever one meets them.
            g.drawCenteredString(font,
                    Component.translatable("farkle.setup.character", Hud.shortName(font, neighbour.name(), 120),
                    named(neighbour.difficulty()), named(neighbour.style())), MIDDLE, 185, Hud.TEXT);
            g.drawCenteredString(font, text(neighbour.style().name().toLowerCase(Locale.ROOT) + "_desc"), MIDDLE, 197, Hud.NOTE);
        } else {
            g.drawCenteredString(font, text(LEVELS[skill].name().toLowerCase(Locale.ROOT) + "_desc"), MIDDLE, 185,
                    Hud.TEXT);
            g.drawCenteredString(font, text(STYLES[style].name().toLowerCase(Locale.ROOT) + "_desc"), MIDDLE, 197, Hud.NOTE);
        }
        Hud.button(g, font, text("help"), 2, BUTTONS, 62, 0, Hud.inside(x, y, 2, BUTTONS, 62));
        Hud.button(g, font, text("settings"), 68, BUTTONS, 78, 0, Hud.inside(x, y, 68, BUTTONS, 78));
        Hud.button(g, font, startLabel(), 150, BUTTONS, 118, Hud.GO, Hud.inside(x, y, 150, BUTTONS, 118));
        Hud.button(g, font, text("leave"), 272, BUTTONS, 66, 0, Hud.inside(x, y, 272, BUTTONS, 66));
        g.drawCenteredString(font, text("controls"), MIDDLE, BUTTONS + 26, 0xFFC1B49D);
        g.pose().popPose();
    }
}
