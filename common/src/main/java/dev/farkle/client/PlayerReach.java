package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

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
    /** How much higher a person gets on the foot rail, and how much further the back may bend from there. */
    static final float RISE = .2f, STRETCH = .36f;
    /** Whoever sits on the floor looks down on the board and has to bend further for the same dice. */
    private static final float STOOP = .3f;
    /** For the furthest dice they also push the hips towards the table, by this much. */
    private static final float FORWARD = .22f;
    private static final float STOOL = 1.25f;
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
        Poise poise = new Poise();
        Vec3 place;

        /** Goes on from the pose of the last frame, unless they sit somewhere else now. */
        void sit(Seat next, long now) {
            if (!next.place().equals(place)) poise = new Poise();
            place = next.place();
            seat = stance(next, poise, (now - posed) / 1000f, now);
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

    // The place of the stool, or null when there is something else to sit on.
    private static @Nullable Vec3 stool(Level level, Vec3 middle, Vector3f back) {
        Vec3 at = middle.add(back.x * STOOL, -1, back.z * STOOL);
        BlockPos place = BlockPos.containing(at.add(0, .5, 0));
        return level.getBlockState(place).getCollisionShape(level, place).isEmpty() ? at : null;
    }

    /** Where hands lie that have nothing to do: one over the other on the edge of the table. */
    static Vector3f rest(boolean left) {
        return left ? new Vector3f(-.152f, .149f, .864f) : new Vector3f(.138f, .146f, .853f);
    }

    /** Where they lean on the edge of the table when their owner has got up to see better. */
    static Vector3f support(boolean left) {
        return left ? new Vector3f(-.41f, .125f, .9f) : new Vector3f(.37f, .125f, .9f);
    }

    /** Somebody at a table, and what they do there. */
    record Seat(LivingEntity player, Handwork playing, Vec3 middle, Quaternionf turn) {
        Vec3 place() {
            Vector3f back = turn.transform(new Vector3f(0, 0, SEAT));
            return middle.add(back.x, 0, back.z);
        }
    }

    // What the hands, the back and the head are meant to do at this moment, as if they weighed nothing.
    static Poise.Aim aim(Handwork playing, boolean grounded, float person, long now) {
        float rise = playing == null ? 0 : playing.rise(now);
        float t = playing == null ? -1 : playing.cycleTime(now);
        Matrix4f cup = playing == null ? null : playing.cup(now);
        DiceGather gather = playing == null ? null : playing.gathering(now);
        int ms = gather == null ? 0 : gather.elapsed(now);
        float collect = gather == null ? 0 : Ease.smooth(ms, 0, gather.contact(gather.first()))
                * (1 - Ease.smooth(ms, gather.pour, gather.withdraw));
        float press = Ease.smooth(t, .43f, CupThrow.SLAM) * (1 - Ease.smooth(t, CupThrow.REVEAL, 1.93f));
        float breath = (float) Math.sin(now * .0018 + person);
        float lean = (grounded ? .225f : .037f) + .012f * breath + .255f * press + .178f * collect;
        float look = .036f * breath, pitch = (grounded ? .315f : .17f) + .022f * breath + .24f * press + .16f * collect;
        Vector3f right = playing == null ? rest(false) : playing.hand(false, now);
        Vector3f left = playing == null ? rest(true) : playing.hand(true, now);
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
            float cover = Ease.smooth(t, .48f, CupThrow.SLAM) * (1 - Ease.smooth(t, CupThrow.REVEAL, 1.83f));
            // Approach the near wall, curl over the base during inversion and arc back around the rim.
            Vector3f side = new Vector3f(.1f * (1 - cover), .028f + .142f * cover, .197f - .014f * cover);
            right.lerp(touch(cup, center, side, false), grip);
            float arc = 4 * grip * (1 - grip);
            right.add(0, .084f * arc, .112f * arc);
            support = (gather == null ? Ease.smooth(t, -.4f, -.04f) : Ease.smooth(ms, gather.withdraw, gather.duration))
                    * (1 - Ease.smooth(t, .32f, .69f));
            if (gather != null) {
                float follow = gather.reaching(ms);
                if (gather.stowing) support = 0;
                left.lerp(gather.fist(ms), follow);
            }
            left.lerp(touch(cup, center, new Vector3f(-.192f, .067f, .117f), true), support);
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
        // For what lies far away they get up a little.
        float near = Math.min(right.z, left.z);
        float far = .9f * Ease.soft(.36f - near, 0, .42f) + .55f * Ease.soft(.14f - near, 0, .15f);
        // The cup goes higher than somebody on a stool can lift it to the side.
        far = Math.max(far, .6f * Ease.soft(right.y - .5f, 0, .3f));
        if (far > rise) {
            lean += .11f * (far - rise);
            rise = far;
        }
        return new Poise.Aim(right, left, grip, support, lean, pitch, look, rise);
    }

    // Where a hand touches the cup on one of its sides.
    private static Vector3f touch(Matrix4f cup, Vector3f center, Vector3f side, boolean left) {
        return Grip.touch(cup, CupThrow.HALF, Grip.Arms.OTHERS.way(center, left), side.normalize(), ARM_HALF);
    }

    // From the foot rail of the stool the legs lift the body; on the floor it is high enough above the board already.
    private static float neck(boolean grounded, float unit, float rise) {
        return grounded ? 13 * unit + .035f : NECK + RISE * Math.min(1, rise);
    }

    static Vector3f waist(boolean grounded, float unit, float rise) {
        return new Vector3f(0, neck(grounded, unit, rise) - 12 * unit, SEAT - FORWARD * Math.max(0, rise - 1));
    }

    /** How the back is best held for what the hands do. */
    static Torso back(Poise.Aim aim, boolean grounded, float unit) {
        Vector3f waist = waist(grounded, unit, aim.rise());
        float most = Torso.BEND + STRETCH * aim.rise() + (grounded ? STOOP : 0);
        return Torso.working(waist, unit, aim.lean(), most, aim.right(), aim.left());
    }

    static Stance stance(Seat seat, Poise poise, float seconds, long now) {
        LivingEntity player = seat.player;
        float unit = SCALE * player.getScale() / 16;
        boolean grounded = onFloor(player.level(), seat.place().add(0, .05, 0));
        float person = player.getId();
        Poise.Aim later = aim(seat.playing, grounded, person, now + Poise.LEAD);
        poise.step(aim(seat.playing, grounded, person, now), aim(seat.playing, grounded, person, now + Poise.GLANCE), later,
                back(later, grounded, unit).turn(), seconds);
        float neck = neck(grounded, unit, poise.rise());
        Torso torso = new Torso(waist(grounded, unit, poise.rise()), poise.turn(), unit);
        Vector3f back = seat.turn.transform(new Vector3f(0, 0, 1));
        // The eyes stay on the dice while the back bends further than usual.
        float pitch = poise.pitch() + .45f * Math.max(0, torso.bend() - poise.lean());
        float forward = SEAT - torso.waist().z;
        return new Stance(player,
                seat.place().add(-back.x * forward, neck - 1.501 * SCALE * player.getScale(), -back.z * forward),
                (float) Mth.atan2(back.x, -back.z) * Mth.RAD_TO_DEG, 1, 1, grounded, poise.lean(), torso,
                pitch, poise.look(), 1, 1, poise.right(), poise.left(),
                grounded ? null : stool(player.level(), seat.middle, back));
    }

    /**
     * Somebody on their feet who holds something in front of them.
     *
     * @param up   how far the hands have come up from where they hang, 0..1
     * @param look what they look at
     */
    static Stance standing(LivingEntity player, Vector3f left, Vector3f right, float up, Vector3f look) {
        float unit = SCALE * player.getScale() / 16;
        Torso torso = new Torso(waist(false, unit, 0), new Quaternionf(), unit);
        Vector3f way = torso.neck().add(0, 4 * unit, 0).sub(look);
        // On the way up they bend instead of cutting through the body.
        float out = .3f * up * (1 - up);
        return new Stance(player, Vec3.ZERO, 0, 0, 0, false, 0, torso, (float) Math.atan2(way.y, way.z),
                (float) Math.atan2(-way.x, way.z), .6f * up, Stance.taken(up),
                right == null ? Stance.hanging(torso, 1) : Stance.hanging(torso, 1).lerp(right, up).add(0, 0, -out),
                Stance.hanging(torso, -1).lerp(left, up).add(0, 0, -out), null);
    }

    /** Where somebody on their feet holds something, a little in front of the hand. */
    static Vector3f holding(LivingEntity player, boolean left) {
        float unit = SCALE * player.getScale() / 16;
        Torso torso = new Torso(waist(false, unit, 0), new Quaternionf(), unit);
        return torso.shoulder(left ? -1 : 1, 6).add(0, -9 * unit, -5.5f * unit);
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
