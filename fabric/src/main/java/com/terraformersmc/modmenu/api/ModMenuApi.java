package com.terraformersmc.modmenu.api;

/** The outline of this interface of Mod Menu, for the compiler only. It is not part of the finished mod. */
public interface ModMenuApi {
    default ConfigScreenFactory<?> getModConfigScreenFactory() {
        return parent -> null;
    }
}
