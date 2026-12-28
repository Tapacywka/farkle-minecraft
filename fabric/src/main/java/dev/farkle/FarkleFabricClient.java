package dev.farkle;

import dev.farkle.client.DiceTableRenderer;
import dev.farkle.client.FarkleClient;
import dev.farkle.client.TableModels;
import dev.farkle.compat.ModelFeatures;
import dev.farkle.table.TableNet;
import io.netty.buffer.ByteBuf;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.ResourcePackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.BiConsumer;

/** What only the game itself needs on Fabric. */
public final class FarkleFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        BlockEntityRenderers.register(FarkleMod.DICE_TABLE_ENTITY, DiceTableRenderer::new);
        ModelFeatures.register();
        ModelLoadingPlugin.register(context -> context.addModels(TableModels.all()));
        TableModels.loaded = id -> Minecraft.getInstance().getModelManager().getModel(id);
        TableNet.register(new Messages());
        TableNet.toServer = ClientPlayNetworking::send;
        // Players turn one of them on among the resource packs of the game.
        var mod = FabricLoader.getInstance().getModContainer(FarkleMod.ID).orElseThrow();
        for (String pack : FarkleMod.TEXTURE_PACKS) {
            ResourceManagerHelper.registerBuiltinResourcePack(FarkleMod.id(pack), mod, Component.translatable("farkle.pack." + pack),
                    ResourcePackActivationType.NORMAL);
        }
    }

    private static final class Messages implements TableNet.Channel {
        @Override
        public <T extends CustomPacketPayload> void toServer(CustomPacketPayload.Type<T> type, StreamCodec<ByteBuf, T> codec,
                                                             BiConsumer<ServerPlayer, T> receiver) {
            // Registered by FarkleFabric.
        }

        @Override
        public <T extends CustomPacketPayload> void toClient(CustomPacketPayload.Type<T> type, StreamCodec<ByteBuf, T> codec) {
            ClientPlayNetworking.registerGlobalReceiver(type, (news, context) -> FarkleClient.receive(news));
        }
    }
}
