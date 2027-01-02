package dev.farkle.client;

import dev.farkle.FarkleConfig;
import dev.farkle.block.DiceTableBlock;
import dev.farkle.block.DiceTableBlockEntity;
import dev.farkle.game.DieKind;
import dev.farkle.table.Neighbour;
import dev.farkle.table.TableNet;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;

/** The entry points of the client. */
public final class FarkleClient {
    static final TableKeys KEYS = new TableKeys();
    /** Matches of other people, by table. */
    private static final Map<DiceTableBlockEntity, FarkleSession> WATCHED = new WeakHashMap<>();
    /** People who are about to play, by table. */
    private static final Map<DiceTableBlockEntity, TableSetup> SETUPS = new WeakHashMap<>();
    /** Those who live in this world and play somewhere, found before. */
    private static final Map<UUID, WeakReference<LivingEntity>> BODIES = new HashMap<>();
    private static long looked;
    /** The player's own match and its table, kept after the screen closes. */
    private static @Nullable FarkleSession session;
    private static WeakReference<DiceTableBlockEntity> owner = new WeakReference<>(null);
    /** Whom the player could ask at the table they have been told about last. */
    private static TableNet.@Nullable Around around;
    /** The player has used a table since they last left one. An answer may open its screen. */
    private static boolean wanted;
    /** What the server allows at its tables. */
    static FarkleConfig.Rules rules = FarkleConfig.Rules.USUAL;

    private FarkleClient() {
    }

    /** Another world begins, or none: the tables of the last one are gone. */
    public static void forget() {
        WATCHED.clear();
        SETUPS.clear();
        BODIES.clear();
        session = null;
        owner = new WeakReference<>(null);
        rules = FarkleConfig.Rules.USUAL;
        around = null;
        wanted = false;
        PlayerReach.forget();
        PouchLook.forget();
    }

    // --- what the player does ---

    public static boolean consumeKey(long window, int key, int action) {
        Minecraft mc = Minecraft.getInstance();
        return window == mc.getWindow().handle() && KEYS.consume(key, action, Util.getMillis(),
                Game.screen() instanceof FarkleScreen, Game.screen() == null && mc.level != null);
    }

    public static void inspectPouch(InteractionHand hand) {
        Game.open(new PouchScreen(hand));
    }

    /** The player uses a table. The server answers every click. */
    public static void use() {
        wanted = true;
    }

    static void leave(BlockPos table) {
        wanted = false;
        if (Minecraft.getInstance().getConnection() != null) { // a screen also closes when the connection is lost
            TableNet.toServer.accept(TableNet.Request.of(table, TableNet.Request.Kind.LEAVE, 0, 0));
        }
    }

    // --- what the server says ---

    /** Everything a table tells, on the thread of the game. */
    public static void receive(CustomPacketPayload news) {
        switch (news) {
            case TableNet.State state -> receive(state);
            case TableNet.Steps steps -> receive(steps);
            case TableNet.Around ask -> receive(ask);
            case TableNet.Pick pick -> receive(pick);
            case TableNet.Watch watch -> receive(watch);
            case TableNet.Look look -> PouchLook.receive(look);
            case TableNet.Terms terms -> rules = terms.rules();
            default -> throw new IllegalArgumentException("Not a message for the player: " + news.type().id());
        }
    }

    private static void receive(TableNet.State state) {
        if (!state.open()) {
            if (follows(state.table())) session.restore(state);
            return;
        }
        if (!wanted && !(Game.screen() instanceof FarkleScreen)) {
            leave(state.table()); // the answer to an earlier click, but the player has left since
            return;
        }
        FarkleSession at = session(state.table());
        if (at == null || !at.open(state)) return;
        Game.open(new FarkleScreen(at));
        at.show();
    }

    private static void receive(TableNet.Around news) {
        around = news;
        if (news.chosen().isPresent()) wanted = true; // the table opens for the match they have been offered
    }

    static List<Neighbour> neighbours(BlockPos table) {
        return around != null && around.table().equals(table) ? around.neighbours() : List.of();
    }

    /** The one who has offered the player a match at this table. Told only once. */
    static @Nullable UUID chosen(BlockPos table) {
        if (around == null || !around.table().equals(table)) return null;
        UUID chosen = around.chosen().orElse(null);
        around = new TableNet.Around(around.table(), around.neighbours(), Optional.empty());
        return chosen;
    }

    /** A player or whoever else has this id and is in sight, or null. */
    static @Nullable LivingEntity body(UUID id) {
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

    private static void receive(TableNet.Steps steps) {
        FarkleSession at = existing(steps.table());
        if (at != null) at.receive(steps);
    }

    private static void receive(TableNet.Pick pick) {
        FarkleSession at = existing(pick.table());
        if (at != null) at.receive(pick);
    }

    private static void receive(TableNet.Watch watch) {
        DiceTableBlockEntity entity = entity(watch.table());
        if (entity == null || !(entity.getBlockState().getBlock() instanceof DiceTableBlock block)) return;
        if (watch.shown().isEmpty()) {
            FarkleSession at = WATCHED.get(entity);
            if (at != null) at.unwatch(watch.winner()); // forgotten once the dice are off the table
            return;
        }
        if (owner.get() == entity) {
            if (Game.screen() instanceof FarkleScreen) return;
            owner = new WeakReference<>(null); // the player's own match here is over or waits on the server
        }
        FarkleSession at = new FarkleSession(watch.table().immutable(), block.surface());
        at.watch(watch.shown().get());
        WATCHED.put(entity, at);
    }

    private static @Nullable FarkleSession existing(BlockPos table) {
        return follows(table) ? session : WATCHED.get(entity(table));
    }

    private static @Nullable DiceTableBlockEntity entity(BlockPos table) {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.level != null && mc.level.getBlockEntity(table) instanceof DiceTableBlockEntity entity ? entity
                : null;
    }

    // --- before a match ---

    /** The others who sit at this table before a match, or null. */
    static @Nullable TableSetup setup(DiceTableBlockEntity table) {
        return table.isRemoved() ? null : SETUPS.get(table);
    }

    private static @Nullable TableSetup setup(BlockPos table) {
        DiceTableBlockEntity entity = entity(table);
        return entity == null ? null : setup(entity);
    }

    /** Whether this person looks at the table right now. */
    static boolean attends(BlockPos table, UUID player) {
        DiceTableBlockEntity entity = player == null ? null : entity(table);
        return entity != null && entity.isAttended(player);
    }

    static boolean laying(BlockPos table) {
        TableSetup setup = setup(table);
        return setup != null && setup.busy();
    }

    static boolean setsUp(BlockPos table, UUID player) {
        TableSetup setup = setup(table);
        return setup != null && setup.has(player);
    }

    static PackedDie @Nullable [] cup(BlockPos table, UUID player, List<DieKind> kit) {
        TableSetup setup = setup(table);
        return setup == null || player == null ? null : setup.cup(player, kit);
    }

    static @Nullable PouchSpread row(BlockPos table, UUID player) {
        TableSetup setup = setup(table);
        return setup == null ? null : setup.row(player);
    }

    static @Nullable Component company(BlockPos table) {
        TableSetup setup = setup(table);
        var level = Minecraft.getInstance().level;
        var player = setup == null || setup.anyone() == null ? null : level.getPlayerByUUID(setup.anyone());
        return player == null ? null : player.getName();
    }

    static void release(BlockPos table, UUID player) {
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
        setup.follow(table.sitters(), viewer.getUUID(), id -> match != null && match.plays(id),
                id -> viewer.level().getPlayerByUUID(id) instanceof AbstractClientPlayer player && player.isAlive()
                        && player.distanceToSqr(Vec3.atLowerCornerOf(table.getBlockPos()).add(1, 0, 1)) < 81,
                viewer.level().getGameTime(), Util.getMillis());
        if (setup.isEmpty()) SETUPS.remove(table);
    }

    /** How a person playing at one of the tables in sight sits there, or null. */
    static PlayerReach.@Nullable Seat seat(LivingEntity player) {
        // The dice and the stakes are still on their way when the table is ready for another match.
        DiceTableBlockEntity own = owner.get();
        PlayerReach.Seat seat = own != null && session.needs(player.getUUID(), SETUPS.get(own)) ? seat(own, session, player) : null;
        for (var watched : WATCHED.entrySet()) {
            if (seat != null) return seat;
            if (watched.getValue().needs(player.getUUID(), SETUPS.get(watched.getKey()))) {
                seat = seat(watched.getKey(), watched.getValue(), player);
            }
        }
        if (seat != null) return seat;
        for (var setup : SETUPS.entrySet()) {
            if (seat != null) break;
            if (setup.getKey().isRemoved() || setup.getKey().getLevel() != player.level()) continue;
            seat = setup.getValue().seat(player, setup.getKey());
        }
        // Whoever sits there ready for another match may still be glad or sad about this one.
        boolean idle = seat != null && seat.playing() == null;
        if (own != null && (seat == null || idle && session.shows(player.getUUID()))) seat = or(seat(own, session, player), seat);
        for (var watched : WATCHED.entrySet()) {
            if (seat != null && !(idle && watched.getValue().shows(player.getUUID()))) continue;
            seat = or(seat(watched.getKey(), watched.getValue(), player), seat);
        }
        return seat;
    }

    private static PlayerReach.@Nullable Seat or(PlayerReach.@Nullable Seat seat, PlayerReach.@Nullable Seat other) {
        return seat != null ? seat : other;
    }

    // A table that was broken or left behind keeps its last match for a while, but nobody sits at it.
    private static PlayerReach.@Nullable Seat seat(DiceTableBlockEntity table, FarkleSession at, LivingEntity player) {
        return table.isRemoved() || table.getLevel() != player.level() ? null : at.seat(player, table);
    }

    /** Called by every loaded table 20 times a second. */
    public static void tick(DiceTableBlockEntity table) {
        followSetup(table);
        FarkleSession at = at(table);
        if (at == null) return;
        at.tickAlone();
        if (at.deserted(table::isAttended)) WATCHED.remove(table);
    }

    // Whether this table is the one in use.
    private static boolean follows(BlockPos table) {
        return active(session) && session.table.equals(table);
    }

    private static @Nullable FarkleSession session(BlockPos table) {
        DiceTableBlockEntity entity = entity(table);
        if (entity == null || !(entity.getBlockState().getBlock() instanceof DiceTableBlock block)) return null;
        WATCHED.remove(entity);
        if (owner.get() != entity) {
            session = new FarkleSession(table.immutable(), block.surface());
            owner = new WeakReference<>(entity);
        }
        return session;
    }

    static @Nullable FarkleSession at(DiceTableBlockEntity table) {
        if (table.isRemoved()) return null;
        return owner.get() == table ? session : WATCHED.get(table);
    }

    static boolean active(FarkleSession candidate) {
        DiceTableBlockEntity table = owner.get();
        return candidate != null && candidate == session && table != null && !table.isRemoved()
                && table.getLevel() == Minecraft.getInstance().level;
    }

    public static double zoom(double fov) {
        return !active(session) ? fov : session.camera.zoom(fov, Util.getMillis());
    }

    /** How far the player has lowered what they had in their hands before they sat down, 0..1. */
    public static float handsDown() {
        return !active(session) ? 0 : session.camera.opened(Util.getMillis());
    }

    /** The same for the picture of them: they are not in it at all while the player looks into a pouch. */
    public static float handsGone() {
        return Game.screen() instanceof PouchScreen ? 1 : handsDown();
    }

    /** Whether they are still to be seen although the rest of the interface is not. */
    public static boolean lowersHands() {
        return Game.screen() instanceof FarkleScreen && handsDown() < 1;
    }

    /** Camera override while sitting at the table, or null to keep the vanilla camera. */
    public static TableCamera.@Nullable View cameraView(Vec3 pos, float yaw, float pitch) {
        return !active(session) ? null : session.view(new TableCamera.View(pos, yaw, pitch));
    }
}
