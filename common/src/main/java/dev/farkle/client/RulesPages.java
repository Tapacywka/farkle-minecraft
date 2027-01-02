package dev.farkle.client;

import dev.farkle.game.DieKind;
import dev.farkle.game.FarkleRules;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;

import java.util.Arrays;

/** The two help pages: basic rules with a labelled diagram, then every scoring combination. */
final class RulesPages {
    static final int COUNT = 2;
    private static final int TITLE = 0xF2E3A6;
    private static final int HEADING = 0xE8C25A;
    private static final int BODY = 0xE6E1D3;
    private static final int LABEL = 0xD9C9A0;

    private RulesPages() {
    }

    /** Draws the page over the whole screen; returns the rectangle of the "< 1 / 2 >" line for clicks. */
    static int[] render(GuiGraphicsExtractor g, Font font, int w, int h, int page, String name, int goal) {
        g.fill(0, 0, w, h, 0xE0080705); // the game stays faintly visible behind
        g.fillGradient(0, 0, w, h / 3, 0x60000000, 0);
        g.fillGradient(0, h * 2 / 3, w, h, 0, 0x70000000);

        int margin = Math.max(16, Math.round(w * .06f));
        int cw = Math.min(w - 2 * margin, 680);
        int x0 = (w - cw) / 2;
        int ty = Math.max(10, Math.round(h * .06f));
        g.pose().pushMatrix();
        g.pose().translate(x0, ty);
        g.pose().scale(2, 2);
        Hud.text(g, font, Component.translatable("farkle.rules.title" + page), 0, 0, TITLE);
        g.pose().popMatrix();
        g.fill(x0, ty + 23, x0 + cw, ty + 24, 0x40000000 | HEADING);
        g.fill(x0, ty + 23, x0 + 64, ty + 24, 0xD0000000 | HEADING);
        if (page == 1) {
            basics(g, font, x0, ty + 34, cw, name, goal);
        } else {
            combinations(g, font, x0, ty + 34, cw);
        }

        String nav = page + " / " + COUNT;
        int ny = h - 20;
        int arrow = font.width(nav) / 2 + 18;
        Hud.centered(g, font, nav, w / 2, ny, BODY);
        if (page > 1) Hud.centered(g, font, "<", w / 2 - arrow, ny, BODY);
        if (page < COUNT) Hud.centered(g, font, ">", w / 2 + arrow, ny, BODY);
        int half = arrow + 10;
        return new int[]{w / 2 - half, ny - 5, w / 2 + half, ny + 14};
    }

    private static void basics(GuiGraphicsExtractor g, Font font, int x0, int top, int cw, String name, int goal) {
        int split = cw * 58 / 100;
        int leftW = split - 12;
        int y = para(g, font, Component.translatable("farkle.rules.intro"), x0, top, leftW, BODY);

        // Diagram: a die held earlier, then a fresh throw with a checked die and the die under the pointer.
        int dy = y + 12;
        die(g, x0, dy, 3, 14);
        g.fill(x0 + 18, dy + 7, x0 + 30, dy + 8, 0xFF000000 | LABEL);
        Hud.text(g, font, italic("farkle.rules.held"), x0 + 34, dy + 3, LABEL);
        int cx = x0 + leftW / 2;
        int cy = dy + 36;
        die(g, cx - 48, cy - 2, 4, 14);
        die(g, cx - 26, cy - 14, 6, 14);
        die(g, cx - 9, cy - 1, 5, 14);
        Hud.marker(g, cx - 2, cy + 6, 10, 1, true, false);
        die(g, cx + 77, cy - 5, 1, 14);
        Hud.marker(g, cx + 84, cy + 2, 10, 1, false, true);
        g.fill(cx - 2, cy + 19, cx - 1, cy + 27, 0xFF000000 | LABEL);
        Hud.centered(g, font, italic("farkle.rules.marked"), cx - 2, cy + 29, LABEL);
        g.fill(cx + 84, cy + 15, cx + 85, cy + 41, 0xFF000000 | LABEL);
        Hud.centered(g, font, italic("farkle.rules.pointed"), cx + 84, cy + 43, LABEL);

        // The score sheet as it is drawn during the game, with what each row means.
        int ty = cy + 64;
        Component scored = italic("farkle.rules.scored"), unscored = italic("farkle.rules.unscored");
        int tx = x0 + Math.max(font.width(scored), font.width(unscored)) + 12; // the meanings begin at the margin
        Hud.panel(g, tx, ty, Hud.scoreWidth(font, name, Hud.botName()),
                Hud.SCORE_H);
        int nameCenter = Hud.scoreTable(g, font, tx, ty, name, Hud.botName(), goal,
                Math.min(1650, goal / 2), 250, 100, 0, 150, 0);
        rightAligned(g, font, scored, tx - 12, ty + 17);
        rightAligned(g, font, unscored, tx - 12, ty + 29);
        g.fill(nameCenter, ty + 52, nameCenter + 1, ty + 58, 0xFF000000 | LABEL);
        Hud.centered(g, font, italic("farkle.rules.selected"), nameCenter, ty + 60, LABEL);

        // Right column: the course of the game.
        int rx = x0 + split + 12;
        int rw = x0 + cw - rx;
        y = top;
        Hud.text(g, font, Component.translatable("farkle.rules.course"), rx, y, HEADING);
        y += 13;
        for (int i = 1; i <= 5; i++) {
            y = para(g, font, Component.translatable("farkle.rules.p" + i), rx, y, rw, BODY) + 6;
        }
    }

    private static void combinations(GuiGraphicsExtractor g, Font font, int x0, int top, int cw) {
        int y = para(g, font, Component.translatable("farkle.rules.combos"), x0, top, cw, BODY) + 12;
        int[][] left = {{1}, {5}, {1, 2, 3, 4, 5}, {2, 3, 4, 5, 6}, {1, 2, 3, 4, 5, 6}};
        for (int i = 0; i < left.length; i++) combo(g, font, left[i], 6, x0, y + i * 19);
        int rx = x0 + cw / 2;
        for (int face = 1; face <= 6; face++) combo(g, font, new int[]{face, face, face}, 6, rx, y + (face - 1) * 19);
        int ry = para(g, font, Component.translatable("farkle.rules.doubling"), rx, y + 6 * 19 + 2, cw - cw / 2, HEADING) + 4;
        for (int n = 4; n <= 6; n++) {
            int[] twos = new int[n];
            Arrays.fill(twos, 2);
            combo(g, font, twos, 3, rx, ry + (n - 4) * 19);
        }
    }

    // A row of dice and what they score by the rules code. A plus stands before the die with the index `added`.
    private static void combo(GuiGraphicsExtractor g, Font font, int[] dice, int added, int x, int y) {
        for (int i = 0; i < dice.length; i++) {
            if (i == added) {
                Hud.text(g, font, "+", x + i * 16 + 3, y + 3, HEADING);
                x += 13;
            }
            die(g, x + i * 16, y, dice[i], 14);
        }
        Hud.text(g, font, String.valueOf(FarkleRules.score(dice)), x + dice.length * 16 + 5, y + 3, BODY);
    }

    static void die(GuiGraphicsExtractor g, int x, int y, int face, int size) {
        die(g, DieKind.ORDINARY, x, y, face, size);
    }

    static void die(GuiGraphicsExtractor g, DieKind kind, int x, int y, int face, int size) {
        die(g, kind, x, y, face, size, 1);
    }

    /** @param seen 0 = not at all, 1 = all of it */
    static void die(GuiGraphicsExtractor g, DieKind kind, int x, int y, int face, int size, float seen) {
        g.blit(RenderPipelines.GUI_TEXTURED, TableModels.texture(kind, face), x, y, 0, 0, size, size, 32, 32, 32, 32, ARGB.white(seen));
    }

    private static Component italic(String key) {
        return Component.translatable(key).withStyle(ChatFormatting.ITALIC);
    }

    private static void rightAligned(GuiGraphicsExtractor g, Font font, Component text, int right, int y) {
        Hud.text(g, font, text, right - font.width(text), y, LABEL);
    }

    /** Word-wrapped paragraph; returns the y below it. */
    private static int para(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int width, int color) {
        for (FormattedCharSequence line : font.split(text, width)) {
            Hud.text(g, font, line, x, y, color);
            y += 10;
        }
        return y;
    }
}
