package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.resources.PlayerSkin;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Puts the model of a player into a stance: the trunk and the head as they are, the limbs with elbows and knees. */
public final class SeatedModel {
    /** The arms of the model that is drawn right now are three pixels wide. */
    private static boolean slim;
    /** Where the limbs of that model start and how they are turned without a table, in the order of the bends. */
    private static final Vector3f[] START = new Vector3f[4];
    private static final Quaternionf[] TURN = new Quaternionf[4];
    /** The outer sides of knees and elbows. No joint of a body bends the other way. */
    private static final Vector3f FRONT = new Vector3f(0, 0, -1), BACK = new Vector3f(0, 0, 1);

    static {
        for (int i = 0; i < 4; i++) {
            START[i] = new Vector3f();
            TURN[i] = new Quaternionf();
        }
    }

    private static final BentLimb[] RIGHT = limbs(40, 16, 40, 32);
    private static final BentLimb[] LEFT = limbs(32, 48, 48, 48);
    private static final BentLimb[] RIGHT_LEG = limbs(0, 16, 0, 32);
    private static final BentLimb[] LEFT_LEG = limbs(16, 48, 0, 48);

    private SeatedModel() {
    }

    private static BentLimb[] limbs(int u, int v, int ou, int ov) {
        return new BentLimb[]{new BentLimb(u, v, 4, 0, 64), new BentLimb(ou, ov, 4, .25f, 64),
                new BentLimb(u, v, 3, 0, 64), new BentLimb(ou, ov, 3, .25f, 64) };
    }

    static boolean slim(Stance s) {
        return s.player() instanceof AbstractClientPlayer person
                ? person.getSkin().model() == PlayerSkin.Model.SLIM : slim;
    }

    /** Right arm, left arm, right leg and left leg in the space of the model. */
    static BentLimb.Bend[] bends(Stance s) {
        Posture body = s.body();
        float width = slim(s) ? 5.5f : 6;
        Limb[] limbs = {body.arm(1, width), body.arm(-1, width), body.legs()[0], body.legs()[1]};
        BentLimb.Bend[] bends = new BentLimb.Bend[4];
        for (int i = 0; i < 4; i++) {
            BentLimb.Bend there = bend(body.torso(), limbs[i], i < 2 ? BACK : FRONT);
            bends[i] = s.taken() < 1 ? there.from(START[i], TURN[i], s.taken()) : there;
        }
        return bends;
    }

    // Table space has x and y the other way round.
    static BentLimb.Bend bend(Torso torso, Limb limb, Vector3f outer) {
        Vector3f at = limb.start();
        var pivot = new Vector3f(torso.waist().x - at.x, torso.waist().y + 12 * torso.unit() - at.y, at.z - torso.waist().z)
                .div(16 * torso.unit());
        return BentLimb.Bend.towards(pivot, limb.upper().mul(-1, -1, 1), new Vector3f(limb.out()).mul(-1, -1, 1), outer,
                limb.bend());
    }

    /** Keeps how the game would hold the arms and legs of the model that is drawn next. */
    private static void remember(HumanoidModel<?> model) {
        ModelPart[] limbs = {model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
        if (WornLimbs.marked(model)) return;
        for (int i = 0; i < limbs.length; i++) {
            ModelPart part = limbs[i];
            Quaternionf turn = new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot);
            // The middle of an arm is beside its pivot, and all bends start one pixel below the top.
            float middle = i > 1 ? 0 : (i == 0 ? -1 : 1) * (slim ? .5f : 1);
            START[i].set(middle, i > 1 ? 1 : -1, 0).rotate(turn).add(part.x, part.y, part.z).div(16);
            TURN[i].set(turn);
        }
    }

    /** Whether this draws somebody with the model of a player. Only such a body can sit at a table. */
    public static boolean fits(EntityRenderer<?> renderer) {
        return renderer instanceof LivingEntityRenderer<?, ?> body
                && body.getModel() instanceof PlayerModel<?>;
    }

    /** Applies the same pose again. */
    public static void poseAgain(PlayerModel<?> model, Stance s) {
        pose(model, slim, s);
    }

    /** Applies it again if another mod has taken the pose back since the body was drawn, so that armour does not stand up. */
    public static void keep(EntityModel<?> model, Stance s) {
        if (model instanceof PlayerModel<?> body && !WornLimbs.marked(body)) poseAgain(body, s);
    }

    /** Turns the model's own trunk and head, so whatever is worn on them follows. For the limbs see WornLimbs. */
    public static void pose(HumanoidModel<?> model, boolean narrow, Stance s) {
        slim = narrow;
        remember(model);
        Torso torso = s.body().torso();
        // Model space has x and y the other way round.
        Vector3f neck = torso.neck().sub(torso.waist()).div(torso.unit());
        Quaternionf turn = new Quaternionf(-torso.turn().x, -torso.turn().y, torso.turn().z, torso.turn().w);
        Quaternionf look = new Quaternionf().rotationZYX(model.head.zRot, model.head.yRot, model.head.xRot)
                .slerp(new Quaternionf().rotationYXZ(s.body().look(), s.body().pitch(), 0), s.eyes());
        place(model.body, neck, turn);
        place(model.head, neck, look);
        model.hat.copyFrom(model.head);
        if (model instanceof PlayerModel<?> skin) skin.jacket.copyFrom(model.body);
        WornLimbs.mark(model);
    }

    static void place(ModelPart part, Vector3f neck, Quaternionf turn) {
        // The angles are taken from a matrix.
        Vector3f angles = new Matrix3f().rotation(turn).getEulerAnglesZYX(new Vector3f());
        part.setPos(-neck.x, 12 - neck.y, neck.z);
        part.setRotation(angles.x, angles.y, angles.z);
    }

    public static void render(PlayerModel<?> model, Stance s, PoseStack pose, VertexConsumer out,
                              int light, int overlay, int color) {
        BentLimb.Bend[] bends = bends(s);
        int slim = slim(s) ? 2 : 0;
        ModelPart[] skin = {model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
        ModelPart[] cloth = {model.rightSleeve, model.leftSleeve, model.rightPants, model.leftPants};
        BentLimb[][] limbs = {RIGHT, LEFT, RIGHT_LEG, LEFT_LEG};
        for (int i = 0; i < 4; i++) {
            int width = i < 2 ? slim : 0;
            if (!skin[i].visible) continue;
            limbs[i][width].draw(bends[i], false, pose.last(), out, light, overlay, color);
            if (cloth[i].visible) limbs[i][width + 1].draw(bends[i], false, pose.last(), out, light, overlay, color);
        }
        model.body.render(pose, out, light, overlay, color);
        model.jacket.render(pose, out, light, overlay, color);
        model.head.render(pose, out, light, overlay, color);
        model.hat.render(pose, out, light, overlay, color);
    }
}
