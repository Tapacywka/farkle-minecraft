package dev.farkle;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.farkle.client.SettingsScreen;

/** Opens the settings from the list of mods. Only Mod Menu asks for this class. */
public final class FarkleModMenu implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return SettingsScreen::new;
    }
}
