package dev.farkle.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** The settings when they are opened from the list of mods. */
public final class SettingsScreen extends Screen {
    private final @Nullable Screen parent;
    private final SettingsPage page = new SettingsPage();

    public SettingsScreen(@Nullable Screen parent) {
        super(Component.translatable("farkle.settings.title"));
        this.parent = parent;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Canvas canvas = Canvas.of(font, width, height);
        canvas.begin(g);
        page.render(g, font, canvas.width(), canvas.height(), canvas.at(mouseX), canvas.at(mouseY));
        canvas.end(g);
    }

    private boolean follow(SettingsPage.Action action) {
        if (action == SettingsPage.Action.CLOSE) minecraft.setScreen(parent);
        return true;
    }

    @Override
    public void removed() {
        page.keep();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        Canvas canvas = Canvas.of(font, width, height);
        return button == 0 && follow(page.click(canvas.on(mouseX), canvas.on(mouseY)));
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return follow(page.key(keyCode));
    }
}
