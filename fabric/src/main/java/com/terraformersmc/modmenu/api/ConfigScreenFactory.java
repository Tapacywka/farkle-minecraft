package com.terraformersmc.modmenu.api;

import net.minecraft.client.gui.screens.Screen;

/** The outline of this interface of Mod Menu, for the compiler only. It is not part of the finished mod. */
@FunctionalInterface
public interface ConfigScreenFactory<S extends Screen> {
    S create(Screen parent);
}
