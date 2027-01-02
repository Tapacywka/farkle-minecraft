package dev.farkle.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** A screen that is drawn as a whole, and not put together from the buttons of the game. */
abstract class DrawnScreen extends Screen {
    DrawnScreen(Component title) {
        super(title);
    }

    protected abstract void draw(GuiGraphicsExtractor g, int mouseX, int mouseY);

    /** Whether nothing blurs or darkens what is behind it. */
    protected boolean clear() {
        return true;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        draw(g, g.mouseX(), g.mouseY());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        if (!clear()) super.extractBackground(g);
    }
}
