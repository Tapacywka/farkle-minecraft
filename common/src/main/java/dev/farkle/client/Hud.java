package dev.farkle.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.farkle.FarkleMod;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** What the screens at a table are drawn with: colours, backings, marks and the score sheet. */
final class Hud {
    static final int GOLD = 0xE6C47A, TEXT = 0xEDE6D6, DIM = 0x9A9284, OFF = 0x6E6A64, WARN = 0xFF9478;
    /** Second lines and explanations. */
    static final int NOTE = 0xD4C19E;
    private static final int YOU = 0x6CCBFF, RIVAL = 0xFF7A66;
    /** The score sheet: how high it is and how wide a name may be. */
    static final int SCORE_H = 50, NAME_MAX = 62;
    private static final ResourceLocation PANEL = FarkleMod.id("hud_panel");

    private Hud() {
    }

    static void panel(GuiGraphics g, int x, int y, int w, int h) {
        RenderSystem.enableBlend();
        g.blitSprite(PANEL, x - 10, y - 8, w + 20, h + 16);
        RenderSystem.disableBlend();
    }

    // White inventory corners and an emerald check.
    static void marker(GuiGraphics g, int x, int y, int r, boolean selected, boolean hovered) {
        int p = Math.max(1, Math.round(r / 9f));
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

    static void line(GuiGraphics g, Font font, Component text, int width, int y) {
        float scale = Math.min(1f, (width - 12f) / Math.max(1, font.width(text)));
        g.pose().pushPose();
        g.pose().translate(width / 2f, y, 0);
        g.pose().scale(scale, scale, 1);
        int half = font.width(text) / 2 + 5;
        g.fill(-half, -3, half, 11, 0x990c0906);
        g.drawCenteredString(font, text, 0, 0, TEXT);
        g.pose().popPose();
    }

    static String shortName(Font font, String name, int max) {
        return font.width(name) <= max ? name : font.plainSubstrByWidth(name, max - font.width("...")) + "...";
    }

    static String strangerName() {
        return Component.translatable("farkle.col.bot").getString();
    }

    private static int[] scoreColumns(Font font, String name, String rival, int nameMax) {
        int w1 = Math.max(Math.max(font.width("10000"), font.width(Component.translatable("farkle.col.goal"))),
                Math.max(font.width(Component.translatable("farkle.row.turn")),
                font.width(Component.translatable("farkle.row.selected")))) + 8;
        int w2 = Math.max(30, font.width(shortName(font, rival, nameMax)));
        return new int[]{Math.max(30, font.width(shortName(font, name, nameMax))), w1, w2};
    }

    static int scoreWidth(Font font, String name, String rival, int nameMax) {
        int[] w = scoreColumns(font, name, rival, nameMax);
        return w[0] + w[1] + w[2] + 10;
    }

    /**
     * The score sheet: player | goal | opponent; rows: scored, this turn, selected. Also drawn on the help page.
     * Returns the x of the player's column.
     */
    static int scoreTable(GuiGraphics g, Font font, int left, int top, String name, String rival, int nameMax, int goal,
                          int scoredYou, int scoredBot, int turnYou, int turnBot, int selectedYou, int selectedBot) {
        int[] w = scoreColumns(font, name, rival, nameMax);
        int c0 = left + w[0] / 2;
        int s1 = left + w[0] + 5;
        int c1 = s1 + w[1] / 2;
        int s2 = s1 + w[1];
        int c2 = s2 + 5 + w[2] / 2;
        int right = s2 + 5 + w[2];
        g.drawCenteredString(font, shortName(font, name, nameMax), c0, top, GOLD);
        g.drawCenteredString(font, Component.translatable("farkle.col.goal"), c1, top, GOLD);
        g.drawCenteredString(font, shortName(font, rival, nameMax), c2, top, GOLD);
        g.fill(left, top + 12, right, top + 13, 0x60000000 | GOLD);
        g.drawCenteredString(font, String.valueOf(scoredYou), c0, top + 17, YOU);
        g.drawCenteredString(font, String.valueOf(goal), c1, top + 17, TEXT);
        g.drawCenteredString(font, String.valueOf(scoredBot), c2, top + 17, RIVAL);
        g.drawCenteredString(font, Component.translatable("farkle.row.turn"), c1, top + 29, DIM);
        g.drawCenteredString(font, String.valueOf(turnYou), c0, top + 29, TEXT);
        g.drawCenteredString(font, String.valueOf(turnBot), c2, top + 29, TEXT);
        g.drawCenteredString(font, Component.translatable("farkle.row.selected"), c1, top + 41, DIM);
        g.drawCenteredString(font, String.valueOf(selectedYou), c0, top + 41, TEXT);
        g.drawCenteredString(font, String.valueOf(selectedBot), c2, top + 41, TEXT);
        g.fill(s1 - 3, top + 15, s1 - 2, top + SCORE_H, 0x30FFFFFF);
        g.fill(s2 + 2, top + 15, s2 + 3, top + SCORE_H, 0x30FFFFFF);
        return c0;
    }
}
