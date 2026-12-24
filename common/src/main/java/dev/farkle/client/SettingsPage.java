package dev.farkle.client;

import dev.farkle.FarkleConfig;
import dev.farkle.FarkleConfig.Finds;
import dev.farkle.FarkleConfig.Size;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import static org.lwjgl.glfw.GLFW.*;

/** The settings, drawn like the menu of a match: one page for what the player sees and hears, one for the rules of the world. */
final class SettingsPage {
    enum Action { NONE, CLOSE }

    private static final int WIDTH = 396, HEIGHT = 262, LABELS = 180, TOP = 58, STEP = 22, BUTTONS = 226;

    /** One line: its name, what can be chosen and what has been. */
    private record Row(String key, int size, IntFunction<Component> label, IntSupplier chosen, IntConsumer choose) {
        static Row yes(String key, BooleanSupplier now, Consumer<Boolean> set) {
            return new Row(key, 2, i -> text(i == 0 ? "on" : "off"), () -> now.getAsBoolean() ? 0 : 1, i -> set.accept(i == 0));
        }

        static Row numbers(String key, int[] values, IntFunction<Component> label, IntSupplier now, IntConsumer set) {
            return new Row(key, values.length, i -> label.apply(values[i]), () -> FarkleConfig.nearest(values, now.getAsInt()),
                    i -> set.accept(values[i]));
        }

        static <E extends Enum<E>> Row names(String key, E[] values, Supplier<E> now, Consumer<E> set) {
            return new Row(key, values.length, i -> text(values[i].name().toLowerCase(Locale.ROOT)), () -> now.get().ordinal(),
                    i -> set.accept(values[i]));
        }
    }

    private final FarkleConfig config = FarkleConfig.get();
    private final List<Row> own = List.of(
            Row.names("size", Size.values(), () -> config.size, v -> config.size = v),
            Row.numbers("volume", FarkleConfig.VOLUMES, v -> Component.literal(v + "%"), () -> config.volume,
            v -> config.volume = v),
            Row.yes("keys", () -> config.keys, v -> config.keys = v),
            Row.yes("sway", () -> config.sway, v -> config.sway = v),
            Row.yes("help", () -> config.help, v -> config.help = v),
            Row.yes("remember", () -> config.remember, v -> config.remember = v));
    private final List<Row> world = List.of(
            Row.numbers("decision", FarkleConfig.DECISIONS, SettingsPage::seconds, () -> config.decision == 0 ? 1 << 20
            : config.decision,
                    v -> config.decision = v),
            Row.numbers("away", FarkleConfig.RETURNS, SettingsPage::seconds, () -> config.away, v -> config.away = v),
            Row.yes("locals", () -> config.locals, v -> config.locals = v),
            Row.numbers("distance", FarkleConfig.DISTANCES, v -> Component.translatable("farkle.settings.blocks", v),
                    () -> config.distance, v -> config.distance = v),
            Row.names("finds", Finds.values(), () -> config.finds, v -> config.finds = v));
    private boolean rules;
    private int focus, left, top;

    private static Component text(String key) {
        return Component.translatable("farkle.settings." + key);
    }

    private static Component seconds(int value) {
        return value == 0 ? text("unlimited") : value % 60 == 0 ? Component.translatable("farkle.settings.minutes", value / 60)
                : Component.translatable("farkle.settings.seconds", value);
    }

    private List<Row> rows() {
        return rules ? world : own;
    }

    /** The rules of a world belong to its server; without a world the ones for the next are set. */
    private boolean allowed() {
        var game = Minecraft.getInstance();
        return !rules || game.level == null || game.hasSingleplayerServer();
    }

    private void turn(boolean page) {
        rules = page;
        focus = 0;
    }

    private void choose(int row, int i) {
        focus = row;
        if (allowed()) rows().get(row).choose.accept(i);
    }

    /** The settings are written down and hold from now on. */
    private Action close() {
        FarkleConfig.save();
        if (Minecraft.getInstance().hasSingleplayerServer()) FarkleClient.rules = config.rules();
        return Action.CLOSE;
    }

    Action key(int key) {
        List<Row> rows = rows();
        Row row = rows.get(focus);
        switch (key) {
            case GLFW_KEY_ESCAPE, GLFW_KEY_ENTER, GLFW_KEY_KP_ENTER, GLFW_KEY_O -> { return close(); }
            case GLFW_KEY_TAB -> turn(!rules);
            case GLFW_KEY_UP, GLFW_KEY_W -> focus = Math.floorMod(focus - 1, rows.size());
            case GLFW_KEY_DOWN, GLFW_KEY_S -> focus = (focus + 1) % rows.size();
            case GLFW_KEY_LEFT, GLFW_KEY_A -> choose(focus, Math.floorMod(row.chosen.getAsInt() - 1, row.size));
            case GLFW_KEY_RIGHT, GLFW_KEY_D -> choose(focus, (row.chosen.getAsInt() + 1) % row.size);
        }
        return Action.NONE;
    }

    private static boolean inside(double x, double y, int l, int t, int w) {
        return x >= l && x < l + w && y >= t && y < t + 20;
    }

    Action click(double mouseX, double mouseY) {
        double x = mouseX - left, y = mouseY - top;
        for (int i = 0; i < 2; i++) if (inside(x, y, 2 + i * WIDTH / 2, 32, WIDTH / 2 - 4)) turn(i == 1);
        List<Row> rows = rows();
        for (int row = 0; row < rows.size(); row++) {
            int size = rows.get(row).size, step = (WIDTH - LABELS) / size;
            for (int i = 0; i < size; i++) if (inside(x, y, LABELS + i * step, TOP + row * STEP, step - 2)) choose(row, i);
        }
        if (inside(x, y, 20, BUTTONS, 100) && allowed()) config.reset(rules);
        return inside(x, y, 138, BUTTONS, 120) ? close() : Action.NONE;
    }

    void render(GuiGraphics g, Font font, int width, int height, int mx, int my) {
        left = (width - WIDTH) / 2;
        top = Hud.middle(height, HEIGHT);
        int x = mx - left, y = my - top;
        g.fill(0, 0, width, height, 0x81080604);
        g.pose().pushPose();
        g.pose().translate(left, top, 0);
        Hud.menu(g, font, text("title"), WIDTH, HEIGHT, BUTTONS - 4);
        Hud.bar(g, 0, 30, WIDTH, 24);
        for (int i = 0; i < 2; i++) {
            int l = 2 + i * WIDTH / 2, w = WIDTH / 2 - 4;
            Hud.tab(g, font, text(i == 0 ? "own" : "world"), l + w / 2, 38, rules == (i == 1), inside(x, y, l, 32, w));
        }
        List<Row> rows = rows();
        boolean allowed = allowed();
        for (int row = 0; row < rows.size(); row++) {
            Row r = rows.get(row);
            int t = TOP + row * STEP, step = (WIDTH - LABELS) / r.size;
            if (inside(x, y, 0, t, WIDTH)) focus = row;
            g.fill(6, t + 20, WIDTH - 6, t + 21, 0x305C4932);
            if (focus == row) Hud.diamond(g, 3, t + 7);
            Component name = text(r.key);
            g.pose().pushPose();
            float size = Math.min(1, (LABELS - 18f) / font.width(name));
            g.pose().translate(14, t + 10 - 4 * size, 0);
            g.pose().scale(size, size, 1);
            g.drawString(font, name, 0, 0, focus == row ? Hud.BLOOD : Hud.INK, false);
            g.pose().popPose();
            for (int i = 0; i < r.size; i++) {
                int l = LABELS + i * step;
                Hud.option(g, font, r.label.apply(i), l, t, step - 2, r.chosen.getAsInt() == i,
                        allowed && inside(x, y, l, t, step - 2));
            }
        }
        Component note = allowed ? text(rows.get(focus).key + ".more") : text("remote");
        Hud.ink(g, font, note, WIDTH / 2, BUTTONS - 21, allowed ? Hud.FADED : Hud.BLOOD);
        Hud.action(g, font, text("reset"), 20, BUTTONS, 100, false, allowed && inside(x, y, 20, BUTTONS, 100));
        Hud.action(g, font, text("done"), 138, BUTTONS, 120, true, inside(x, y, 138, BUTTONS, 120));
        Hud.controls(g, font, text("controls"), WIDTH / 2, BUTTONS + 24);
        g.pose().popPose();
    }
}
