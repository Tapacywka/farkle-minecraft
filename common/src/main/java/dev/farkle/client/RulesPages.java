package dev.farkle.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.farkle.FarkleMod;
import dev.farkle.game.FarkleRules;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

import java.util.Arrays;

/** The two help pages from the reference: basic rules with a labelled diagram, then every scoring combination. */
final class RulesPages {

    static final int COUNT = 2;
    private static final ResourceLocation DIE = FarkleMod.id("textures/entity/carved_die.png");
    private static final int TITLE = 0xF2E3A6;
    private static final int HEADING = 0xE8C25A;
    private static final int BODY = 0xE6E1D3;
    private static final int LABEL = 0xD9C9A0;
    // The smallest page the layout needs, in font pixels.
    private static final int MIN_W = 520;
    private static final int MIN_H = 300;

    private RulesPages() {
    }

    /** Draws the page over the whole screen; returns the "< 1 / 2 >" line's screen rectangle for clicks. */
    static int[] render(GuiGraphics g, Font font, int width, int height, int page, String name, int guiScale, int goal) {
        g.fill(0, 0, width, height, 0xE0080705); // the game stays faintly visible behind, as in the reference
        g.fillGradient(0, 0, width, height / 3, 0x60000000, 0);
        g.fillGradient(0, height * 2 / 3, width, height, 0, 0x70000000);

        // The page fills the screen at the largest whole number of screen pixels per font pixel, so the text is crisp.
        int px = Math.max(1, (int) Math.floor(guiScale * Math.min(width / (float) MIN_W, height / (float) MIN_H) + 1e-4f));
        float s = px / (float) guiScale;
        int w = Math.round(width / s), h = Math.round(height / s);
        g.pose().pushPose();
        g.pose().scale(s, s, 1);

        int margin = Math.max(16, Math.round(w * 0.06f));
        int cw = Math.min(w - 2 * margin, 680);
        int x0 = (w - cw) / 2;
        int ty = Math.max(10, Math.round(h * 0.06f));
        g.pose().pushPose();
        g.pose().translate(x0, ty, 0);
        g.pose().scale(2, 2, 1);
        g.drawString(font, Component.translatable("farkle.rules.title" + page), 0, 0, TITLE);
        g.pose().popPose();
        g.fill(x0, ty + 23, x0 + cw, ty + 24, 0x40000000 | HEADING);
        g.fill(x0, ty + 23, x0 + 64, ty + 24, 0xD0000000 | HEADING);

        RenderSystem.enableBlend();
        if (page == 1) {
            basics(g, font, x0, ty + 34, cw, name, goal);
        } else {
            combinations(g, font, x0, ty + 34, cw);
        }
        RenderSystem.disableBlend();

        String nav = page + " / " + COUNT;
        int ny = h - 20;
        int arrow = font.width(nav) / 2 + 18;
        g.drawCenteredString(font, nav, w / 2, ny, BODY);
        if (page > 1) {
            g.drawCenteredString(font, "<", w / 2 - arrow, ny, BODY);
        }
        if (page < COUNT) {
            g.drawCenteredString(font, ">", w / 2 + arrow, ny, BODY);
        }
        g.pose().popPose();
        int half = arrow + 10;
        return new int[]{Math.round((w / 2f - half) * s), Math.round((ny - 5) * s), Math.round((w / 2f + half) * s), Math.round((ny + 14) * s)};
    }

    private static void basics(GuiGraphics g, Font font, int x0, int top, int cw, String name, int goal) {
        int split = cw * 58 / 100;
        int leftW = split - 12;
        int y = para(g, font, Component.translatable("farkle.rules.intro"), x0, top, leftW, BODY);

        // Diagram: a die held earlier, then a fresh throw with a checked die and the die under the pointer.
        int dy = y + 12;
        die(g, x0, dy, 3, 14);
        g.fill(x0 + 18, dy + 7, x0 + 30, dy + 8, 0xFF000000 | LABEL);
        g.drawString(font, italic("farkle.rules.held"), x0 + 34, dy + 3, LABEL);
        int cx = x0 + leftW / 2;
        int cy = dy + 36;
        die(g, cx - 48, cy - 2, 4, 14);
        die(g, cx - 26, cy - 14, 6, 14);
        die(g, cx - 9, cy - 1, 5, 14);
        FarkleScreen.marker(g, cx - 2, cy + 6, 10, true, false);
        die(g, cx + 77, cy - 5, 1, 14);
        FarkleScreen.marker(g, cx + 84, cy + 2, 10, false, true);
        g.fill(cx - 2, cy + 19, cx - 1, cy + 27, 0xFF000000 | LABEL);
        g.drawCenteredString(font, italic("farkle.rules.marked"), cx - 2, cy + 29, LABEL);
        g.fill(cx + 84, cy + 15, cx + 85, cy + 41, 0xFF000000 | LABEL);
        g.drawCenteredString(font, italic("farkle.rules.pointed"), cx + 84, cy + 43, LABEL);

        // The score sheet as it is drawn during the game, with what each row means.
        int ty = cy + 64;
        int tx = x0 + 84; // with names as long as they may be the sheet and its backing end before the right column
        FarkleScreen.panel(g, tx, ty, FarkleScreen.scoreWidth(font, name, FarkleScreen.botName(), FarkleScreen.NAME_MAX), FarkleScreen.SCORE_H);
        int nameCenter = FarkleScreen.scoreTable(g, font, tx, ty, name, FarkleScreen.botName(), FarkleScreen.NAME_MAX, goal, Math.min(1650, goal / 2), 250, 100, 0, 150, 0);
        rightAligned(g, font, italic("farkle.rules.scored"), tx - 12, ty + 17);
        rightAligned(g, font, italic("farkle.rules.unscored"), tx - 12, ty + 29);
        g.fill(nameCenter, ty + 52, nameCenter + 1, ty + 58, 0xFF000000 | LABEL);
        g.drawCenteredString(font, italic("farkle.rules.selected"), nameCenter, ty + 60, LABEL);

        // Right column: the course of the game.
        int rx = x0 + split + 12;
        int rw = x0 + cw - rx;
        y = top;
        g.drawString(font, Component.translatable("farkle.rules.course"), rx, y, HEADING);
        y += 13;
        for (int i = 1; i <= 5; i++) {
            y = para(g, font, Component.translatable("farkle.rules.p" + i), rx, y, rw, BODY) + 6;
        }
    }

    private static void combinations(GuiGraphics g, Font font, int x0, int top, int cw) {
        int y = para(g, font, Component.translatable("farkle.rules.combos"), x0, top, cw, BODY) + 12;
        int[][] left = {{1}, {5}, {1, 2, 3, 4, 5}, {2, 3, 4, 5, 6}, {1, 2, 3, 4, 5, 6}};
        for (int i = 0; i < left.length; i++) {
            combo(g, font, left[i], 6, x0, y + i * 19);
        }
        int rx = x0 + cw / 2;
        for (int face = 1; face <= 6; face++) {
            combo(g, font, new int[]{face, face, face}, 6, rx, y + (face - 1) * 19);
        }
        int ry = para(g, font, Component.translatable("farkle.rules.doubling"), rx, y + 6 * 19 + 2, cw - cw / 2, HEADING) + 4;
        for (int n = 4; n <= 6; n++) {
            int[] twos = new int[n];
            Arrays.fill(twos, 2);
            combo(g, font, twos, 3, rx, ry + (n - 4) * 19);
        }
    }

    // A row of dice and what they score, taken from the rules code so the page never disagrees with the game;
    // dice from index `framed` on get a gold frame (the ones past the third).
    private static void combo(GuiGraphics g, Font font, int[] dice, int framed, int x, int y) {
        for (int i = 0; i < dice.length; i++) {
            if (i >= framed) {
                g.fill(x + i * 16 - 1, y - 1, x + i * 16 + 15, y + 15, 0xFF000000 | HEADING);
            }
            die(g, x + i * 16, y, dice[i], 14);
        }
        g.drawString(font, String.valueOf(FarkleRules.score(dice)), x + dice.length * 16 + 5, y + 3, BODY);
    }

    static void die(GuiGraphics g, int x, int y, int face, int size) {
        die(g, DIE, x, y, face, size);
    }

    static void die(GuiGraphics g, ResourceLocation texture, int x, int y, int face, int size) {
        int side = 32;
        g.blit(texture, x, y, size, size, (face - 1) * side, 0, side, side, 6 * side, side);
    }

    private static Component italic(String key) {
        return Component.translatable(key).withStyle(ChatFormatting.ITALIC);
    }

    private static void rightAligned(GuiGraphics g, Font font, Component text, int right, int y) {
        g.drawString(font, text, right - font.width(text), y, LABEL);
    }

    /** Word-wrapped paragraph; returns the y below it. */
    private static int para(GuiGraphics g, Font font, Component text, int x, int y, int width, int color) {
        for (FormattedCharSequence line : font.split(text, width)) {
            g.drawString(font, line, x, y, color);
            y += 10;
        }
        return y;
    }
}
