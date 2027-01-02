package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.farkle.compat.PouchSlot;
import dev.farkle.DicePouch;
import dev.farkle.game.PouchKind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The dice pouch that somebody wears hangs on the left side of their belt while they are on their feet. As they sit down at a
 * table their hand takes it along to the place it has there.
 */
public final class Belt extends RenderLayer<AvatarRenderState, PlayerModel> {
    /**
     * What it swings around, from the middle of the waist in pixels of the model and with the axes of table space, and how far
     * below that its cord is. It hangs where Beltborne Lanterns has its lantern: the middle of both is in the same place.
     */
    private static final Vector3f PLACE = new Vector3f(-4, 3.2f, -1.6f);
    private static final float BELOW = .84f;
    /** The size of the pouch on the belt, compared to that on a table: three pixels of the model wide, like that lantern. */
    private static final float SIZE = .686f;
    private static final Map<Player, Sway> SWAYS = new WeakHashMap<>();

    public Belt(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
        super(parent);
    }

    /** Called for every player once a tick. */
    public static void tick(AbstractClientPlayer player) {
        if (PouchSlot.of(player).shown()) SWAYS.computeIfAbsent(player, one -> new Sway()).step(player);
        else SWAYS.remove(player);
    }

    /** Where it hangs on this player: armour pushes it outwards. */
    private static Vector3f place(LivingEntity player) {
        float armour = armoured(player, EquipmentSlot.CHEST) ? 1 : armoured(player, EquipmentSlot.LEGS) ? .5f : 0;
        return new Vector3f(PLACE).add(-armour, 0, -armour);
    }

    private static boolean armoured(LivingEntity player, EquipmentSlot slot) {
        ItemStack worn = player.getItemBySlot(slot);
        return HumanoidArmorLayer.shouldRender(worn, slot) && !worn.has(DataComponents.GLIDER);
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector buffers, int light, AvatarRenderState state, float headYaw, float headPitch) {
        var level = Minecraft.getInstance().level;
        if (level == null || state.isInvisible || !(level.getEntity(state.id) instanceof AbstractClientPlayer player)) return;
        if (PlayerReach.seated(player)) return;
        var worn = PouchSlot.of(player);
        if (!worn.shown() || !DicePouch.is(worn.look())) return;
        pose.pushPose();
        var body = getParentModel().body;
        body.translateAndRotate(pose);
        Vector3f at = place(player);
        pose.translate(-at.x / 16, (12 - at.y) / 16, at.z / 16);
        // The space of a model has x and y the other way round.
        pose.scale(-1, -1, 1);
        hang(player, DicePouch.make(worn.look()), SIZE, BELOW / 16, 1, PlayerReach.partialTick(), pose, buffers, light);
        pose.popPose();
    }

    /**
     * From what it swings around downwards.
     *
     * @param below how far below that the cord is, in blocks
     * @param free  how much of its swinging is to be seen, 0..1
     */
    private static void hang(Player player, PouchKind make, float size, float below, float free, float partialTick, PoseStack pose,
                             SubmitNodeCollector buffers, int light) {
        Sway sway = SWAYS.get(player);
        if (sway != null && free > 0) {
            pose.last().rotate(Axis.XP.rotation(free * sway.pitch(partialTick)));
            pose.last().rotate(Axis.ZP.rotation(free * sway.roll(partialTick)));
        }
        pose.translate(0, -below - PouchMotion.HEM * size, 0);
        pose.scale(size, size, size);
        Props.pouch(make, 0, pose, buffers, light);
    }

    /**
     * The left hand is where the pouch hangs by a seat, or on its way there.
     *
     * @param near how near to that it is, 0..1
     */
    record Hanging(Sitting way, float near) implements Handwork {
        @Override
        public Vector3f hand(boolean left, long now) {
            Vector3f rest = way.ready(left);
            if (!left) return rest;
            var home = PouchMotion.Home.seat(way.spot());
            // Around the edge of the table.
            return rest.lerp(PouchMotion.neck(PouchMotion.bag(home.from(), home), true, Grip.Arms.OTHERS), near)
                    .add(0, 0, .4f * near * (1 - near));
        }
    }

    /**
     * The pouch of somebody who sits down at a table, sits there or gets up.
     *
     * @param make  of the pouch
     * @param spot  its place there, see Sitting
     * @param inUse whether it is on the board or in their hands
     * @param way   how far it is on its way from the belt to that place, 0..1
     */
    record Beside(PouchKind make, Vector3f spot, boolean inUse, float way) {
        /** @param belt where it hangs on the belt, see place */
        private static Vector3f cord(Vector3f belt, Vector3f spot, Torso torso, float way) {
            return torso.turn().transform(new Vector3f(belt).sub(0, BELOW, 0).mul(torso.unit())).add(torso.waist())
                    .lerp(new Vector3f(spot).add(0, PouchMotion.SMALL * PouchMotion.HEM, 0), way)
                    .add(-.2f * 4 * way * (1 - way), 0, 0);
        }

        /** How this body brings the pouch to its place with its left hand. */
        static Posture carrying(Posture body, Vector3f belt, Vector3f spot, float way, float hold) {
            return hold <= 0 ? body : body.holding(cord(belt, spot, body.torso(), way).add(-.07f, -.02f, 0), hold);
        }

        /** @param hold how firmly the hand holds it, 0..1 */
        Posture carried(LivingEntity player, Posture body, float hold) {
            return inUse ? body : carrying(body, place(player), spot, way, hold);
        }

        /** @param pose table space */
        void render(LivingEntity player, Torso torso, float partialTick, PoseStack pose, SubmitNodeCollector buffers, int light) {
            if (inUse || !(player instanceof Player person)) return;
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
