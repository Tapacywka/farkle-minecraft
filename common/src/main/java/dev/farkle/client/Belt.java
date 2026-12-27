package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.farkle.compat.PouchSlot;
import dev.farkle.DicePouch;
import dev.farkle.game.PouchKind;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The dice pouch that somebody wears hangs on the left side of their belt while they are on their feet. As they sit down at a
 * table their hand takes it along to the place it has there.
 */
public final class Belt extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    /**
     * What it swings around, from the middle of the waist in pixels of the model and with the axes of table space, and how far
     * below that its cord is. It hangs where Beltborne Lanterns has its lantern: the middle of both is in the same place.
     */
    private static final Vector3f PLACE = new Vector3f(-4, 3.2f, -1.6f);
    private static final float BELOW = .84f;
    /** The size of the pouch on the belt, compared to that on a table: three pixels of the model wide, like that lantern. */
    private static final float SIZE = .686f;
    private static final Map<Player, Sway> SWAYS = new WeakHashMap<>();

    public Belt(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    /** Called for every player once a tick. */
    public static void tick(AbstractClientPlayer player) {
        if (PouchSlot.of(player).shown()) SWAYS.computeIfAbsent(player, one -> new Sway()).step(player);
        else SWAYS.remove(player);
    }

    /** Where it hangs on this player: armour pushes it outwards. */
    private static Vector3f place(LivingEntity player) {
        float armour = player.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof ArmorItem ? 1
                : player.getItemBySlot(EquipmentSlot.LEGS).getItem() instanceof ArmorItem ? .5f : 0;
        return new Vector3f(PLACE).add(-armour, 0, -armour);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, float swing,
                       float swingAmount, float partialTick, float age, float headYaw, float headPitch) {
        if (player.isInvisible() || PlayerReach.seated(player)) return;
        var worn = PouchSlot.of(player);
        if (!worn.shown() || !DicePouch.is(worn.pouch())) return;
        pose.pushPose();
        var body = getParentModel().body;
        body.translateAndRotate(pose);
        Vector3f at = place(player);
        pose.translate(-at.x / 16, (12 - at.y) / 16, at.z / 16);
        // The space of a model has x and y the other way round.
        pose.scale(-1, -1, 1);
        hang(player, DicePouch.make(worn.pouch()), SIZE, BELOW / 16, 1, partialTick, pose, buffers, light);
        pose.popPose();
    }

    /**
     * From what it swings around downwards.
     *
     * @param below how far below that the cord is, in blocks
     * @param free  how much of its swinging is to be seen, 0..1
     */
    private static void hang(Player player, PouchKind make, float size, float below, float free, float partialTick, PoseStack pose,
                             MultiBufferSource buffers, int light) {
        Sway sway = SWAYS.get(player);
        if (sway != null && free > 0) {
            pose.mulPose(Axis.XP.rotation(free * sway.pitch(partialTick)));
            pose.mulPose(Axis.ZP.rotation(free * sway.roll(partialTick)));
        }
        pose.translate(0, -below - PouchMotion.HEM * size, 0);
        pose.scale(size, size, size);
        Props.pouch(make, 0, pose, buffers, light);
    }

    /** The left hand stays with the pouch until its owner has sat down. */
    record Hanging(Vector3f spot, Vector3f rest) implements Handwork {
        Hanging(Sitting way) {
            this(way.spot(), way.ready(false));
        }

        @Override
        public Vector3f hand(boolean left, long now) {
            var home = PouchMotion.Home.seat(spot);
            return left ? PouchMotion.neck(PouchMotion.bag(home.from(), home), true, Grip.Arms.OTHERS) : new Vector3f(rest);
        }
    }

    /**
     * The pouch of somebody who sits down at a table, sits there or gets up.
     *
     * @param make  of the pouch
     * @param spot  its place there, see Sitting
     * @param inUse whether it is on the board or in their hands
     * @param up    whether they have sat there already, so that they are getting up
     */
    record Beside(PouchKind make, Vector3f spot, boolean inUse, boolean up) {
        // How far it is on its way from the belt.
        private static float way(float amount, boolean up) {
            return up ? Ease.smooth(amount, .1f, .55f) : Ease.smooth(amount, .2f, .85f);
        }

        /** @param belt where it hangs on the belt, see place */
        private static Vector3f cord(Vector3f belt, Vector3f spot, Torso torso, float way) {
            return torso.turn().transform(new Vector3f(belt).sub(0, BELOW, 0).mul(torso.unit())).add(torso.waist())
                    .lerp(new Vector3f(spot).add(0, PouchMotion.SMALL * PouchMotion.HEM, 0), way)
                    .add(-.2f * 4 * way * (1 - way), 0, 0);
        }

        /** How this body gets up or sits down with the pouch in its left hand. */
        static Posture carrying(Posture body, Vector3f belt, Vector3f spot, float amount, boolean up) {
            float hold = up ? Ease.smooth(amount, 0, .1f) * (1 - Ease.smooth(amount, .55f, 1))
                    : Ease.smooth(amount, 0, .2f) * (1 - Ease.smooth(amount, .85f, 1));
            return body.holding(cord(belt, spot, body.torso(), way(amount, up)).add(-.07f, -.02f, 0), hold);
        }

        Posture carried(LivingEntity player, Posture body, float amount) {
            return inUse ? body : carrying(body, place(player), spot, amount, up);
        }

        /** @param pose table space */
        void render(LivingEntity player, Torso torso, float amount, float partialTick, PoseStack pose, MultiBufferSource buffers,
                    int light) {
            if (inUse || !(player instanceof Player person)) return;
            float way = way(amount, up);
            // One that comes out of a pocket grows on the way.
            float size = Mth.lerp(way, PouchSlot.of(person).shown() ? SIZE * 16 * torso.unit() : 0, PouchMotion.SMALL);
            if (size <= 0) return;
            Vector3f at = cord(place(player), spot, torso, way);
            float below = (1 - way) * BELOW * torso.unit();
            pose.pushPose();
            pose.translate(at.x, at.y + below, at.z);
            hang(person, make, size, below, 1 - way, partialTick, pose, buffers, light);
            pose.popPose();
        }
    }
}
