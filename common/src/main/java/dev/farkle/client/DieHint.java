package dev.farkle.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.farkle.game.DieKind;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** The name, the note and the chances of a die, at the table and in the hand. */
final class DieHint {
    private long appeared;
    private DieKind current;

    private static String chance(int value, String separator) {
        return value / 10 + (value % 10 == 0 ? "" : separator + value % 10) + "%";
    }

    void draw(GuiGraphics g, Font font, int width, DieKind kind, String suffix,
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
        String controls = Component.translatable(hover ? "farkle.pouch.hover" : "farkle.pouch.odds").getString();
        int wide = Hud.sheetWidth(Math.max(214, Math.max(font.width(title), font.width(note)) + 16)), middle = wide / 2;
        float scale = Math.min(1f, (width - 8f) / (wide + 2 * Hud.FRAME));
        g.pose().pushPose();
        g.pose().translate(width / 2f, 4 * reveal, 0);
        g.pose().scale(scale, scale, 1);
        g.pose().translate(-middle, Hud.BATTLEMENT, 0);
        g.setColor(1, 1, 1, reveal);
        Hud.note(g, wide, 46);
        Hud.ink(g, font, title, middle, 5, Hud.BLOOD);
        if (odds) {
            var texture = Props.dieTexture(kind);
            String separator = Component.translatable("farkle.pouch.decimal").getString();
            RenderSystem.enableBlend();
            for (int i = 0; i < 6; i++) {
                int x = middle + (2 * i - 5) * 17, value = kind.tenthsOfPercent(i + 1);
                RulesPages.die(g, texture, x - 7, 17, i + 1, 14);
                Hud.ink(g, font, Component.literal(chance(value, separator)), x, 34,
                        value == 0 ? Hud.BLOOD : value > 167 ? Hud.INK : Hud.FADED);
            }
            RenderSystem.disableBlend();
        } else {
            Hud.ink(g, font, note, middle, 17, Hud.INK);
            Hud.keys(g, font, controls, middle - Hud.keysWidth(font, controls) / 2, 32, Hud.FADED, false);
        }
        g.setColor(1, 1, 1, 1);
        g.pose().popPose();
    }
}
