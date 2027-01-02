package dev.farkle.client;

import dev.farkle.FarkleMod;
import dev.farkle.game.DieKind;
import dev.farkle.game.Stake;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** What the screens at a table are drawn with: colours, backings, marks and the score sheet. */
final class Hud {
    static final int GOLD = 0xE6C47A, TEXT = 0xEDE6D6, DIM = 0x9A9284, OFF = 0x6E6A64, WARN = 0xFF9478;
    /** Second lines and explanations. */
    static final int NOTE = 0xD4C19E;
    /** What fills the button that has been chosen, and the one that goes on. */
    static final int CHOSEN = 0xFF745125, GO = 0xFF325A3C;
    private static final int YOU = 0x6CCBFF, RIVAL = 0xFF7A66;
    /** The score sheet: how high it is and how wide a name may be. */
    static final int SCORE_H = 50, NAME_MAX = 48, RIVAL_MAX = 60;
    /** The stone in the picture of an emerald, 12 pixels high like the dice: its width and where it begins. */
    private static final int GEM = 10, GEM_LEFT = 3, GEM_TOP = 2;
    /** On both sides of an emerald, and between two dice. */
    private static final int GAP = 4;
    /** Between what a button does and its key. */
    static final int KEY_GAP = 6;
    private static final Identifier PANEL = FarkleMod.id("hud_panel");

    private Hud() {
    }

    static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        panel(g, x, y, w, h, 1);
    }

    /** @param seen 0 = not at all, 1 = all of it */
    static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h, float seen) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, PANEL, x - 10, y - 8, w + 20, h + 16, seen);
    }

    static void text(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int color) {
        text(g, font, text.getVisualOrderText(), x, y, color);
    }

    static void text(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color) {
        g.text(font, text, x, y, solid(color));
    }

    static void text(GuiGraphicsExtractor g, Font font, FormattedCharSequence text, int x, int y, int color) {
        g.text(font, text, x, y, solid(color));
    }

    static void centered(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int color) {
        g.centeredText(font, text, x, y, solid(color));
    }

    static void centered(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color) {
        g.centeredText(font, text, x, y, solid(color));
    }

    // A colour that says nothing about it is not transparent.
    private static int solid(int color) {
        return ARGB.alpha(color) < 4 ? ARGB.opaque(color) : color;
    }

    /**
     * White corners around the die under the pointer, an emerald check on a chosen one.
     *
     * @param r from the middle of the die to the corners
     * @param p how large a pixel of the mark is
     */
    static void marker(GuiGraphicsExtractor g, int x, int y, int r, int p, boolean selected, boolean hovered) {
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

    static void line(GuiGraphicsExtractor g, Font font, Component text, int width, int y) {
        float scale = Math.min(1f, (width - 12f) / Math.max(1, font.width(text)));
        g.pose().pushMatrix();
        g.pose().translate(width / 2f, y);
        g.pose().scale(scale, scale);
        int half = font.width(text) / 2 + 5;
        g.fill(-half, -3, half, 11, 0x990c0906);
        Hud.centered(g, font, text, 0, 0, TEXT);
        g.pose().popMatrix();
    }

    static void button(GuiGraphicsExtractor g, Font font, Component label, int x, int y, int w, int fill, boolean hover) {
        button(g, font, label, "", 0, x, y, w, fill, hover);
    }

    /**
     * What a button does and the key for it, together in its middle.
     *
     * @param gap how far the key is from the words
     */
    static void button(GuiGraphicsExtractor g, Font font, Component label, String key, int gap, int x, int y, int w, int fill,
            boolean hover) {
        int edge = hover ? 0xFFFFF3CE : fill == 0 ? 0xFF635543 : fill == GO ? 0xFF88B780 : 0xFFEAC675;
        g.fill(x, y, x + w, y + 20, edge);
        g.fill(x + 1, y + 1, x + w - 1, y + 19, fill == 0 ? 0xFF2C251E : fill);
        if (hover) g.fill(x + 1, y + 1, x + w - 1, y + 19, 0x22FFFFFF);
        int words = font.width(label) + gap, wide = words + font.width(key);
        float size = Math.min(1, (w - 6f) / Math.max(1, wide));
        g.pose().pushMatrix();
        g.pose().translate(x + (w - wide * size) / 2, y + 10 - 4 * size);
        g.pose().scale(size, size);
        Hud.text(g, font, label, 0, 0, TEXT);
        Hud.text(g, font, key, words, 0, TEXT);
        g.pose().popMatrix();
    }

    /** The face of a die in the middle of a button. */
    static void dieButton(GuiGraphicsExtractor g, Font font, DieKind kind, int x, int y, int w, boolean chosen, boolean hover) {
        button(g, font, Component.empty(), x, y, w, chosen ? CHOSEN : 0, hover);
        g.pose().pushMatrix();
        g.pose().translate(x + (w - 12) / 2f, y + 4);
        RulesPages.die(g, kind, 0, 0, 1, 12);
        g.pose().popMatrix();
    }

    /** A button for this many emeralds. */
    static void sumButton(GuiGraphicsExtractor g, Font font, int emeralds, int x, int y, int w, boolean chosen, boolean affords,
            boolean hover) {
        button(g, font, Component.empty(), x, y, w, chosen ? CHOSEN : 0, hover);
        String number = String.valueOf(emeralds);
        g.pose().pushMatrix();
        g.pose().translate(x + (w - sumWidth(font, number)) / 2f, y + 6);
        sum(g, font, Component.literal(number), 0, 0, affords ? TEXT : OFF);
        g.pose().popMatrix();
        if (affords) return;
        g.fill(x + 1, y + 1, x + w - 1, y + 19, 0xA02C251E);
    }

    /** How wide a text is with an emerald behind it. */
    static int sumWidth(Font font, String text) {
        return font.width(text) - 1 + GAP + GEM; // a letter ends with an empty column
    }

    /** A text with an emerald behind it, as high as the dice beside it and with its middle at that of the line. */
    static void sum(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int color) {
        Hud.text(g, font, text, x, y, color);
        g.item(new ItemStack(Items.EMERALD), x + font.width(text) - 1 + GAP - GEM_LEFT, y - 2 - GEM_TOP);
    }

    static Component name(DieKind kind) {
        return Component.translatable("item.farkle." + kind.id());
    }

    static int stakeWidth(Font font, Stake stake) {
        int sum = stake.emeralds() == 0 ? -GAP : sumWidth(font, String.valueOf(stake.emeralds()));
        return Math.max(0, sum + (GAP + 12) * stake.dice().size());
    }

    /** A number of emeralds and the faces of the dice, 12 pixels high around the line of text at this height. */
    static void stake(GuiGraphicsExtractor g, Font font, Stake stake, int x, int y) {
        if (stake.emeralds() > 0) {
            String number = String.valueOf(stake.emeralds());
            sum(g, font, Component.literal(number), x, y, TEXT);
            x += sumWidth(font, number) + GAP;
        }
        for (DieKind kind : stake.dice()) {
            RulesPages.die(g, kind, x, y - 2, 1, 12);
            x += 12 + GAP;
        }
    }

    /** Whether this point is on a button that begins at (left, top). */
    static boolean inside(double x, double y, int left, int top, int w) {
        return x >= left && x < left + w && y >= top && y < top + 20;
    }

    /** The dark board that menus are drawn on, w by h, with its corner at the origin of the pose. */
    static void board(GuiGraphicsExtractor g, Font font, Component title, int w, int h) {
        panel(g, -4, -2, w + 8, h + 4);
        g.fill(-5, -4, w + 5, h + 4, 0xC217110C);
        g.fill(-5, -5, w + 5, -4, 0xFFAF8849);
        g.fill(-5, h + 4, w + 5, h + 5, 0xFFAF8849);
        RulesPages.die(g, 5, 6, 1, 16);
        RulesPages.die(g, w - 21, 6, 5, 16);
        g.pose().pushMatrix();
        g.pose().scale(2, 2);
        Hud.centered(g, font, title, w / 4, 3, 0xFFF2E1B0);
        g.pose().popMatrix();
    }

    static int capWidth(Font font, String key) {
        return Math.max(13, font.width(key) + 8);
    }

    static String shortName(Font font, String name, int max) {
        return font.width(name) <= max ? name : font.plainSubstrByWidth(name, max - font.width("...")) + "...";
    }

    static String botName() {
        return Component.translatable("farkle.col.bot").getString();
    }

    private static int[] scoreColumns(Font font, String name, String rival) {
        int w1 = Math.max(Math.max(font.width("10000"), font.width(Component.translatable("farkle.col.goal"))),
                Math.max(font.width(Component.translatable("farkle.row.turn")),
                font.width(Component.translatable("farkle.row.selected")))) + 4;
        int w2 = Math.max(30, font.width(shortName(font, rival, RIVAL_MAX)));
        return new int[]{Math.max(30, font.width(shortName(font, name, NAME_MAX))), w1, w2};
    }

    /** With the longest names. */
    static int scoreWidth(Font font) {
        return NAME_MAX + RIVAL_MAX - 60 + scoreWidth(font, "", "");
    }

    static int scoreWidth(Font font, String name, String rival) {
        int[] w = scoreColumns(font, name, rival);
        return w[0] + w[1] + w[2] + 6;
    }

    /**
     * The score sheet: player | goal | opponent; rows: scored, this turn, selected. Also drawn on the help page.
     * Returns the x of the player's column.
     */
    static int scoreTable(GuiGraphicsExtractor g, Font font, int left, int top, String name, String rival, int goal,
                          int scoredYou, int scoredBot, int turnYou, int turnBot, int selectedYou, int selectedBot) {
        int[] w = scoreColumns(font, name, rival);
        int c0 = left + w[0] / 2;
        int s1 = left + w[0] + 3;
        int c1 = s1 + w[1] / 2;
        int s2 = s1 + w[1];
        int c2 = s2 + 3 + w[2] / 2;
        int right = s2 + 3 + w[2];
        Hud.centered(g, font, shortName(font, name, NAME_MAX), c0, top, GOLD);
        Hud.centered(g, font, Component.translatable("farkle.col.goal"), c1, top, GOLD);
        Hud.centered(g, font, shortName(font, rival, RIVAL_MAX), c2, top, GOLD);
        g.fill(left, top + 12, right, top + 13, 0x60000000 | GOLD);
        Hud.centered(g, font, String.valueOf(scoredYou), c0, top + 17, YOU);
        Hud.centered(g, font, String.valueOf(goal), c1, top + 17, TEXT);
        Hud.centered(g, font, String.valueOf(scoredBot), c2, top + 17, RIVAL);
        Hud.centered(g, font, Component.translatable("farkle.row.turn"), c1, top + 29, DIM);
        Hud.centered(g, font, String.valueOf(turnYou), c0, top + 29, TEXT);
        Hud.centered(g, font, String.valueOf(turnBot), c2, top + 29, TEXT);
        Hud.centered(g, font, Component.translatable("farkle.row.selected"), c1, top + 41, DIM);
        Hud.centered(g, font, String.valueOf(selectedYou), c0, top + 41, TEXT);
        Hud.centered(g, font, String.valueOf(selectedBot), c2, top + 41, TEXT);
        g.fill(s1 - 2, top + 15, s1 - 1, top + SCORE_H, 0x30FFFFFF);
        g.fill(s2 + 1, top + 15, s2 + 2, top + SCORE_H, 0x30FFFFFF);
        return c0;
    }
}
