package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.DicePouch;
import dev.farkle.game.DieKind;
import dev.farkle.table.TableNet;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Another person who looks at the dice of a pouch in their hands, away from any table: the same as they see themselves. */
public final class PouchLook {
    /** Their own picture is this much larger than what they hold. */
    private static final float SIZE = .62f;
    /** And this much larger than a pouch that hangs in the hand. */
    private static final float IN_HAND = .74f;
    /** The middle of the pouch in front of the chest, in the space of a person at a table (see PlayerReach). */
    private static final Vector3f PLACE = new Vector3f(-.125f, .085f, PlayerReach.SEAT - .43f);
    /** One who has not been heard of for this long has put it away. */
    private static final int SILENCE = 3000;
    private static final Map<UUID, PouchLook> LOOKS = new HashMap<>();

    private final PouchGrip.Clock clock;
    private DieKind die, next;
    private int number;
    private float yaw, pitch, toYaw, toPitch;
    private long heard, drawn;

    private PouchLook(TableNet.Look look, long now) {
        clock = new PouchGrip.Clock(now);
        die = next = look.kind().orElse(null);
        number = look.die();
        yaw = toYaw = look.yaw();
        pitch = toPitch = look.pitch();
        drawn = heard = now;
    }

    static void forget() {
        LOOKS.clear();
    }

    static void receive(TableNet.Look look) {
        long now = Util.getMillis();
        LOOKS.values().removeIf(old -> old.clock.done(now) || now - old.heard > 2 * SILENCE);
        PouchLook at = LOOKS.get(look.player());
        if (look.open() && (at == null || at.clock.closing())) LOOKS.put(look.player(), at = new PouchLook(look, now));
        if (at != null) at.follow(look, now);
    }

    private void follow(TableNet.Look look, long now) {
        heard = now;
        if (!look.open()) {
            clock.close(now);
            return;
        }
        toYaw = look.yaw();
        toPitch = look.pitch();
        // The place in the pouch tells one draw from the next.
        if (look.die() != number) clock.draw(now);
        number = look.die();
        next = look.kind().orElse(null);
    }

    /** What this person is looking at, or null. */
    private static @Nullable PouchLook of(AbstractClientPlayer player, long now) {
        PouchLook look = LOOKS.get(player.getUUID());
        if (look == null) return null;
        if (now - look.heard > SILENCE) look.clock.close(now);
        if (look.clock.done(now)) {
            LOOKS.remove(player.getUUID());
            return null;
        }
        return player.isAlive() && player.getPose() == Pose.STANDING && !player.isPassenger() && !player.isInvisible() ? look
                : null;
    }

    private PouchGrip grip(long now) {
        if (clock.drawn(now)) die = next;
        float ease = 1 - (float) Math.exp(-Math.max(0, now - drawn) / 70f);
        drawn = now;
        yaw += (toYaw - yaw) * ease;
        pitch += (toPitch - pitch) * ease;
        return clock.grip(now, yaw, pitch);
    }

    private static Vector3f hold(PouchGrip grip, Vector3f p) {
        return new Vector3f(p).sub(grip.bag()).mul(SIZE).add(PLACE);
    }

    /** How they stand, or null when they do nothing of that kind. */
    static @Nullable Stance stance(AbstractClientPlayer player) {
        long now = Util.getMillis();
        PouchLook look = of(player, now);
        if (look == null) return null;
        PouchGrip grip = look.grip(now);
        float up = look.clock.rise(now);
        Vector3f left = hold(grip, new Vector3f(grip.bag()).add(-.17f, -.075f, .03f));
        Vector3f right = look.die == null ? null : hold(grip, grip.fist());
        return PlayerReach.standing(player, left, right, up, new Vector3f(PLACE).add(.1f, .06f, 0));
    }

    /** Draws the pouch and the die. The pose is that of the player's model. */
    public static void render(LivingEntity player, PoseStack pose, SubmitNodeCollector buffers, int light) {
        long now = Util.getMillis();
        PouchLook look = LOOKS.get(player.getUUID());
        if (look == null) return;
        PouchGrip grip = look.clock.grip(now, look.yaw, look.pitch);
        float up = look.clock.rise(now);
        pose.pushPose();
        PlayerReach.toTable(pose, player);
        // It comes from the hand it hangs in otherwise.
        ItemStack first = player.getMainHandItem(), bag = DicePouch.is(first) ? first : player.getOffhandItem();
        boolean left = (bag == first) == (player.getMainArm() == HumanoidArm.LEFT);
        Vector3f hand = PlayerReach.holding(player, left);
        Vector3f way = new Vector3f(hand).sub(PLACE).mul(1 - up);
        pose.translate(way.x, way.y, way.z);
        float size = Mth.lerp(up, IN_HAND, SIZE);
        pose.pushPose();
        pose.translate(PLACE.x, PLACE.y, PLACE.z);
        pose.last().rotate(PouchGrip.held(left).slerp(grip.tilt(), up));
        pose.scale(size, size, size);
        Props.heldPouch(DicePouch.make(bag), PouchGrip.loose(up), pose, buffers, light);
        pose.popPose();
        if (look.die != null && !look.clock.emptyHanded(now)) {
            Vector3f at = hold(grip, grip.die());
            float edge = PouchGrip.SIZE * SIZE * Math.min(1, 1.6f * up);
            pose.translate(at.x, at.y, at.z);
            pose.last().rotate(new Quaternionf(grip.wrist()).mul(grip.spin()));
            pose.scale(edge, edge, edge);
            Props.die(look.die, pose, buffers, light);
        }
        pose.popPose();
    }

    /** Whether this person stands there with an open pouch right now. */
    public static boolean shows(Stance stance) {
        return stance.moved() <= 0 && LOOKS.containsKey(stance.player().getUUID());
    }
}
