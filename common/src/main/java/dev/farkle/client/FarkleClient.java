package dev.farkle.client;

import dev.farkle.block.DiceTableBlock;
import dev.farkle.block.DiceTableBlockEntity;
import dev.farkle.table.TableNet;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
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
    /** Matches of other people, by table. */
    private static final Map<DiceTableBlockEntity, FarkleSession> WATCHED = new WeakHashMap<>();
    /** People who are about to play, by table. */
    private static final Map<DiceTableBlockEntity, TableSetup> SETUPS = new WeakHashMap<>();

    /** Whom the player could ask at the table they have been told about last. */
    private static TableNet.Around around;
    /** Those who live in this world and play somewhere, so they need not be looked for in every frame. */
    private static final Map<java.util.UUID, WeakReference<LivingEntity>> BODIES = new java.util.HashMap<>();
    private static long looked;

    /** The player has used a table since they last left one, so an answer may open its screen. */
    private static boolean wanted;

    private FarkleClient() {
    }

    public static void inspectPouch(net.minecraft.world.InteractionHand hand) {
        Minecraft.getInstance().setScreen(new PouchScreen(hand));
    }

    /** The player uses a table. The server answers every click, and with a slow connection several are on their way. */
    public static void use() {
        wanted = true;
    }

    static void leave(BlockPos table) {
        wanted = false;
        if (Minecraft.getInstance().getConnection() != null) { // a screen also closes when the connection is lost
            TableNet.toServer.accept(TableNet.Request.of(table, TableNet.Request.Kind.LEAVE, 0, 0));
        }
    }

    public static void receive(TableNet.State state) {
        if (!state.open()) {
            if (follows(state.table())) session.restore(state);
            return;
        }
        if (!wanted && !(Minecraft.getInstance().screen instanceof FarkleScreen)) {
            leave(state.table()); // the answer to an earlier click, but the player has left since
            return;
        }
        FarkleSession at = session(state.table());
        if (at == null || !at.open(state)) return;
        Minecraft.getInstance().setScreen(new FarkleScreen(at));
        at.show();
    }

    public static void receive(TableNet.Around news) {
        around = news;
        if (news.chosen().isPresent()) wanted = true; // the table opens for the match they have been offered
    }

    static java.util.List<dev.farkle.table.Neighbour> neighbours(BlockPos table) {
        return around != null && around.table().equals(table) ? around.neighbours() : java.util.List.of();
    }

    /** The one who has offered the player a match at this table. Told only once. */
    static java.util.UUID chosen(BlockPos table) {
        if (around == null || !around.table().equals(table)) return null;
        java.util.UUID chosen = around.chosen().orElse(null);
        around = new TableNet.Around(around.table(), around.neighbours(), java.util.Optional.empty());
        return chosen;
    }

    /** A player or whoever else has this id and is in sight, or null. */
    static LivingEntity body(java.util.UUID id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) return null;
        if (mc.level.getPlayerByUUID(id) instanceof LivingEntity player) return player;
        var known = BODIES.get(id);
        LivingEntity body = known == null ? null : known.get();
        if (body != null && !body.isRemoved() && body.level() == mc.level) return body;
        long now = Util.getMillis();
        if (now - looked < 100) return null;
        looked = now;
        BODIES.values().removeIf(ref -> ref.get() == null || ref.get().isRemoved());
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || !entity.getUUID().equals(id)) continue;
            BODIES.put(id, new WeakReference<>(living));
            return living;
        }
        return null;
    }

    public static void receive(TableNet.Steps steps) {
        FarkleSession at = existing(steps.table());
        if (at != null) at.receive(steps);
    }

    public static void receive(TableNet.Pick pick) {
        FarkleSession at = existing(pick.table());
        if (at != null) at.receive(pick);
    }

    public static void receive(TableNet.Watch watch) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getBlockEntity(watch.table()) instanceof DiceTableBlockEntity entity)
                || !(entity.getBlockState().getBlock() instanceof DiceTableBlock block)) return;
        if (watch.shown().isEmpty()) {
            FarkleSession at = WATCHED.get(entity);
            if (at != null) at.unwatch(); // forgotten once the dice are off the table
            return;
        }
        if (owner.get() == entity) {
            if (mc.screen instanceof FarkleScreen) return;
            owner = new WeakReference<>(null); // the player's own match here is over or waits on the server
        }
        FarkleSession at = new FarkleSession(watch.table().immutable(), block.surface());
        at.watch(watch.shown().get());
        WATCHED.put(entity, at);
    }

    public static void receive(TableNet.Look look) {
        PouchLook.receive(look);
    }

    private static FarkleSession existing(BlockPos table) {
        if (follows(table)) return session;
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.level.getBlockEntity(table) instanceof DiceTableBlockEntity entity ? WATCHED.get(entity) : null;
    }

    // --- before a match ---

    /** The others who sit at this table before a match, or null. */
    static TableSetup setup(DiceTableBlockEntity table) {
        return table.isRemoved() ? null : SETUPS.get(table);
    }

    private static TableSetup setup(BlockPos table) {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.level != null && mc.level.getBlockEntity(table) instanceof DiceTableBlockEntity entity ? setup(entity) : null;
    }

    /** Whether this person looks at the table right now. */
    static boolean attends(BlockPos table, java.util.UUID player) {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.level != null && player != null
                && mc.level.getBlockEntity(table) instanceof DiceTableBlockEntity entity && entity.isAttended(player);
    }

    static boolean laying(BlockPos table) {
        TableSetup setup = setup(table);
        return setup != null && setup.busy(Util.getMillis());
    }

    static boolean setsUp(BlockPos table, java.util.UUID player) {
        TableSetup setup = setup(table);
        return setup != null && setup.has(player);
    }

    static FarkleSession.PackedDie[] cup(BlockPos table, java.util.UUID player, java.util.List<dev.farkle.game.DieKind> kit) {
        TableSetup setup = setup(table);
        return setup == null || player == null ? null : setup.cup(player, kit);
    }

    static PouchSpread row(BlockPos table, java.util.UUID player) {
        TableSetup setup = setup(table);
        return setup == null ? null : setup.row(player);
    }

    /** The stranger who comes to the one who puts their pouch away here, handed over to the match that begins, or null. */
    static Stranger coming(BlockPos table) {
        TableSetup setup = setup(table);
        return setup == null ? null : setup.handOver();
    }

    static net.minecraft.network.chat.Component company(BlockPos table) {
        TableSetup setup = setup(table);
        var level = Minecraft.getInstance().level;
        var player = setup == null || setup.anyone() == null ? null : level.getPlayerByUUID(setup.anyone());
        return player == null ? null : player.getName();
    }

    static void release(BlockPos table, java.util.UUID player) {
        TableSetup setup = setup(table);
        if (setup != null) setup.release(player);
    }

    private static void followSetup(DiceTableBlockEntity table) {
        var viewer = Minecraft.getInstance().player;
        if (viewer == null || !(table.getBlockState().getBlock() instanceof DiceTableBlock block)) return;
        TableSetup setup = SETUPS.get(table);
        if (setup == null) {
            if (table.sitters().stream().allMatch(s -> s.player().equals(viewer.getUUID()))) return;
            SETUPS.put(table, setup = new TableSetup(table.getBlockPos(), block.surface()));
        }
        FarkleSession match = at(table);
        setup.follow(table.sitters(), viewer.getUUID(), id -> (match == null || !match.plays(id))
                && viewer.level().getPlayerByUUID(id) instanceof AbstractClientPlayer player && player.isAlive()
                && player.distanceToSqr(Vec3.atLowerCornerOf(table.getBlockPos()).add(1, 0, 1)) < 81,
                viewer.level().getGameTime(), Util.getMillis());
        if (setup.isEmpty()) SETUPS.remove(table);
    }

    /** How a person playing at one of the tables in sight sits there, or null. */
    static PlayerReach.Seat seat(LivingEntity player) {
        for (var setup : SETUPS.entrySet()) {
            if (setup.getKey().isRemoved() || setup.getKey().getLevel() != player.level()) continue;
            var seat = setup.getValue().seat(player);
            if (seat != null) return seat;
        }
        DiceTableBlockEntity own = owner.get();
        var seat = own == null ? null : seat(own, session, player);
        for (var watched : WATCHED.entrySet()) {
            if (seat != null) break;
            seat = seat(watched.getKey(), watched.getValue(), player);
        }
        return seat;
    }

    // A table that was broken or left behind keeps its last match for a while, but nobody sits at it.
    private static PlayerReach.Seat seat(DiceTableBlockEntity table, FarkleSession at, LivingEntity player) {
        return table.isRemoved() || table.getLevel() != player.level() ? null
                : at.seat(player, table.isAttended(player.getUUID()));
    }

    /** Called by every loaded table 20 times a second. */
    public static void tick(DiceTableBlockEntity table) {
        followSetup(table);
        FarkleSession at = at(table);
        if (at == null) return;
        at.stranger.tick();
        at.tickAlone();
        if (at.deserted(table::isAttended)) WATCHED.remove(table);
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
        WATCHED.remove(entity);
        if (owner.get() != entity) {
            session = new FarkleSession(table.immutable(), block.surface());
            owner = new WeakReference<>(entity);
        }
        return session;
    }

    static FarkleSession at(DiceTableBlockEntity table) {
        if (table.isRemoved()) return null;
        return owner.get() == table ? session : WATCHED.get(table);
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
