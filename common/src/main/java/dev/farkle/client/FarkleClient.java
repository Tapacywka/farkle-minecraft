package dev.farkle.client;

import dev.farkle.block.DiceTableBlock;
import dev.farkle.block.DiceTableBlockEntity;
import java.lang.ref.WeakReference;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Client entry points. Only client code touches this class, so a dedicated server never loads it. */
public final class FarkleClient {

    // The last game is kept after the screen closes, so reopening the same table resumes it.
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

    public static void open(BlockPos table) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getBlockEntity(table) instanceof DiceTableBlockEntity entity)
                || !(entity.getBlockState().getBlock() instanceof DiceTableBlock block)) {
            return;
        }
        if (owner.get() != entity) {
            session = new FarkleSession(table.immutable(), block.surface());
            owner = new WeakReference<>(entity);
        }
        mc.setScreen(new FarkleScreen(session));
        session.show();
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
