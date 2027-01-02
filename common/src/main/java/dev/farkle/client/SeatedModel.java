package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.farkle.mixin.PlayerModelMixin;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Puts the model of a player into a stance: the trunk and the head as they are, the limbs with elbows and knees. */
public final class SeatedModel {
    /**
     * The arms and legs of somebody in this frame.
     *
     * @param slim  whether their arms are three pixels wide
     * @param bends right arm, left arm, right leg and left leg in the space of the model
     */
    record Limbs(boolean slim, BentLimb.Bend[] bends) {
    }

    /** The outer sides of knees and elbows. No joint of a body bends the other way. */
    private static final Vector3f FRONT = new Vector3f(0, 0, -1), BACK = new Vector3f(0, 0, 1);

    private static final BentLimb[] RIGHT = skin(40, 16, 40, 32);
    private static final BentLimb[] LEFT = skin(32, 48, 48, 48);
    private static final BentLimb[] RIGHT_LEG = skin(0, 16, 0, 32);
    private static final BentLimb[] LEFT_LEG = skin(16, 48, 0, 48);

    private SeatedModel() {
    }

    private static BentLimb[] skin(int u, int v, int ou, int ov) {
        return new BentLimb[]{new BentLimb(u, v, 4, 0, 64), new BentLimb(ou, ov, 4, .25f, 64),
                new BentLimb(u, v, 3, 0, 64), new BentLimb(ou, ov, 3, .25f, 64) };
    }

    /** @param model posed by the game, as if there were no table */
    static Limbs limbs(PlayerModel model, Stance s) {
        Posture body = s.body();
        boolean slim = ((PlayerModelMixin) model).farkle$slim();
        float width = slim ? 5.5f : 6;
        Limb[] limbs = {body.arm(1, width), body.arm(-1, width), body.legs()[0], body.legs()[1]};
        ModelPart[] parts = {model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
        BentLimb.Bend[] bends = new BentLimb.Bend[4];
        for (int i = 0; i < 4; i++) {
            bends[i] = bend(body.torso(), limbs[i], i < 2 ? BACK : FRONT);
            if (s.taken() >= 1) continue;
            Quaternionf turn = new Quaternionf().rotationZYX(parts[i].zRot, parts[i].yRot, parts[i].xRot);
            // The middle of an arm is beside its pivot, and all bends start one pixel below the top.
            float middle = i > 1 ? 0 : (i == 0 ? -1 : 1) * (slim ? .5f : 1);
            Vector3f start = new Vector3f(middle, i > 1 ? 1 : -1, 0).rotate(turn).add(parts[i].x, parts[i].y, parts[i].z).div(16);
            bends[i] = bends[i].from(start, turn, s.taken());
        }
        return new Limbs(slim, bends);
    }

    // Table space has x and y the other way round.
    static BentLimb.Bend bend(Torso torso, Limb limb, Vector3f outer) {
        Vector3f at = limb.start();
        var pivot = new Vector3f(torso.waist().x - at.x, torso.waist().y + 12 * torso.unit() - at.y, at.z - torso.waist().z)
                .div(16 * torso.unit());
        return BentLimb.Bend.towards(pivot, limb.upper().mul(-1, -1, 1), new Vector3f(limb.out()).mul(-1, -1, 1), outer,
                limb.bend());
    }

    /** Whether this draws somebody with the model of a player. Only such a body can sit at a table. */
    public static boolean fits(EntityRenderer<?, ?> renderer) {
        return renderer instanceof LivingEntityRenderer<?, ?, ?> body && body.getModel() instanceof PlayerModel;
    }

    /** Applies it again if another mod has taken the pose back since the body was drawn, so that armour does not stand up. */
    public static void keep(EntityModel<?> model, Stance s) {
        if (model instanceof PlayerModel body && !WornLimbs.marked(body)) pose(body, s);
    }

    /** Turns the model's own trunk and head, so whatever is worn on them follows. For the limbs see WornLimbs. */
    static void pose(HumanoidModel<?> model, Stance s) {
        Torso torso = s.body().torso();
        // Model space has x and y the other way round.
        Vector3f neck = torso.neck().sub(torso.waist()).div(torso.unit());
        Quaternionf turn = new Quaternionf(-torso.turn().x, -torso.turn().y, torso.turn().z, torso.turn().w);
        Quaternionf look = new Quaternionf().rotationZYX(model.head.zRot, model.head.yRot, model.head.xRot)
                .slerp(new Quaternionf().rotationYXZ(s.body().look(), s.body().pitch(), 0), s.eyes());
        place(model.body, neck, turn);
        place(model.head, neck, look);
        WornLimbs.mark(model);
    }

    static void place(ModelPart part, Vector3f neck, Quaternionf turn) {
        // The angles are taken from a matrix.
        Vector3f angles = new Matrix3f().rotation(turn).getEulerAnglesZYX(new Vector3f());
        part.setPos(-neck.x, 12 - neck.y, neck.z);
        part.setRotation(angles.x, angles.y, angles.z);
    }

    static void render(PlayerModel model, Limbs bent, PoseStack pose, VertexConsumer out, int light, int overlay, int color) {
        int slim = bent.slim() ? 2 : 0;
        ModelPart[] skin = {model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
        ModelPart[] cloth = {model.rightSleeve, model.leftSleeve, model.rightPants, model.leftPants};
        BentLimb[][] limbs = {RIGHT, LEFT, RIGHT_LEG, LEFT_LEG};
        for (int i = 0; i < 4; i++) {
            int width = i < 2 ? slim : 0;
            if (!skin[i].visible) continue;
            limbs[i][width].draw(bent.bends()[i], false, pose.last(), out, light, overlay, color);
            if (cloth[i].visible) limbs[i][width + 1].draw(bent.bends()[i], false, pose.last(), out, light, overlay, color);
        }
        model.body.render(pose, out, light, overlay, color);
        model.head.render(pose, out, light, overlay, color);
    }
}
