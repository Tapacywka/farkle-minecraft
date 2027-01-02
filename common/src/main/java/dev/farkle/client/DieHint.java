package dev.farkle.client;

import dev.farkle.game.DieKind;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** The name, the note and the chances of a die, at the table and in the hand. */
final class DieHint {
    private long appeared;
    private DieKind current;

    private static String chance(int value, String separator) {
        return value / 10 + (value % 10 == 0 ? "" : separator + value % 10) + "%";
    }

    void draw(GuiGraphicsExtractor g, Font font, int width, DieKind kind, String suffix,
              boolean odds, boolean hover, long now) {
        if (kind == null) {
            current = null;
            return;
        }
        // Another die shows its name at once.
        if (current == null) appeared = now;
        current = kind;
        float reveal = Ease.smooth((now - appeared) / 125f);
        if (reveal < .025f) return;
        var title = Component.translatable("item.farkle." + kind.id()).append(suffix);
        var note = Component.translatable("farkle.die." + kind.id());
        var controls = Component.translatable(hover ? "farkle.pouch.hover" : "farkle.pouch.odds");
        int half = Math.max(109, (Math.max(font.width(title), font.width(note)) + 17) / 2);
        float scale = Math.min(1f, (width - 18f) / (2 * half));
        int alpha = Math.round(255 * reveal) << 24;
        g.pose().pushMatrix();
        g.pose().translate(width / 2f, 4 + 4 * reveal);
        g.pose().scale(scale, scale);
        Hud.panel(g, -half, 0, 2 * half, odds ? 44 : 38, reveal);
        Hud.centered(g, font, title, 0, 2, alpha | Hud.GOLD);
        if (odds) {
            String separator = Component.translatable("farkle.pouch.decimal").getString();
            for (int i = 0; i < 6; i++) {
                int x = (2 * i - 5) * 17;
                RulesPages.die(g, kind, x - 7, 14, i + 1, 14, reveal);
            }
            for (int i = 0; i < 6; i++) {
                int value = kind.tenthsOfPercent(i + 1);
                int color = value == 0 ? 0xDE9985 : value > 167 ? Hud.GOLD : Hud.TEXT;
                Hud.centered(g, font, chance(value, separator), (2 * i - 5) * 17, 32, alpha | color);
            }
        } else {
            Hud.centered(g, font, note, 0, 15, alpha | Hud.TEXT);
            Hud.centered(g, font, controls, 0, 28, alpha | 0xCEC19E);
        }
        g.pose().popMatrix();
    }
}
