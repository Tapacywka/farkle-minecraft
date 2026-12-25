package dev.farkle.client;

import dev.farkle.DicePouch;
import dev.farkle.game.DieKind;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.Stake;
import dev.farkle.table.Neighbour;
import dev.farkle.table.Purse;
import dev.farkle.table.TableNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import static org.lwjgl.glfw.GLFW.*;

/**
 * Edits a draft, leaving the previous match untouched until Start. The opponent is a person, somebody who stands near
 * the table, if there is anyone, or nobody but the game with the chosen skill and style. With the first two one can
 * play for something.
 */
final class MatchMenu {
    private enum Opponent { PERSON, NEARBY, TRAINING }

    /** What a row is about, with the name of its title. */
    private enum Row { GOAL, OPPONENT, NEIGHBOUR, SKILL, STYLE, STAKE, DIE }

    /** What the player could put on the table, and whether that is done here at all. */
    record Means(boolean allowed, int emeralds, List<DieKind> dice) {
        static final Means NONE = new Means(false, 0, List.of());

        /** The place of this die, or -1; also when none has been chosen. */
        int place(@Nullable DieKind die) {
            return die == null ? -1 : dice.indexOf(die);
        }

        static Means now() {
            var player = Minecraft.getInstance().player;
            return player == null ? NONE : new Means(FarkleClient.rules.stakes(), Purse.emeralds(player), Purse.dice(player));
        }
    }

    /** As many names fit beside each other. */
    private static final int NAMES = 3;

    enum Action { NONE, START, HELP, SETTINGS, LEAVE, BACK }

    private static final int WIDTH = 340, MIDDLE = WIDTH / 2, HEIGHT = 251, STEP = 38, BUTTONS = 212;
    private static final MatchSettings.Difficulty[] LEVELS = MatchSettings.Difficulty.values();
    private static final MatchSettings.Style[] STYLES = MatchSettings.Style.values();
    private final Supplier<List<Neighbour>> around;
    private final Supplier<Means> means;
    private Opponent opponent = Opponent.TRAINING;
    private int goal, skill, style, focus;
    /** What the player would like to play for. A smaller sum takes its place where that is too much. */
    private int emeralds;
    private @Nullable DieKind die;
    /** The one who is asked, even when they are out of sight for a moment, and the first name on show. */
    private UUID asked;
    private int firstName;
    private int left, top;
    /** The buttons at the bottom, as they have been drawn last. */
    private ButtonBar bar = ButtonBar.NONE;
    private static final Action[] BAR = {Action.HELP, Action.SETTINGS, Action.START, Action.LEAVE};
    private static final String[] KEYS = {"T", "O", "Enter", "Esc"};
    private static final int NOTICE_BUTTONS = 82;

    /** Without stakes. */
    MatchMenu(MatchSettings settings, Supplier<List<Neighbour>> around) {
        this(settings, around, () -> Means.NONE);
    }

    MatchMenu(MatchSettings settings, Supplier<List<Neighbour>> around, Supplier<Means> means) {
        this.around = around;
        this.means = means;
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

    private List<Row> rows() {
        List<Row> rows = new ArrayList<>(List.of(Row.GOAL, Row.OPPONENT));
        Means has = means.get();
        switch (opponent) {
            case PERSON -> {
                if (has.allowed()) rows.add(Row.STAKE);
                if (has.allowed() && !has.dice().isEmpty()) rows.add(Row.DIE);
            }
            case NEARBY -> {
                rows.add(Row.NEIGHBOUR);
                if (has.allowed()) rows.add(Row.STAKE);
            }
            case TRAINING -> rows.addAll(List.of(Row.SKILL, Row.STYLE));
        }
        return rows;
    }

    private int size(Row row) {
        return switch (row) {
            case GOAL -> MatchSettings.TARGETS.size();
            case OPPONENT -> opponents().size();
            case NEIGHBOUR -> around.get().size();
            case SKILL -> LEVELS.length;
            case STYLE -> STYLES.length;
            case STAKE -> sums().size();
            case DIE -> 1 + means.get().dice().size();
        };
    }

    private int chosen(Row row) {
        return switch (row) {
            case GOAL -> goal;
            case OPPONENT -> opponents().indexOf(opponent);
            case NEIGHBOUR -> place(around.get());
            case SKILL -> skill;
            case STYLE -> style;
            case STAKE -> sum();
            case DIE -> 1 + means.get().place(die);
        };
    }

    private void choose(Row row, int i) {
        switch (row) {
            case GOAL -> goal = i;
            case OPPONENT -> opponent = opponents().get(i);
            case NEIGHBOUR -> asked = around.get().get(i).id();
            case SKILL -> skill = i;
            case STYLE -> style = i;
            case STAKE -> {
                if (affords(i)) emeralds = sums().get(i);
            }
            case DIE -> die = i == 0 ? null : means.get().dice().get(i - 1);
        }
    }

    // With the keys one goes round among what can be had.
    private void turn(Row row, int step) {
        int size = size(row), i = chosen(row);
        do i = Math.floorMod(i + step, size);
        while (row == Row.STAKE && !affords(i));
        choose(row, i);
    }

    // --- stakes ---

    /** What can be played for with the chosen opponent. */
    private List<Integer> sums() {
        Neighbour neighbour = neighbour();
        return neighbour == null ? Stake.SUMS : neighbour.stakes() ? Stake.sums(neighbour.difficulty()) : List.of(0);
    }

    private boolean affords(int i) {
        return sums().get(i) <= means.get().emeralds();
    }

    /** The place of the largest sum that is possible and not more than was wished for. */
    private int sum() {
        int best = 0;
        for (int i = 0; i < sums().size(); i++) if (affords(i) && sums().get(i) <= emeralds) best = i;
        return best;
    }

    /** What the player puts on the table for this match. */
    Stake stake() {
        List<Row> rows = rows();
        return Stake.of(rows.contains(Row.STAKE) ? sums().get(sum()) : 0,
                rows.contains(Row.DIE) && means.get().place(die) >= 0 ? die : null);
    }

    /** What the player answers to this offer, or null when they do not have it. */
    @Nullable Stake answer(Stake offer) {
        Means has = means.get();
        if (offer.emeralds() > has.emeralds() || !offer.dice().isEmpty() && has.dice().isEmpty()) return null;
        return Stake.of(offer.emeralds(), offer.dice().isEmpty() ? null : has.dice().get(Math.max(0, has.place(die))));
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
    private int first(Row row) {
        return row == Row.NEIGHBOUR ? firstName : 0;
    }

    private int shown(Row row) {
        return row == Row.NEIGHBOUR ? Math.min(NAMES, size(row)) : size(row);
    }

    Action key(int key) {
        follow();
        List<Row> rows = rows();
        focus = Math.min(focus, rows.size() - 1);
        switch (key) {
            case GLFW_KEY_ESCAPE -> { return Action.LEAVE; }
            case GLFW_KEY_T -> { return Action.HELP; }
            case GLFW_KEY_O -> { return Action.SETTINGS; }
            case GLFW_KEY_ENTER, GLFW_KEY_KP_ENTER -> { return Action.START; }
            case GLFW_KEY_UP, GLFW_KEY_W -> focus = Math.floorMod(focus - 1, rows.size());
            case GLFW_KEY_DOWN, GLFW_KEY_S, GLFW_KEY_TAB -> focus = (focus + 1) % rows.size();
            case GLFW_KEY_LEFT, GLFW_KEY_A -> turn(rows.get(focus), -1);
            case GLFW_KEY_RIGHT, GLFW_KEY_D -> turn(rows.get(focus), 1);
        }
        return Action.NONE;
    }

    /** Where the button i of n in a row begins, and how wide it is: together they are as wide as the menu. */
    private static int start(int i, int n) {
        return WIDTH * i / n + 2;
    }

    private static int wide(int i, int n) {
        return start(i + 1, n) - start(i, n) - 4;
    }

    private static Component text(String key) {
        return Component.translatable("farkle.setup." + key);
    }

    private static Component named(Enum<?> value) {
        return text(value.name().toLowerCase(Locale.ROOT));
    }

    private Component label(Font font, Row row, int i, int width) {
        return switch (row) {
            case GOAL -> Component.literal(MatchSettings.TARGETS.get(i).toString());
            case OPPONENT -> named(opponents().get(i));
            case NEIGHBOUR -> Component.literal(Hud.shortName(font, around.get().get(i).name(), width - 6));
            case SKILL -> named(LEVELS[i]);
            case STYLE -> named(STYLES[i]);
            case STAKE -> i == 0 ? text("no_stake") : Component.literal(sums().get(i).toString());
            case DIE -> i == 0 ? text("no_die") : Component.empty();
        };
    }

    // The names of the dice are too long for a row of buttons: the title has that of the chosen one.
    private static Component dieTitle(@Nullable DieKind chosen) {
        Component title = text("die");
        return chosen == null ? title : title.copy().append(": ").append(Hud.name(chosen));
    }

    Action click(double mouseX, double mouseY) {
        double x = mouseX - left, y = mouseY - top;
        follow();
        List<Row> rows = rows();
        for (int n = 0; n < rows.size(); n++) {
            Row row = rows.get(n);
            int size = shown(row);
            for (int i = 0; i < size; i++) {
                if (Hud.inside(x, y, start(i, size), 45 + n * STEP, wide(i, size))) {
                    focus = n;
                    choose(row, first(row) + i);
                    return Action.NONE;
                }
            }
        }
        int button = bar.at(x, y, BUTTONS);
        return button < 0 ? Action.NONE : BAR[button];
    }

    /** Finds places for the buttons at the bottom, whose words are this wide. */
    void layOut(int... words) {
        bar = ButtonBar.of(2, WIDTH - 4, words);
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

    /** How far down the buttons of a notice are: below what is played for and the dice to answer with. */
    private int noticeButtons(TableNet.Rival rival) {
        return NOTICE_BUTTONS + (rival.stake().isEmpty() ? 0 : 16) + (asksForDie(rival) ? STEP + 6 : 0);
    }

    /** The one who has been invited has to choose a die of their own to put on the table. */
    private boolean asksForDie(TableNet.Rival rival) {
        return rival.phase() == TableNet.Rival.Phase.INVITED && !rival.stake().dice().isEmpty() && !means.get().dice().isEmpty();
    }

    void renderNotice(GuiGraphics g, Font font, int width, int height, int mx, int my, TableNet.Rival rival) {
        int buttons = noticeButtons(rival);
        frame(g, font, width, height, buttons + 30);
        int x = mx - left, y = my - top;
        String key = rival.phase().name().toLowerCase(Locale.ROOT);
        String name = Hud.shortName(font, rival.name(), 170);
        g.drawCenteredString(font, Component.translatable("farkle.rival." + key, name), MIDDLE, 38, Hud.TEXT);
        g.drawCenteredString(font, Component.translatable("farkle.rival." + key + ".more", rival.target()), MIDDLE, 54, Hud.NOTE);
        if (!rival.stake().isEmpty()) {
            Component title = text("stake").copy().append(":");
            int wide = font.width(title) + 5 + Hud.stakeWidth(font, rival.stake()), at = MIDDLE - wide / 2;
            g.drawString(font, title, at, 69, Hud.GOLD);
            Hud.stake(g, font, rival.stake(), at + font.width(title) + 5, 69);
        }
        if (asksForDie(rival)) {
            List<DieKind> dice = means.get().dice();
            Stake answer = answer(rival.stake());
            DieKind mine = answer == null ? null : answer.dice().getFirst();
            g.drawString(font, dieTitle(mine), 3, 86, Hud.GOLD);
            for (int i = 0; i < dice.size(); i++) {
                int l = start(i, dice.size()), w = wide(i, dice.size());
                Hud.dieButton(g, font, dice.get(i), l, 98, w, dice.get(i) == mine, Hud.inside(x, y, l, 98, w));
            }
        }
        if (rival.phase() == TableNet.Rival.Phase.INVITED) {
            boolean able = answer(rival.stake()) != null;
            Component go = able ? startLabel() : text(rival.stake().emeralds() > means.get().emeralds() ? "no_emeralds" : "no_dice");
            Hud.button(g, font, go, able ? "Enter" : "", able ? Hud.KEY_GAP : 0, 2, buttons, 236, able ? Hud.GO : 0,
                    able && Hud.inside(x, y, 2, buttons, 236));
            Hud.button(g, font, text("leave"), "Esc", Hud.KEY_GAP, 242, buttons, 96, 0, Hud.inside(x, y, 242, buttons, 96));
        } else {
            boolean waiting = rival.phase() == TableNet.Rival.Phase.WAITING;
            Hud.button(g, font, waiting ? Component.translatable("farkle.rival.cancel") : text("leave"), "Esc", Hud.KEY_GAP,
                    100, buttons, 140, 0, Hud.inside(x, y, 100, buttons, 140));
        }
        g.pose().popPose();
    }

    Action clickNotice(double mouseX, double mouseY, TableNet.Rival rival) {
        double x = mouseX - left, y = mouseY - top;
        int buttons = noticeButtons(rival);
        if (asksForDie(rival)) {
            List<DieKind> dice = means.get().dice();
            for (int i = 0; i < dice.size(); i++) {
                if (Hud.inside(x, y, start(i, dice.size()), 98, wide(i, dice.size()))) die = dice.get(i);
            }
        }
        if (rival.phase() == TableNet.Rival.Phase.INVITED) {
            if (Hud.inside(x, y, 2, buttons, 236)) return keyNotice(GLFW_KEY_ENTER, rival);
            return Hud.inside(x, y, 242, buttons, 96) ? Action.LEAVE : Action.NONE;
        }
        return Hud.inside(x, y, 100, buttons, 140) ? keyNotice(GLFW_KEY_ESCAPE, rival) : Action.NONE;
    }

    Action keyNotice(int key, TableNet.Rival rival) {
        if (key == GLFW_KEY_ESCAPE) return rival.phase() == TableNet.Rival.Phase.WAITING ? Action.BACK : Action.LEAVE;
        boolean before = key == GLFW_KEY_LEFT || key == GLFW_KEY_A;
        if (asksForDie(rival) && (before || key == GLFW_KEY_RIGHT || key == GLFW_KEY_D)) {
            List<DieKind> dice = means.get().dice();
            die = dice.get(Math.floorMod(Math.max(0, means.get().place(die)) + (before ? -1 : 1), dice.size()));
        }
        boolean enter = key == GLFW_KEY_ENTER || key == GLFW_KEY_KP_ENTER;
        return enter && rival.phase() == TableNet.Rival.Phase.INVITED && answer(rival.stake()) != null ? Action.START
                : Action.NONE;
    }

    private static Component startLabel() {
        boolean hasDice = !DicePouch.atTable(Minecraft.getInstance().player).isEmpty();
        return hasDice ? Component.translatable("farkle.pouch.open") : text("start");
    }

    void render(GuiGraphics g, Font font, int width, int height, int mx, int my) {
        frame(g, font, width, height, HEIGHT);
        follow();
        List<Row> rows = rows();
        focus = Math.min(focus, rows.size() - 1);
        int x = mx - left, y = my - top;
        Neighbour neighbour = neighbour();
        for (int n = 0; n < rows.size(); n++) {
            Row row = rows.get(n);
            int size = shown(row), ty = 45 + n * STEP;
            Component title = row == Row.DIE ? dieTitle(means.get().place(die) < 0 ? null : die) : named(row);
            g.drawString(font, title, 3, ty - 12, Hud.GOLD);
            int end = WIDTH - 2;
            if (row == Row.STAKE) {
                // What the player has on them at the end of the line.
                Component have = Component.translatable("farkle.setup.have", means.get().emeralds());
                end -= Hud.sumWidth(font, have.getString());
                Hud.sum(g, font, have, end, ty - 12, Hud.NOTE);
                end -= 6;
            }
            if (focus == n) {
                int start = 10 + font.width(title);
                g.fill(start, ty - 9, end, ty - 8, 0x558D753D);
                g.fill(start, ty - 9, start + 28, ty - 8, 0xFFEAC675);
            }
            for (int i = 0; i < size; i++) {
                int l = start(i, size), w = wide(i, size), option = first(row) + i;
                boolean chosen = chosen(row) == option, hover = Hud.inside(x, y, l, ty, w);
                if (row == Row.DIE && option > 0) {
                    Hud.dieButton(g, font, means.get().dice().get(option - 1), l, ty, w, chosen, hover);
                } else if (row == Row.STAKE && option > 0) {
                    boolean affords = affords(option);
                    Hud.sumButton(g, font, sums().get(option), l, ty, w, chosen, affords, affords && hover);
                } else {
                    Hud.button(g, font, label(font, row, option, w), l, ty, w, chosen ? Hud.CHOSEN : 0, hover);
                }
            }
        }
        if (person()) {
            // Below the rows, as many as there are.
            int line = Math.max(136, 45 + (rows.size() - 1) * STEP + 25);
            g.drawCenteredString(font, text("person_desc"), MIDDLE, line, Hud.TEXT);
            g.drawCenteredString(font, text("person_desc2"), MIDDLE, line + 12, Hud.NOTE);
            if (rows.size() < 4) {
                g.drawCenteredString(font, FarkleClient.rules.decision() == 0 ? text("person_desc4")
                        : Component.translatable("farkle.setup.person_desc3", FarkleClient.rules.decision()), MIDDLE, line + 24,
                        Hud.NOTE);
            }
        } else if (neighbour != null) {
            // Their own skill and temper, the same whenever one meets them.
            g.drawCenteredString(font,
                    Component.translatable("farkle.setup.character", Hud.shortName(font, neighbour.name(), 120),
                    named(neighbour.difficulty()), named(neighbour.style())), MIDDLE, 185, Hud.TEXT);
            boolean tired = means.get().allowed() && !neighbour.stakes();
            g.drawCenteredString(font, text(tired ? "has_staked" : neighbour.style().name().toLowerCase(Locale.ROOT) + "_desc"),
                    MIDDLE, 197, Hud.NOTE);
        } else {
            g.drawCenteredString(font, text(LEVELS[skill].name().toLowerCase(Locale.ROOT) + "_desc"), MIDDLE, 185,
                    Hud.TEXT);
            g.drawCenteredString(font, text(STYLES[style].name().toLowerCase(Locale.ROOT) + "_desc"), MIDDLE, 197, Hud.NOTE);
        }
        Component[] words = {text("help"), text("settings"), startLabel(), text("leave")};
        layOut(IntStream.range(0, BAR.length).map(i -> font.width(words[i]) + font.width(KEYS[i])).toArray());
        for (int i = 0; i < BAR.length; i++) {
            Hud.button(g, font, words[i], KEYS[i], bar.gap(), bar.starts()[i], BUTTONS, bar.widths()[i],
                    BAR[i] == Action.START ? Hud.GO : 0, bar.at(x, y, BUTTONS) == i);
        }
        g.drawCenteredString(font, text("controls"), MIDDLE, BUTTONS + 26, 0xFFC1B49D);
        g.pose().popPose();
    }
}
