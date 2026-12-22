package dev.farkle.client;

import dev.farkle.block.DiceTableBlock;
import dev.farkle.block.DiceTableBlockEntity;
import dev.farkle.table.TableNet;
import java.lang.ref.WeakReference;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Client entry points. Only client code touches this class, so a dedicated server never loads it. */
public final class FarkleClient {

    // Kept after the screen closes, so the dice stay on the table and the bot can finish its turn later.
    private static FarkleSession session;
    static final TableKeys KEYS = new TableKeys();

    public static boolean consumeKey(long window, int key, int action) {
        Minecraft mc = Minecraft.getInstance();
        return window == mc.getWindow().getWindow() && KEYS.consume(key, action, Util.getMillis(),
                mc.screen instanceof FarkleScreen, mc.screen == null && mc.level != null);
    }
    private static WeakReference<DiceTableBlockEntity> owner = new WeakReference<>(null);

    private FarkleClient() {
    }

    public static void inspectPouch(net.minecraft.world.InteractionHand hand) {
        Minecraft.getInstance().setScreen(new PouchScreen(hand));
    }

    public static void receive(TableNet.State state) {
        if (!state.open()) {
            if (follows(state.table())) session.restore(state);
            return;
        }
        FarkleSession at = session(state.table());
        if (at == null) return;
        at.open(state);
        Minecraft.getInstance().setScreen(new FarkleScreen(at));
        at.show();
    }

    public static void receive(TableNet.Steps steps) {
        if (follows(steps.table())) session.receive(steps);
    }

    // News of a table left behind must not disturb the one in use; sitting down there again brings its state.
    private static boolean follows(BlockPos table) {
        return active(session) && session.table.equals(table);
    }

    private static FarkleSession session(BlockPos table) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getBlockEntity(table) instanceof DiceTableBlockEntity entity)
                || !(entity.getBlockState().getBlock() instanceof DiceTableBlock block)) {
            return null;
        }
        if (owner.get() != entity) {
            session = new FarkleSession(table.immutable(), block.surface());
            owner = new WeakReference<>(entity);
        }
        return session;
    }

    static FarkleSession at(DiceTableBlockEntity table) {
        return owner.get() == table && !table.isRemoved() ? session : null;
    }

    static boolean active(FarkleSession candidate) {
        DiceTableBlockEntity table = owner.get();
        return candidate != null && candidate == session && table != null && !table.isRemoved()
                && table.getLevel() == Minecraft.getInstance().level;
    }

    public static double zoom(double fov) {
        return !active(session) ? fov : session.zoom(fov);
    }

    /** Camera override while sitting at the table, or null to keep the vanilla camera. */
    public static FarkleSession.View cameraView(Vec3 pos, float yaw, float pitch) {
        return !active(session) ? null : session.view(pos, yaw, pitch);
    }
}
