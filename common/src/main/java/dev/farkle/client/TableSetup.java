package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.game.DieKind;
import dev.farkle.table.Pouch;
import dev.farkle.table.Sitter;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The other people at a table before a match: how they sit, their cups and the pouches they choose their dice from. */
final class TableSetup {
    /** A row that no match has taken over by then is cleared away. */
    private static final int GIVE_UP_MS = 4000;

    private static final class Place {
        final int facing;
        final PouchSpread.Side side;
        List<DieKind> cup = List.of();
        boolean ownDice;                // they play with what comes out of their pouch
        FarkleSession.PackedDie[] packed;
        PouchSpread spread;
        CupUnload unload;
        long handled = Long.MIN_VALUE;  // the pouch that has been shown already
        long finished = -1;

        Place(Vec3 middle, int facing) {
            this.facing = facing;
            side = new PouchSpread.Side(middle, turn(facing));
        }

        FarkleSession.PackedDie[] dice() {
            if (packed != null && kinds(packed, cup)) return packed;
            return cup.isEmpty() ? null : FarkleSession.fresh(cup);
        }
    }

    final Vec3 middle;
    private final BlockPos table;
    private final TableAudio audio = new TableAudio();
    private final Map<UUID, Place> places = new LinkedHashMap<>();
    /** Whoever plays against the bot has them come while the pouch goes back to the belt. */
    private Stranger stranger;
    /** They have gone over to the match already, although the pouch of their opponent is still known here. */
    private boolean gone;

    TableSetup(BlockPos table, double surface) {
        this.table = table;
        middle = new Vec3(1, surface, 1);
    }

    static Quaternionf turn(int facing) {
        var forward = Direction.from2DDataValue(facing).getNormal();
        return new Quaternionf().rotationY(Mth.PI - (float) Mth.atan2(-forward.getX(), forward.getZ()));
    }

    /** Whether these are the same dice in any order. */
    static boolean kinds(FarkleSession.PackedDie[] packed, List<DieKind> kit) {
        return packed != null && Arrays.stream(packed).map(FarkleSession.PackedDie::kind).sorted().toList()
                .equals(kit.stream().sorted().toList());
    }

    boolean isEmpty() {
        return places.isEmpty() && stranger == null;
    }

    /** Whether something is still being put away or taken out of sight. Matches wait for that. */
    boolean busy(long now) {
        for (Place place : places.values()) if (place.spread != null || place.unload != null) return true;
        return false;
    }

    boolean has(UUID player) {
        return player != null && places.containsKey(player);
    }

    /** Somebody who sits here, or null. */
    UUID anyone() {
        return places.isEmpty() ? null : places.keySet().iterator().next();
    }

    /** The dice in this person's cup when they are these, or null. */
    FarkleSession.PackedDie[] cup(UUID player, List<DieKind> kit) {
        Place place = places.get(player);
        if (place == null) return null;
        var packed = place.spread != null && place.spread.packed() != null ? place.spread.packed() : place.packed;
        return kinds(packed, kit) ? packed : null;
    }

    /** The six dice this person has laid out to throw at once, or null. */
    PouchSpread row(UUID player) {
        Place place = places.get(player);
        return place != null && place.spread != null && place.spread.pouch().end() == Pouch.End.THROW ? place.spread : null;
    }

    private Place lonely(long now) {
        for (Place place : places.values()) if (place.spread != null && place.spread.hiding(now)) return place;
        return null;
    }

    private void expectStranger(long now) {
        Place host = lonely(now);
        if (host == null) gone = false;
        if (stranger == null && host != null && !gone) {
            var across = new Quaternionf(host.side.turn()).rotateY(Mth.PI);
            stranger = new Stranger(table);
            stranger.follow(() -> lonely(net.minecraft.Util.getMillis()) != null,
                    body -> new PlayerReach.Seat(body, null, Vec3.atLowerCornerOf(table).add(middle), across));
        }
        if (stranger == null) return;
        stranger.tick();
        if (stranger.gone(now) && host == null) stranger = null;
    }

    Stranger handOver() {
        Stranger coming = stranger;
        gone = coming != null;
        stranger = null;
        return coming;
    }

    /** The match goes on with that row. */
    void release(UUID player) {
        places.remove(player);
    }

    // Nobody has come to play: the dice of the pouch go back into it, if their owner is there to do that.
    private void unload(Place place, long now) {
        var dice = place.dice();
        if (dice != null && place.spread == null && place.unload == null) {
            place.unload = new CupUnload(dice, place.side, true, audio, now);
        }
    }

    /**
     * Called 20 times a second with those who sit here according to the server; the viewer sees to their own pouch.
     *
     * @param idle whether this person is around and does not play here
     */
    void follow(List<Sitter> sitters, UUID viewer, java.util.function.Predicate<UUID> idle, long gameTime, long now) {
        for (Sitter sitter : sitters) {
            if (sitter.player().equals(viewer)) continue;
            Place place = places.get(sitter.player());
            if (place == null || place.facing != sitter.facing() && place.spread == null) {
                places.put(sitter.player(), place = new Place(middle, sitter.facing()));
            }
            if (sitter.cup().isEmpty() && !place.cup.isEmpty()) unload(place, now);
            place.cup = sitter.cup();
            place.ownDice |= place.cup.isEmpty();
            Pouch pouch = sitter.pouch().orElse(null);
            if (pouch != null && pouch.opened() != place.handled && place.spread == null && place.unload == null) {
                place.handled = pouch.opened();
                // One who comes by later finds it open already.
                long age = Math.max(0, gameTime - pouch.opened()) * 50;
                boolean late = age > 1500;
                if (late && pouch.end() != Pouch.End.OPEN) continue;
                place.packed = null;
                place.finished = -1;
                place.spread = new PouchSpread(late ? pouch.putBack() : Pouch.open(pouch.dice(), pouch.opened()), place.side, true, audio,
                        late ? now - age : now, now);
            }
            if (place.spread == null) continue;
            if (pouch != null && pouch.opened() == place.handled) place.spread.follow(pouch, now);
            else if (place.spread.pouch().end() == Pouch.End.OPEN) place.spread.close(Pouch.End.CANCEL, now);
        }
        for (Iterator<Map.Entry<UUID, Place>> all = places.entrySet().iterator(); all.hasNext(); ) {
            var entry = all.next();
            Place place = entry.getValue();
            boolean sits = sitters.stream().anyMatch(s -> s.player().equals(entry.getKey()));
            if (place.spread != null) {
                if (!sits && place.spread.pouch().end() == Pouch.End.OPEN) place.spread.close(Pouch.End.CANCEL, now);
                if (!place.spread.done(now)) continue;
                if (place.finished < 0) place.finished = now;
                if (place.spread.pouch().end() == Pouch.End.THROW && now - place.finished < GIVE_UP_MS) continue;
                place.packed = place.spread.packed();
                place.spread = null;
            }
            if (!sits && place.ownDice && !place.cup.isEmpty() && idle.test(entry.getKey())) {
                unload(place, now);
                place.cup = List.of();
            }
            if (place.unload != null && place.unload.done(now)) {
                place.unload = null;
                place.packed = null;
            }
        }
        // While one is still busy the others keep their places too: the match shows them all at once.
        expectStranger(now);
        if (!busy(now)) places.keySet().removeIf(id -> sitters.stream().noneMatch(s -> s.player().equals(id)));
        audio.playDue(now, table);
    }

    void render(long now, PoseStack pose, MultiBufferSource buffers, int light) {
        for (Place place : places.values()) {
            if (place.unload != null) {
                place.unload.render(now, pose, buffers, light);
                continue;
            }
            if (place.spread != null) place.spread.render(now, null, null, pose, buffers, light);
            if (place.spread != null && place.spread.gathering(now) != null) continue;
            var dice = place.spread != null ? place.spread.done(now) ? place.spread.packed() : null : place.dice();
            DiceTableRenderer.cup(place.side, CupCycle.parked(), dice, dice == null ? 0 : dice.length, pose, buffers, light);
        }
        if (stranger != null) stranger.renderAlone(now, pose, buffers, light);
    }

    /** How this person sits here, or null. */
    PlayerReach.Seat seat(LivingEntity player) {
        Place place = places.get(player.getUUID());
        return place == null ? null : new PlayerReach.Seat(player, place.unload != null ? place.unload : place.spread,
                Vec3.atLowerCornerOf(table).add(middle), place.side.turn());
    }
}
