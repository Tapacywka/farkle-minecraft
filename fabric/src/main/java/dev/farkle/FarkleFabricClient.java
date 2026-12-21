package dev.farkle;

import dev.farkle.client.DiceTableRenderer;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;

public class FarkleFabricClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        BlockEntityRenderers.register(FarkleMod.DICE_TABLE_ENTITY, DiceTableRenderer::new);
    }
}
