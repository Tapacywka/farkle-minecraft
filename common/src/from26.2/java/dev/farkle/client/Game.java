package dev.farkle.client;

import com.mojang.blaze3d.PrimitiveTopology;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** What every version of the game keeps in another place. */
public final class Game {
    private Game() {
    }

    public static @Nullable Screen screen() {
        return Minecraft.getInstance().gui.screen();
    }

    static void open(@Nullable Screen screen) {
        Minecraft.getInstance().gui.setScreen(screen);
    }

    static boolean hidesHud() {
        return Minecraft.getInstance().gui.hud.isHidden();
    }

    static void hideHud(boolean hidden) {
        if (hidesHud() != hidden) Minecraft.getInstance().gui.hud.toggle();
    }

    @SuppressWarnings("unchecked")
    static AvatarRenderer<AbstractClientPlayer> renderer(AbstractClientPlayer player) {
        return (AvatarRenderer<AbstractClientPlayer>) Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player);
    }

    /** Whether things of this type are made of quads. */
    static boolean quads(RenderType type) {
        return type.primitiveTopology() == PrimitiveTopology.QUADS;
    }

    static int light(Level level, BlockPos pos) {
        return LightCoordsUtil.getLightCoords(level, pos);
    }
}
