package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.block.DiceTableBlockEntity;
import dev.farkle.game.DieKind;
import dev.farkle.game.PouchKind;
import dev.farkle.table.Pouch;
import dev.farkle.table.Sitter;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** The other people at a table before a match: how they sit, their cups and the pouches they choose their dice from. */
final class TableSetup {
    /** A row that no match has taken over by then is cleared away. */
    private static final int GIVE_UP_MS = 4000;

    private static final class Place {
        final int facing;
        final TableSide side;
        List<DieKind> cup = List.of();
        PouchKind make = PouchKind.PLAIN;
        boolean ownDice; // they play with what comes out of their pouch
        PackedDie @Nullable [] packed;
        @Nullable PouchSpread spread;
        @Nullable CupUnload unload;
        long handled = Long.MIN_VALUE; // the pouch that has been shown already
        long awaited = Long.MIN_VALUE; // one whose owner has not sat down yet
        long finished = -1;
        /** How much of the cup is there: it comes and goes with its owner. */
        final Glide shown = new Glide(0);

        Place(Vec3 middle, int facing) {
            this.facing = facing;
            side = TableSide.facing(middle, Direction.from2DDataValue(facing));
        }

        PackedDie @Nullable [] dice() {
            if (packed != null && PackedDie.same(packed, cup)) return packed;
            return cup.isEmpty() ? null : PackedDie.fresh(cup);
        }
    }

    final Vec3 middle;
    private final BlockPos table;
    private final TableAudio audio = new TableAudio();
    private final Map<UUID, Place> places = new LinkedHashMap<>();
    /** Those whose last match here can still be seen. Until it is over their cups belong to that one. */
    private Set<UUID> playing = Set.of();

    TableSetup(BlockPos table, double surface) {
        this.table = table;
        middle = new Vec3(1, surface, 1);
    }

    boolean isEmpty() {
        return places.isEmpty();
    }

    /** Whether something is still being put away or taken out of sight. Matches wait for that. */
    boolean busy() {
        for (Place place : places.values()) if (place.spread != null || place.unload != null) return true;
        return false;
    }

    boolean has(UUID player) {
        return player != null && places.containsKey(player);
    }

    /** Somebody who sits here, or null. */
    @Nullable UUID anyone() {
        for (var place : places.entrySet()) if (place.getValue().shown.end() > 0) return place.getKey();
        return null;
    }

    /** The dice in this person's cup when they are these, or null. */
    PackedDie @Nullable [] cup(UUID player, List<DieKind> kit) {
        Place place = places.get(player);
        if (place == null) return null;
        var packed = place.spread != null && place.spread.packed() != null ? place.spread.packed() : place.packed;
        return PackedDie.same(packed, kit) ? packed : null;
    }

    /** The cup this person has had in the last match stays theirs, with the same dice in it. */
    void keep(@Nullable UUID player, PackedDie @Nullable [] dice) {
        Place place = player == null ? null : places.get(player);
        if (place != null && place.packed == null) place.packed = dice;
    }

    void playing(Set<UUID> players) {
        playing = players;
    }

    /** Whether the cup for another match stands in front of this person. */
    boolean cupStands(UUID player, long now) {
        Place place = places.get(player);
        return place != null && place.unload == null && !playing.contains(player)
                && (place.spread == null || place.spread.gathering(now) == null);
    }

    /** The six dice this person has laid out to throw at once, or null. */
    @Nullable PouchSpread row(UUID player) {
        Place place = places.get(player);
        return place != null && place.spread != null && place.spread.pouch().end() == Pouch.End.THROW ? place.spread : null;
    }

    /** The match goes on with that row. */
    void release(UUID player) {
        places.remove(player);
    }

    // Nobody has come to play: the dice of the pouch go back into it, if their owner is there to do that.
    private void unload(Place place, long now) {
        var dice = place.dice();
        if (dice != null && place.spread == null && place.unload == null) {
            place.unload = new CupUnload(place.make, dice, place.side, true, audio, now);
        }
    }

    /**
     * Called 20 times a second with those who sit here according to the server; the viewer sees to their own pouch.
     *
     * @param plays whether this person plays a match here
     * @param near  whether they are around
     */
    void follow(List<Sitter> sitters, UUID viewer, Predicate<UUID> plays, Predicate<UUID> near, long gameTime, long now) {
        for (Sitter sitter : sitters) {
            if (sitter.player().equals(viewer)) continue;
            Place place = places.get(sitter.player());
            if (place == null || place.facing != sitter.facing() && place.spread == null) {
                places.put(sitter.player(), place = new Place(middle, sitter.facing()));
            }
            place.shown.go(1, FadingDice.FADE_MS, now);
            if (sitter.cup().isEmpty() && !place.cup.isEmpty()) unload(place, now);
            place.cup = sitter.cup();
            place.make = sitter.make();
            place.ownDice |= place.cup.isEmpty();
            Pouch pouch = sitter.pouch().orElse(null);
            if (pouch != null && pouch.opened() != place.handled && place.spread == null && place.unload == null) {
                if (PlayerReach.comes(FarkleClient.body(sitter.player()))) {
                    place.awaited = pouch.opened();
                    continue;
                }
                place.handled = pouch.opened();
                // One who comes by later finds it open already.
                long age = Math.max(0, gameTime - pouch.opened()) * 50;
                boolean late = age > 1500 && place.awaited != pouch.opened();
                if (late && pouch.end() != Pouch.End.OPEN) continue;
                place.packed = null;
                place.finished = -1;
                place.spread = new PouchSpread(place.make, late ? pouch.putBack() : Pouch.open(pouch.dice(), pouch.opened()),
                        place.side, true, audio, late ? now - age : now, now);
            }
            if (place.spread == null) continue;
            if (pouch != null && pouch.opened() == place.handled) place.spread.follow(pouch, now);
            else if (place.spread.pouch().end() == Pouch.End.OPEN) place.spread.close(Pouch.End.CANCEL, now);
        }
        for (Iterator<Map.Entry<UUID, Place>> all = places.entrySet().iterator(); all.hasNext();) {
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
            if (!sits && place.ownDice && !place.cup.isEmpty() && !plays.test(entry.getKey()) && near.test(entry.getKey())) {
                unload(place, now);
                place.cup = List.of();
            }
            if (place.unload != null && place.unload.done(now)) {
                place.unload = null;
                place.packed = null;
            }
        }
        // While one is still busy the others keep their places too.
        if (!busy()) places.entrySet().removeIf(entry -> gone(entry.getValue(), entry.getKey(), sitters, plays, now));
        audio.playDue(now, table);
    }

    // Those who play here have their cup in the match. That of one who has just got up disappears first.
    private static boolean gone(Place place, UUID player, List<Sitter> sitters, Predicate<UUID> plays, long now) {
        if (sitters.stream().anyMatch(s -> s.player().equals(player))) return false;
        if (plays.test(player)) return true;
        place.shown.go(0, FadingDice.FADE_MS, now);
        return place.shown.at(now) <= 0;
    }

    void render(long now, PoseStack pose, SubmitNodeCollector buffers, int light) {
        for (var each : places.entrySet()) {
            Place place = each.getValue();
            if (place.unload != null) place.unload.render(now, 1, pose, buffers, light);
            else if (place.spread != null) place.spread.render(now, 1, null, null, pose, buffers, light);
            if (!cupStands(each.getKey(), now)) continue;
            var dice = place.spread != null ? place.spread.done(now) ? place.spread.packed() : null : place.dice();
            Props.standingCup(place.make, place.side, dice, place.shown.at(now), pose, buffers, light);
        }
    }

    /** How this person sits here with that pouch, or null. */
    PlayerReach.@Nullable Seat seat(LivingEntity player, DiceTableBlockEntity at) {
        Place place = places.get(player.getUUID());
        if (place == null || place.shown.end() == 0) return null;
        return new PlayerReach.Seat(player, place.unload != null ? place.unload : place.spread, null,
                Vec3.atLowerCornerOf(table).add(middle), place.side.turn(), at.pouch(player.getUUID()), at.stay(player.getUUID()));
    }
}
