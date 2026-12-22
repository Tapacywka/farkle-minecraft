package dev.farkle.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.farkle.game.DieKind;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Shared by the collection, the open pouch and the close-up in the player's hand. */
final class DieHint {
    private long appeared;
    private DieKind current;

    private static String chance(int value, String separator) {
        return value/10 + (value%10 == 0 ? "" : separator + value%10) + "%";
    }

    void draw(GuiGraphics g, Font font, int width, int height, DieKind kind, String suffix,
              boolean odds, boolean hover, long now) {
        if (kind==null) {
            current=null;
            return;
        }
        // Switching directly to another die must never leave the old name on screen.
        if (current==null) appeared=now;
        current=kind;
        float reveal=PickingHands.smooth((now-appeared)/125f);
        if (reveal<.025f) return;
        var title=Component.translatable("item.farkle."+kind.id()).append(suffix);
        var note=Component.translatable("farkle.die."+kind.id());
        var controls=Component.translatable(hover?"farkle.pouch.hover":"farkle.pouch.odds");
        int half=Math.max(109, (Math.max(font.width(title),font.width(note))+17)/2);
        float scale=Math.min(1f, Math.min((width-18f)/(2*half),height/260f));
        int alpha=Math.round(255*reveal)<<24;
        g.pose().pushPose();
        g.pose().translate(width/2f,4+4*reveal,0);
        g.pose().scale(scale,scale,1);
        RenderSystem.setShaderColor(1,1,1,reveal);
        FarkleScreen.panel(g,-half,0,2*half,odds?44:38);
        RenderSystem.setShaderColor(1,1,1,1);
        g.drawCenteredString(font,title,0,2,alpha|FarkleScreen.GOLD);
        if (odds) {
            var texture=DiceTableRenderer.dieTexture(kind);
            String separator=Component.translatable("farkle.pouch.decimal").getString();
            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(1,1,1,reveal);
            for (int i=0;i<6;i++) {
                int x=(2*i-5)*17;
                RulesPages.die(g,texture,x-7,14,i+1,14);
            }
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.disableBlend();
            for (int i=0;i<6;i++) {
                int value=kind.tenthsOfPercent(i+1);
                int color=value==0 ? 0xDE9985 : value>167 ? FarkleScreen.GOLD : FarkleScreen.TEXT;
                g.drawCenteredString(font,chance(value,separator),(2*i-5)*17,32,alpha|color);
            }
        } else {
            g.drawCenteredString(font,note,0,15,alpha|FarkleScreen.TEXT);
            g.drawCenteredString(font,controls,0,28,alpha|0xCEC19E);
        }
        g.pose().popPose();
    }
}
