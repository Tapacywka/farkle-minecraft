package dev.farkle;

import dev.farkle.client.DiceTableRenderer;
import dev.farkle.client.FarkleClient;
import dev.farkle.table.TableNet;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;

public class FarkleFabricClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        BlockEntityRenderers.register(FarkleMod.DICE_TABLE_ENTITY, DiceTableRenderer::new);
        TableNet.toServer = ClientPlayNetworking::send;
        ClientPlayNetworking.registerGlobalReceiver(TableNet.State.TYPE, (state, context) -> FarkleClient.receive(state));
        ClientPlayNetworking.registerGlobalReceiver(TableNet.Steps.TYPE, (steps, context) -> FarkleClient.receive(steps));
        ClientPlayNetworking.registerGlobalReceiver(TableNet.Around.TYPE, (around, context) -> FarkleClient.receive(around));
        ClientPlayNetworking.registerGlobalReceiver(TableNet.Pick.TYPE, (pick, context) -> FarkleClient.receive(pick));
        ClientPlayNetworking.registerGlobalReceiver(TableNet.Watch.TYPE, (watch, context) -> FarkleClient.receive(watch));
        ClientPlayNetworking.registerGlobalReceiver(TableNet.Look.TYPE, (look, context) -> FarkleClient.receive(look));
    }
}
