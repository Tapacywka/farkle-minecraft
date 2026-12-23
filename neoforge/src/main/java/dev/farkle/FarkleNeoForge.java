package dev.farkle;

import dev.farkle.client.FarkleClient;
import dev.farkle.compat.EasyNpc;
import dev.farkle.table.TableNet;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.LootTableLoadEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@Mod(Constants.MOD_ID)
public class FarkleNeoForge {

    public FarkleNeoForge(IEventBus modBus) {
        modBus.addListener(FarkleNeoForge::register);
        modBus.addListener(FarkleNeoForge::addToCreativeTab);
        modBus.addListener(FarkleNeoForge::registerPayloads);
        TableNet.toPlayer = PacketDistributor::sendToPlayer;
        TableNet.toServer = PacketDistributor::sendToServer;
        NeoForge.EVENT_BUS.addListener(FarkleNeoForge::addDice);
        EasyNpc.register();
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("3")
                .playToServer(TableNet.Request.TYPE, TableNet.Request.CODEC,
                        (request, context) -> TableNet.receive((ServerPlayer) context.player(), request))
                .playToServer(TableNet.Handle.TYPE, TableNet.Handle.CODEC,
                        (handle, context) -> TableNet.receive((ServerPlayer) context.player(), handle))
                .playToServer(TableNet.Inspect.TYPE, TableNet.Inspect.CODEC,
                        (inspect, context) -> TableNet.receive((ServerPlayer) context.player(), inspect))
                .playToClient(TableNet.Look.TYPE, TableNet.Look.CODEC, (look, context) -> FarkleClient.receive(look))
                .playToClient(TableNet.State.TYPE, TableNet.State.CODEC, (state, context) -> FarkleClient.receive(state))
                .playToClient(TableNet.Steps.TYPE, TableNet.Steps.CODEC, (steps, context) -> FarkleClient.receive(steps))
                .playToClient(TableNet.Around.TYPE, TableNet.Around.CODEC, (around, context) -> FarkleClient.receive(around))
                .playToClient(TableNet.Pick.TYPE, TableNet.Pick.CODEC, (pick, context) -> FarkleClient.receive(pick))
                .playToClient(TableNet.Watch.TYPE, TableNet.Watch.CODEC, (watch, context) -> FarkleClient.receive(watch));
    }

    private static void addDice(LootTableLoadEvent event) {
        DiceLoot.add(event.getName(), pool -> event.getTable().addPool(pool.name("farkle_dice").build()));
    }

    private static void register(RegisterEvent event) {
        event.register(Registries.BLOCK, helper -> FarkleMod.registerBlocks(helper::register));
        event.register(Registries.ITEM, helper -> FarkleMod.registerItems(helper::register));
        event.register(Registries.BLOCK_ENTITY_TYPE, helper -> FarkleMod.registerBlockEntities(helper::register));
    }

    private static void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(FarkleMod.DICE_TABLE_ITEM);
            event.accept(FarkleMod.DICE_BOARD_ITEM);
            event.accept(FarkleMod.POUCH);
            FarkleMod.DICE.values().forEach(event::accept);
        }
    }
}
