package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.farkle.game.PouchKind;
import net.minecraft.Util;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Seats people at a table for everybody who sees them. All targets are in the seated player's table space. Whoever is
 * drawn with the model of a player can sit there, also those who live in this world.
 */
public final class PlayerReach {
    static final float SEAT = 1.22f, NECK = .445f, SCALE = .9375f;
    /** Half the width of an arm. */
    static final float ARM_HALF = 2 * SCALE / 16;
    /** How much higher a person gets on the foot rail. */
    static final float RISE = .2f;
    static final float STOOL = 1.25f;
    /** Sitting down and getting up take this long. */
    private static final int MOVE_MS = 760;
    private static @Nullable Stance current;
    private static final Map<LivingEntity, Chair> CHAIRS = new WeakHashMap<>();

    /** A seat that has been taken or left. */
    private static final class Chair {
        Stance seat;
        Glide amount = new Glide(0);
        boolean far; // too far away to glide there
        long posed;
        Seated body;
        Vec3 place;
        PouchKind pouch;
        boolean settled; // they have sat there

        /** Goes on from the pose of the last frame, unless they sit somewhere else now. */
        void sit(Seat next, long now) {
            if (!next.place().equals(place)) {
                LivingEntity person = next.player;
                body = new Seated(way(person, next.middle, next.turn), SCALE * person.getScale() / 16, person.getId());
                pouch = null;
                settled = false;
            }
            place = next.place();
            if (next.pouch != null) pouch = next.pouch; // whoever is about to leave takes it along
            settled |= amount.at(now) >= 1;
            Handwork playing = next.playing == null && pouch != null && !settled ? new Belt.Hanging(body.way) : next.playing;
            seat = stance(next, body, playing, pouch, settled, (now - posed) / 1000f, now);
            posed = now;
        }

        boolean taken() {
            return amount.end() > 0;
        }
    }

    // Whether the seat is on the floor itself. Stairs count as a chair.
    private static boolean onFloor(Level level, Vec3 seat) {
        BlockPos below = BlockPos.containing(seat).below();
        BlockState state = level.getBlockState(below);
        var shape = state.getCollisionShape(level, below);
        return !shape.isEmpty() && !(state.getBlock() instanceof StairBlock)
                && shape.min(Direction.Axis.X) <= 0 && shape.max(Direction.Axis.X) >= 1
                && shape.min(Direction.Axis.Z) <= 0 && shape.max(Direction.Axis.Z) >= 1
                && seat.y - below.getY() - shape.max(Direction.Axis.Y) < .5;
    }

    /**
     * How this person sits at a table. Everybody has a way of their own, and those who face each other never have the same.
     *
     * @param middle of the board
     * @param turn   that of their table space
     */
    static Sitting way(LivingEntity person, Vec3 middle, Quaternionf turn) {
        Vector3f back = turn.transform(new Vector3f(0, 0, 1));
        Vec3 place = middle.add(back.x * SEAT, 0, back.z * SEAT);
        Chair chair = CHAIRS.get(person);
        if (chair != null && place.equals(chair.place)) return chair.body.way;
        List<Sitting> ways = onFloor(person.level(), place.add(0, .05, 0)) ? Sitting.GROUND : Sitting.STOOL;
        long habit = person.getUUID().getLeastSignificantBits() * 31 + BlockPos.containing(middle).asLong();
        Sitting way = ways.get(2 * (Idle.chance(habit, 0) < .5f ? 0 : 1) + (back.x + back.z > 0 ? 0 : 1));
        return way.floor() || stool(person.level(), middle, back) != null ? way
                : way.with(onSeat(person.level(), middle, turn, way.spot()));
    }

    // A pouch cannot hang on a chair or a block, but it can stand on it beside its owner.
    private static Vector3f onSeat(Level level, Vec3 middle, Quaternionf turn, Vector3f otherwise) {
        Vector3f spot = new Vector3f(-.37f, 0, 1.3f);
        Vec3 above = middle.add(new Vec3(turn.transform(new Vector3f(spot))));
        var hit = level.clip(new ClipContext(above.subtract(0, .1, 0), above.subtract(0, .9, 0), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS ? otherwise : spot.setComponent(1, (float) (hit.getLocation().y - middle.y));
    }

    // The place of the stool, or null when there is something else to sit on.
    private static @Nullable Vec3 stool(Level level, Vec3 middle, Vector3f back) {
        Vec3 at = middle.add(back.x * STOOL, -1, back.z * STOOL);
        BlockPos place = BlockPos.containing(at.add(0, .5, 0));
        return level.getBlockState(place).getCollisionShape(level, place).isEmpty() ? at : null;
    }

    /** Where hands lie between two moves of a die: one over the other on the edge of the table. */
    static Vector3f rest(boolean left) {
        return left ? new Vector3f(-.152f, .2f, .875f) : new Vector3f(.138f, .2f, .865f);
    }

    /** Where they lean on the edge of the table when their owner has got up to see better. */
    static Vector3f support(boolean left) {
        return left ? new Vector3f(-.41f, .125f, .9f) : new Vector3f(.37f, .125f, .9f);
    }

    /** Somebody at a table, what they do there, and the pouch they have with them, or null. */
    record Seat(LivingEntity player, Handwork playing, Vec3 middle, Quaternionf turn, PouchKind pouch) {
        Vec3 place() {
            Vector3f back = turn.transform(new Vector3f(0, 0, 1));
            return middle.add(back.x * SEAT, 0, back.z * SEAT);
        }
    }

    /** What the hands, the back and the head are meant to do for a move at this moment, as if they weighed nothing. */
    static Poise.Aim aim(Handwork playing, Sitting way, float person, long now) {
        boolean grounded = way.floor();
        float rise = playing == null ? 0 : playing.rise(now);
        float t = playing == null ? -1 : playing.cycleTime(now);
        Matrix4f cup = playing == null ? null : playing.cup(now);
        DiceGather gather = playing == null ? null : playing.gathering(now);
        int ms = gather == null ? 0 : gather.elapsed(now);
        float collect = gather == null ? 0 : Ease.smooth(ms, 0, gather.contact(gather.first()))
                * (1 - Ease.smooth(ms, gather.pour, gather.withdraw));
        float press = Ease.smooth(t, .43f, CupThrow.SLAM) * (1 - Ease.smooth(t, CupThrow.REVEAL, 1.93f));
        float breath = Idle.breath(person, now);
        float lean = (grounded ? .225f : .037f + Seated.MANNER * way.lean()) + .012f * breath + .255f * press + .178f * collect;
        float look = .036f * breath, pitch = (grounded ? .315f : .17f) + .022f * breath + .24f * press + .16f * collect;
        Vector3f right = playing == null ? way.ready(false) : playing.hand(false, now);
        Vector3f left = playing == null ? way.ready(true) : playing.hand(true, now);
        float grip = 0, support = 0;
        lean += .11f * rise;
        pitch += .1f * rise;
        if (cup != null) {
            Vector3f center = cup.getTranslation(new Vector3f());
            float take = gather == null ? Ease.smooth(t, -CupCycle.PICKUP_MS / 1000f, -CupCycle.LIFT_MS / 1000f)
                    : Ease.smooth(ms, 0, gather.retreat);
            float release = Ease.smooth(t, CupThrow.RELEASE - .07f, CupThrow.DURATION - .055f);
            if (gather != null && gather.stowing) release = Ease.smooth(ms, gather.down, gather.duration);
            grip = take * (1 - release);
            right.lerp(touch(cup, false, t), grip);
            float arc = 4 * grip * (1 - grip);
            right.add(0, .084f * arc, .05f * arc);
            support = (gather == null ? Ease.smooth(t, -.4f, -.04f) : Ease.smooth(ms, gather.withdraw, gather.duration))
                    * (1 - Ease.smooth(t, .32f, .69f));
            if (gather != null) {
                float follow = gather.reaching(ms);
                if (gather.stowing) support = 0;
                left.lerp(gather.fist(ms), follow);
            }
            left.lerp(touch(cup, true, t), support);
            float free = 4 * support * (1 - support);
            left.add(-.06f * free, .079f * free, .02f * free);
            look += (center.x * .42f - .04f * breath) * grip;
            pitch += .098f * grip;
        }
        // The eyes rest on the die that is dealt with.
        Vector3f gaze = playing == null || cup != null ? null : playing.gaze(now);
        if (gaze != null) {
            look += .55f * (float) Math.atan2(gaze.x, SEAT - gaze.z);
            pitch += .2f + .12f * Math.max(0, gaze.z);
        }
        return new Poise.Aim(right, left, grip, support, lean, pitch, look, rise);
    }

    /** Where a hand is on the cup, seen from the middle of that. */
    static Vector3f hold(Matrix4f cup, boolean left, float t) {
        if (left) return new Vector3f(-.192f, .067f, .117f).normalize();
        // Before the chest it is held from both sides; in its corner the near wall is the one at hand.
        float corner = Ease.smooth(cup.m30(), .05f, .5f) * (1 - Ease.smooth(t, -.4f, 0)
                * (1 - Ease.smooth(t, CupThrow.SLAM, CupThrow.REVEAL)));
        Vector3f side = new Vector3f(.19f, .05f, .12f).lerp(new Vector3f(-.05f, .028f, .197f), corner);
        // From its outer side the hand turns it over, curls over the base and goes back around the rim.
        side.lerp(new Vector3f(.2f, .02f, .04f), Ease.smooth(t, .3f, .55f)
                * (1 - Ease.smooth(t, CupThrow.SLAM, CupThrow.REVEAL)));
        float cover = Ease.smooth(t, .52f, CupThrow.SLAM) * (1 - Ease.smooth(t, CupThrow.REVEAL, 1.83f));
        return side.lerp(new Vector3f(.03f, .12f, .19f), cover).normalize();
    }

    /** Where it touches the cup when the arm comes straight from its usual side. */
    static Vector3f touch(Matrix4f cup, boolean left, float t) {
        var arms = Grip.Arms.OTHERS;
        Vector3f way = arms.way(cup.getTranslation(new Vector3f()), left);
        // It rolls over the edges of the cup.
        Vector3f at = new Vector3f();
        for (int i = -2; i <= 2; i++) {
            at.fma((3 - Math.abs(i)) / 9f, Grip.touch(cup, CupThrow.HALF, way, hold(cup, left, t + .018f * i), arms.half()));
        }
        return at.fma(-arms.past(), way);
    }

    private static Stance stance(Seat seat, Seated body, Handwork playing, PouchKind pouch, boolean settled, float seconds,
                                 long now) {
        LivingEntity player = seat.player;
        Posture posture = body.at(playing, seconds, now);
        boolean inUse = playing instanceof PouchSpread spread && spread.out(now);
        Vector3f back = seat.turn.transform(new Vector3f(0, 0, 1)), waist = posture.torso().waist();
        float forward = SEAT - waist.z, neck = waist.y + 12 * posture.torso().unit();
        return new Stance(player,
                seat.place().add(-back.x * forward, neck - 1.501 * SCALE * player.getScale(), -back.z * forward),
                (float) Mth.atan2(back.x, -back.z) * Mth.RAD_TO_DEG, 1, posture, 1, 1,
                body.way.floor() ? null : stool(player.level(), seat.middle, back),
                pouch == null ? null : new Belt.Beside(pouch, body.way.spot(), inUse, settled));
    }

    /**
     * Somebody on their feet who holds something in front of them.
     *
     * @param up   how far the hands have come up from where they hang, 0..1
     * @param look what they look at
     */
    static Stance standing(LivingEntity player, Vector3f left, Vector3f right, float up, Vector3f look) {
        float unit = SCALE * player.getScale() / 16;
        Torso torso = upright(unit);
        Vector3f way = torso.neck().add(0, 4 * unit, 0).sub(look);
        // On the way up they bend instead of cutting through the body.
        float out = .3f * up * (1 - up);
        var body = new Posture(torso, 0,
                right == null ? Posture.hanging(torso, 1) : Posture.hanging(torso, 1).lerp(right, up).add(0, 0, -out),
                Posture.hanging(torso, -1).lerp(left, up).add(0, 0, -out), new Vector3f(.8f, -.55f, .35f),
                new Vector3f(-.8f, -.55f, .35f),
                Posture.standing(torso.waist(), unit), (float) Math.atan2(way.y, way.z), (float) Math.atan2(-way.x, way.z));
        return new Stance(player, Vec3.ZERO, 0, 0, body, .6f * up, Stance.taken(up), null, null);
    }

    private static Torso upright(float unit) {
        return new Torso(new Vector3f(0, NECK - 12 * unit, SEAT), new Quaternionf(), unit);
    }

    /** Where somebody on their feet holds something, a little in front of the hand. */
    static Vector3f holding(LivingEntity player, boolean left) {
        float unit = SCALE * player.getScale() / 16;
        return upright(unit).shoulder(left ? -1 : 1, 6).add(0, -9 * unit, -5.5f * unit);
    }

    /** Turns the space of the player's model into that of the table they sit at, or would sit at. */
    static void toTable(PoseStack pose, AbstractClientPlayer player) {
        float unit = SCALE * player.getScale() / 16;
        pose.scale(-1 / (16 * unit), -1 / (16 * unit), 1 / (16 * unit));
        pose.translate(0, -NECK, -SEAT);
    }

    static void forget() {
        CHAIRS.clear();
        current = null;
    }

    /** Called once for everybody about to be drawn with the model of a player. */
    public static @Nullable Stance prepare(LivingEntity player) {
        current = null;
        // One who falls, sleeps or has gone far away is shown where they are.
        boolean up = player.isAlive() && !player.isSleeping() && !player.isSpectator();
        Seat seat = up ? FarkleClient.seat(player) : null;
        Chair chair = CHAIRS.get(player);
        if (chair == null) {
            if (seat == null) return current = player instanceof AbstractClientPlayer person ? PouchLook.stance(person) : null;
            CHAIRS.put(player, chair = new Chair());
        }
        long now = Util.getMillis();
        boolean changed = chair.taken() != (seat != null);
        if (chair.seat == null && player.tickCount < 40) chair.amount = new Glide(1); // sat there before they came into sight
        else chair.amount.go(seat != null ? 1 : 0, MOVE_MS, now);
        if (seat != null) chair.sit(seat, now);
        if (changed) {
            Vec3 way = chair.seat.feet().subtract(player.position());
            chair.far = way.x * way.x + way.z * way.z > 1.5 * 1.5;
        }
        float amount = chair.amount.at(now);
        if (!up || amount <= 0 && !chair.taken() || chair.seat.feet().distanceToSqr(player.position()) > 14 * 14) {
            CHAIRS.remove(player);
            return null;
        }
        return current = chair.seat.rising(amount, chair.far);
    }

    /** Whether this person sits at a table, sits down there or gets up. */
    static boolean seated(LivingEntity player) {
        return CHAIRS.containsKey(player);
    }

    public static @Nullable Stance of(Object player) {
        return current != null && current.player() == player ? current : null;
    }

    /** Whether the one sitting at a table is in view, wherever the game believes them to be. */
    public static boolean inSight(AbstractClientPlayer player, Frustum frustum) {
        Seat seat = player.isAlive() ? FarkleClient.seat(player) : null;
        if (seat == null) return false;
        Vec3 place = seat.place();
        return frustum.isVisible(new AABB(place.add(0, -1.1, 0), place.add(0, 1.1, 0)).inflate(.9, 0, .9));
    }
}
