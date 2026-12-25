package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Puts the model of a player into a stance: the trunk and the head as they are, the limbs with elbows and knees. */
public final class SeatedModel {
    /** The arms of the model that is drawn right now are three pixels wide. */
    private static boolean slim;
    /** Where the limbs of that model start and which way they go without a table, in the order of the bends. */
    private static final Vector3f[] START = new Vector3f[4], WAY = new Vector3f[4];

    static {
        for (int i = 0; i < 4; i++) {
            START[i] = new Vector3f();
            WAY[i] = new Vector3f(0, 1, 0);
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
        return new BentLimb.Bend[]{arm(s, 1), arm(s, -1), leg(s, 1), leg(s, -1) };
    }

    /** @param taken how far the limb has left the pose the game gives it, 0..1 */
    private static BentLimb.Bend limb(Stance s, int limb, float taken, Vector3f at, Vector3f upper, Vector3f lower) {
        Torso torso = s.torso();
        var pivot = new Vector3f(-at.x, torso.waist().y + 12 * torso.unit() - at.y, at.z - torso.waist().z)
                .div(16 * torso.unit());
        upper.mul(-1, -1, 1).normalize();
        lower.mul(-1, -1, 1).normalize();
        if (taken < 1) {
            pivot = new Vector3f(START[limb]).lerp(pivot, taken);
            upper = new Vector3f(WAY[limb]).lerp(upper, taken).normalize();
            lower = new Vector3f(WAY[limb]).lerp(lower, taken).normalize();
        }
        return BentLimb.Bend.between(pivot, upper, lower);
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
            WAY[i].set(0, 1, 0).rotate(turn);
        }
    }

    private static BentLimb.Bend arm(Stance s, int side) {
        Vector3f hand = side > 0 ? s.right() : s.left();
        float unit = s.torso().unit();
        Vector3f shoulder = s.torso().shoulder(side, slim(s) ? 5.5f : 6, hand);
        Vector3f axis = new Vector3f(hand).sub(shoulder);
        float span = Mth.clamp(axis.length(), .04f, Torso.ARM * unit - .0001f);
        axis.normalize();
        float drive = Ease.smooth(s.lean(), .065f, .29f);
        Vector3f pole = new Vector3f(side * (.91f + .25f * drive), -.61f + .78f * drive, .32f);
        pole.fma(-pole.dot(axis), axis).normalize();
        float bend = (float) Math.sqrt(25 * unit * unit - span * span * .25f);
        Vector3f elbow = new Vector3f(shoulder).fma(span * .5f, axis).fma(bend, pole);
        return limb(s, side > 0 ? 0 : 1, s.taken(), shoulder, new Vector3f(elbow).sub(shoulder),
                new Vector3f(shoulder).fma(span, axis).sub(elbow));
    }

    private static BentLimb.Bend leg(Stance s, int side) {
        float unit = s.torso().unit();
        Vector3f hip = new Vector3f(side * .125f, s.torso().waist().y - unit, s.torso().waist().z);
        Vector3f thigh = (s.folded() ? new Vector3f(side, .08f, -.36f) : new Vector3f(side * .23f, -.17f, -1)).normalize();
        Vector3f shin = (s.folded() ? new Vector3f(-side * .91f, -.06f, -.36f)
                : new Vector3f(side * .04f, -1, .16f)).normalize();
        float lift = hip.y - (PlayerReach.NECK - 13 * unit);
        if (!s.folded() && lift > 0) stretch(thigh, shin, 5 * unit, lift, PlayerReach.SEAT - hip.z);
        Vector3f straight = new Vector3f(0, -1, 0);
        thigh.lerp(straight, 1 - s.seated()).normalize();
        shin.lerp(straight, 1 - s.seated()).normalize();
        return limb(s, side > 0 ? 2 : 3, Stance.taken(s.seated()), hip, thigh, shin);
    }

    /** Straightens a leg whose hip has gone up and forward while the foot stays where it is. */
    static void stretch(Vector3f thigh, Vector3f shin, float length, float lift, float forward) {
        Vector3f foot = new Vector3f(thigh).add(shin).mul(length).add(0, -lift, forward);
        float span = Math.min(foot.length(), 2 * length - .0001f);
        Vector3f down = foot.normalize();
        Vector3f knee = new Vector3f(thigh).fma(-thigh.dot(down), down).normalize();
        float out = (float) Math.sqrt(length * length - span * span / 4);
        thigh.set(down).mul(span / 2).fma(out, knee).div(length);
        shin.set(down).mul(span / 2).fma(-out, knee).div(length);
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

    /** Turns the model's own trunk and head, so whatever is worn on them follows. For the limbs see WornLimbs. */
    public static void pose(HumanoidModel<?> model, boolean narrow, Stance s) {
        slim = narrow;
        remember(model);
        Torso torso = s.torso();
        // Model space has x and y the other way round.
        Vector3f neck = torso.neck().sub(torso.waist()).div(torso.unit());
        Quaternionf turn = new Quaternionf(-torso.turn().x, -torso.turn().y, torso.turn().z, torso.turn().w);
        Quaternionf look = new Quaternionf().rotationZYX(model.head.zRot, model.head.yRot, model.head.xRot)
                .slerp(new Quaternionf().rotationYXZ(s.look(), s.pitch(), 0), s.eyes());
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
