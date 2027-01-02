package dev.farkle.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** The settings when they are opened from the list of mods. */
public final class SettingsScreen extends DrawnScreen {
    private final @Nullable Screen parent;
    private final SettingsPage page = new SettingsPage();

    public SettingsScreen(@Nullable Screen parent) {
        super(Component.translatable("farkle.settings.title"));
        this.parent = parent;
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        Canvas canvas = Canvas.of(font, width, height);
        canvas.begin(g);
        page.render(g, font, canvas.width(), canvas.height(), canvas.at(mouseX), canvas.at(mouseY));
        canvas.end(g);
    }

    @Override
    protected boolean clear() {
        return false;
    }

    private boolean follow(SettingsPage.Action action) {
        if (action == SettingsPage.Action.CLOSE) Game.open(parent);
        return true;
    }

    @Override
    public void removed() {
        page.keep();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean again) {
        Canvas canvas = Canvas.of(font, width, height);
        return event.button() == InputConstants.MOUSE_BUTTON_LEFT
                && follow(page.click(canvas.on(event.x()), canvas.on(event.y())));
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        return follow(page.key(event.key()));
    }
}
