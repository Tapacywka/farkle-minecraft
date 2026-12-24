package dev.farkle.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.farkle.FarkleMod;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.Locale;
import java.util.regex.Pattern;

/** What the screens at a table are drawn with: parchment in a carved frame, gold leaf, painted boards, keys and the score. */
final class Hud {
    /** Words on the dark. */
    static final int GOLD = 0xE3BE6B, TEXT = 0xF4EFE3, DIM = 0xB3AA99, OFF = 0x77716A, WARN = 0xFF8A6E;
    /** Words on the parchment. */
    static final int INK = 0x2B2016, FADED = 0x5C4932, BLOOD = 0x8B2417;
    private static final int YOU = 0x7DBBF5, RIVAL = 0xF07A6A, GOAL = 0xF3E2AE;
    /** The score sheet: how high it is and how wide a name may be. */
    static final int SCORE_H = 50, NAME_MAX = 48;
    /** From a column of the score to the line beside it. */
    private static final int GAP = 4;
    /** How far a sheet reaches beyond its content with the frame, and with the battlements of a small one. */
    static final int FRAME = 10, BATTLEMENT = 15;
    private static final int TILE = 16;
    private static final Pattern KEYS = Pattern.compile("(?=\\[)|(?<=])");
    private static final ResourceLocation PARCHMENT = FarkleMod.id("parchment"), CARVED = FarkleMod.id("frame"),
            CORNICE = FarkleMod.id("cornice"), BATTLEMENTS = FarkleMod.id("battlement"), TITLE = FarkleMod.id("title"),
            BAR = FarkleMod.id("bar"), HEADING = FarkleMod.id("heading"), LEAF = FarkleMod.id("leaf"),
            RIBBON = FarkleMod.id("ribbon"), DIAMOND = FarkleMod.id("diamond"), VINE_LEFT = FarkleMod.id("vine_left"),
            VINE_RIGHT = FarkleMod.id("vine_right"), KEYCAP = FarkleMod.id("keycap"), SHADE = FarkleMod.id("shade");

    private Hud() {
    }

    private static void sprite(GuiGraphics g, ResourceLocation name, int x, int y, int w, int h) {
        RenderSystem.enableBlend();
        g.blitSprite(name, x, y, w, h);
        RenderSystem.disableBlend();
    }

    /** The soft dark behind words that have no sheet. */
    static void shade(GuiGraphics g, int x, int y, int w, int h) {
        sprite(g, SHADE, x - 15, y - 15, w + 30, h + 30);
    }

    static void diamond(GuiGraphics g, int x, int y) {
        sprite(g, DIAMOND, x, y, 7, 7);
    }

    static String capitals(Component text) {
        return text.getString().toUpperCase(Locale.ROOT);
    }

    // --- sheets ---

    /** The least width of a sheet, from this one on, whose frame is made of whole battlements. */
    static int sheetWidth(int least) {
        return (least + 2 * FRAME + TILE - 1) / TILE * TILE - 2 * FRAME;
    }

    /** Parchment in a carved frame, w by h inside, with its corner at the origin of the pose. */
    private static void sheet(GuiGraphics g, int w, int h, boolean tall) {
        sprite(g, PARCHMENT, -2, -2, w + 4, h + 4);
        sprite(g, CARVED, -FRAME, -FRAME, w + 2 * FRAME, h + 2 * FRAME);
        for (int x = -FRAME; x < w + FRAME; x += TILE) {
            if (tall) sprite(g, CORNICE, x, -26, TILE, 18);
            else sprite(g, BATTLEMENTS, x, -BATTLEMENT, TILE, 6);
        }
    }

    /** Where the content of a menu begins, so that it stands in the middle together with its frame. */
    static int middle(int height, int tall) {
        return (height - tall + 16) / 2;
    }

    /** A small sheet for a remark. */
    static void note(GuiGraphics g, int w, int h) {
        sheet(g, w, h, false);
    }

    /** The sheet of a menu: its title above and a dark board for what can be done from {@code bar} down. */
    static void menu(GuiGraphics g, Font font, Component title, int w, int h, int bar) {
        sheet(g, w, h, true);
        sprite(g, TITLE, 0, 0, w, 24);
        String name = capitals(title);
        title(g, font, name, w / 2, 5);
        diamond(g, w / 2 - font.width(name) - 17, 9);
        diamond(g, w / 2 + font.width(name) + 10, 9);
        sprite(g, BAR, 0, bar, w, h - bar);
    }

    private static void title(GuiGraphics g, Font font, String name, int middle, int y) {
        g.pose().pushPose();
        g.pose().translate(middle, y, 0);
        g.pose().scale(2, 2, 1);
        g.drawCenteredString(font, name, 0, 0, GOLD);
        g.pose().popPose();
    }

    /** A title between two vines. */
    static void chapter(GuiGraphics g, Font font, Component text, int middle, int y) {
        String name = capitals(text);
        title(g, font, name, middle, y);
        sprite(g, VINE_LEFT, middle - font.width(name) - 58, y + 3, 48, 10);
        sprite(g, VINE_RIGHT, middle + font.width(name) + 10, y + 3, 48, 10);
    }

    static void bar(GuiGraphics g, int x, int y, int w, int h) {
        sprite(g, BAR, x, y, w, h);
    }

    /** The name of a page on a dark board. The open one is white between two diamonds. */
    static void tab(GuiGraphics g, Font font, Component text, int middle, int y, boolean open, boolean hover) {
        String name = capitals(text);
        g.drawCenteredString(font, name, middle, y, open ? 0xFFFFFF : hover ? 0xFFE9A8 : GOLD);
        if (!open) return;
        diamond(g, middle - font.width(name) / 2 - 14, y);
        diamond(g, middle + font.width(name) / 2 + 7, y);
    }

    /** A painted band with the name of what can be chosen below it. */
    static void heading(GuiGraphics g, Font font, Component text, int x, int y, int w, boolean focused) {
        sprite(g, HEADING, x, y, w, 11);
        if (focused) diamond(g, x + 7, y + 2);
        g.drawString(font, capitals(text), x + (focused ? 18 : 8), y + 2, focused ? 0xFFE9A8 : TEXT);
    }

    /** Words in ink around the middle. */
    static void ink(GuiGraphics g, Font font, Component text, int middle, int y, int color) {
        g.drawString(font, text, middle - font.width(text) / 2, y, color, false);
    }

    /** Something to choose on the parchment, 20 high. Gold leaf lies on what has been chosen. */
    static void option(GuiGraphics g, Font font, Component label, int x, int y, int w, boolean chosen, boolean hover) {
        if (chosen || hover) {
            g.setColor(1, 1, 1, chosen ? 1 : .4f);
            sprite(g, LEAF, x, y, w, 20);
            g.setColor(1, 1, 1, 1);
        }
        int wide = font.width(label);
        fit(g, x + w / 2f, y + 10, wide, w - 8);
        g.drawString(font, label, -wide / 2, -4, chosen || hover ? INK : FADED, false);
        g.pose().popPose();
    }

    /** Something to do on the dark board, 20 high. The main thing is written on a ribbon. */
    static void action(GuiGraphics g, Font font, Component label, int x, int y, int w, boolean main, boolean hover) {
        String text = label.getString();
        if (main) {
            float light = hover ? 1.13f : 1;
            g.setColor(light, light, light, 1);
            sprite(g, RIBBON, x, y, w, 20);
            g.setColor(1, 1, 1, 1);
        } else if (hover) sprite(g, LEAF, x, y, w, 20);
        int wide = keysWidth(font, text);
        fit(g, x + w / 2f, y + 10, wide, w - (main ? 14 : 4));
        keys(g, font, text, -wide / 2, -4, main || hover ? INK : TEXT, !main && !hover);
        g.pose().popPose();
    }

    // Moves to the middle of a place and makes what is too wide for it smaller. The caller pops the pose.
    private static void fit(GuiGraphics g, float x, float y, int wide, int room) {
        float size = Math.min(1, room / (float) Math.max(1, wide));
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(size, size, 1);
    }

    // --- keys ---

    static int capWidth(Font font, String key) {
        return Math.max(12, font.width(key) + 7);
    }

    /** A key, 12 high. */
    static void cap(GuiGraphics g, Font font, String key, int x, int y, boolean enabled) {
        int width = capWidth(font, key);
        if (!enabled) g.setColor(.5f, .5f, .5f, 1);
        sprite(g, KEYCAP, x, y, width, 12);
        if (!enabled) g.setColor(1, 1, 1, 1);
        g.drawString(font, key, x + (width - font.width(key) + 1) / 2, y + 2, 0x2A2520, false);
    }

    /** How wide words are when every key in brackets is drawn as one. */
    static int keysWidth(Font font, String text) {
        int width = 0;
        for (String part : KEYS.split(text)) {
            width += part.startsWith("[") ? capWidth(font, part.substring(1, part.length() - 1)) : font.width(part);
        }
        return width;
    }

    static void keys(GuiGraphics g, Font font, String text, int x, int y, int color, boolean shadow) {
        for (String part : KEYS.split(text)) {
            if (part.startsWith("[")) {
                String key = part.substring(1, part.length() - 1);
                cap(g, font, key, x, y - 2, true);
                x += capWidth(font, key);
            } else {
                g.drawString(font, part, x, y, color, shadow);
                x += font.width(part);
            }
        }
    }

    /** The keys of a menu that have no button, small and pale at its lower edge. */
    static void controls(GuiGraphics g, Font font, Component text, int middle, int y) {
        keys(g, font, text.getString(), middle - keysWidth(font, text.getString()) / 2, y, DIM, true);
    }

    /** One line of words and keys around the middle of the screen. */
    static void line(GuiGraphics g, Font font, Component text, int width, int y) {
        int wide = keysWidth(font, text.getString());
        fit(g, width / 2f, y + 4, wide, width - 12);
        shade(g, -wide / 2, -4, wide, 8);
        keys(g, font, text.getString(), -wide / 2, -4, TEXT, true);
        g.pose().popPose();
    }

    /** The same for words with a name in them. */
    static void words(GuiGraphics g, Font font, Component text, int width, int y) {
        int wide = font.width(text);
        fit(g, width / 2f, y + 4, wide, width - 12);
        shade(g, -wide / 2, -4, wide, 8);
        g.drawString(font, text, -wide / 2, -4, TEXT);
        g.pose().popPose();
    }

    // --- dice ---

    /**
     * White corners around the die under the pointer, an emerald check on a chosen one.
     *
     * @param r from the middle of the die to the corners
     * @param p how large a pixel of the mark is
     */
    static void marker(GuiGraphics g, int x, int y, int r, int p, boolean selected, boolean hovered) {
        if (hovered) {
            for (int i = 0; i < 4; i++) {
                int a = (i & 1) == 0 ? x - r : x + r - 4 * p;
                int b = (i & 2) == 0 ? y - r : y + r - 4 * p;
                int u = (i & 1) == 0 ? a : a + 3 * p;
                int v = (i & 2) == 0 ? b : b + 3 * p;
                g.fill(a - p, v - p, a + 5 * p, v + 2 * p, 0xBC21160E);
                g.fill(u - p, b - p, u + 2 * p, b + 5 * p, 0xBC21160E);
                g.fill(a, v, a + 4 * p, v + p, 0xFFFFF8D9);
                g.fill(u, b, u + p, b + 4 * p, 0xFFFFF8D9);
            }
        }
        if (selected) {
            int a = x + r - 6 * p, b = y - r - p;
            g.fill(a, b - p, a + 7 * p, b + 6 * p, 0xFF132D23);
            g.fill(a - p, b, a + 8 * p, b + 5 * p, 0xFF132D23);
            g.fill(a, b, a + 7 * p, b + 5 * p, 0xFF14714D);
            for (int i = 0; i < 5; i++) {
                int v = b + (3 - Math.abs(i - 1)) * p;
                g.fill(a + (1 + i) * p, v, a + (2 + i) * p, v + p, 0xFFBDFFBC);
            }
        }
    }

    // --- the score ---

    static String shortName(Font font, String name, int max) {
        return font.width(name) <= max ? name : font.plainSubstrByWidth(name, max - font.width("...")) + "...";
    }

    static String botName() {
        return Component.translatable("farkle.col.bot").getString();
    }

    private static int[] scoreColumns(Font font, String name, String rival, int nameMax) {
        int middle = Math.max(Math.max(font.width("10000"), font.width(Component.translatable("farkle.col.goal"))),
                Math.max(font.width(Component.translatable("farkle.row.turn")),
                font.width(Component.translatable("farkle.row.selected"))));
        return new int[]{Math.max(30, font.width(shortName(font, name, nameMax))), middle,
                Math.max(30, font.width(shortName(font, rival, nameMax)))};
    }

    /** With the longest names. */
    static int scoreWidth(Font font) {
        return 2 * (NAME_MAX - 30) + scoreWidth(font, "", "", NAME_MAX);
    }

    static int scoreWidth(Font font, String name, String rival, int nameMax) {
        int[] w = scoreColumns(font, name, rival, nameMax);
        return w[0] + w[1] + w[2] + 4 * GAP + 2;
    }

    /**
     * The score: player | goal | opponent; rows: scored, this turn, selected. Two thin lines stand between the columns, and
     * the numbers of both players lean against them. Also drawn on the help page.
     * Returns the x of the player's numbers.
     */
    static int scoreTable(GuiGraphics g, Font font, int left, int top, String name, String rival, int nameMax, int goal,
                          int scoredYou, int scoredBot, int turnYou, int turnBot, int selectedYou, int selectedBot) {
        int[] w = scoreColumns(font, name, rival, nameMax);
        int own = left + w[0], first = own + GAP, middle = first + 1 + GAP + w[1] / 2, second = first + 1 + 2 * GAP + w[1];
        int other = second + 1 + GAP;
        String[] mine = {shortName(font, name, nameMax), "" + scoredYou, "" + turnYou, "" + selectedYou};
        String[] theirs = {shortName(font, rival, nameMax), "" + scoredBot, "" + turnBot, "" + selectedBot};
        Component[] words = {Component.translatable("farkle.col.goal"), Component.literal("" + goal),
                Component.translatable("farkle.row.turn"), Component.translatable("farkle.row.selected")};
        for (int row = 0; row < 4; row++) {
            int y = top + (row == 0 ? 0 : 5 + 12 * row);
            g.drawString(font, mine[row], own - font.width(mine[row]), y, row == 0 ? GOLD : row == 1 ? YOU : TEXT);
            g.drawCenteredString(font, words[row], middle, y, row == 0 ? GOLD : row == 1 ? GOAL : DIM);
            g.drawString(font, theirs[row], other, y, row == 0 ? GOLD : row == 1 ? RIVAL : TEXT);
        }
        g.fill(first, top, first + 1, top + SCORE_H, 0x70F4EFE3);
        g.fill(second, top, second + 1, top + SCORE_H, 0x70F4EFE3);
        return own - font.width(mine[3]) / 2;
    }
}
