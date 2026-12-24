package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * How somebody sits or stands in this frame.
 *
 * @param feet   where the seated model stands in the world
 * @param seated 0 = standing upright, 1 = in the seat
 * @param moved  0 = where the player really stands, 1 = at the table
 * @param eyes   how far they look at what they do instead of where the player looks, 0..1
 * @param taken  how far the arms have left the pose the game gives them, 0..1
 * @param stool  the place of the stool on the floor, or null when they sit on something else
 */
public record Stance(LivingEntity player, Vec3 feet, float yaw, float seated, float moved, boolean folded, float lean,
                     Torso torso, float pitch, float look, float eyes, float taken, Vector3f right, Vector3f left, Vec3 stool) {
    /** After this part of the way the limbs are entirely in the new pose. */
    static float taken(float way) {
        return Ease.smooth(2.5f * way);
    }

    Stance rising(float amount, boolean far) {
        if (amount >= 1) return this;
        Torso t = new Torso(torso.waist(), new Quaternionf().slerp(torso.turn(), amount), torso.unit());
        return new Stance(player, feet, yaw, amount, far ? amount > 0 ? 1 : 0 : amount, folded, lean, t, pitch, look, amount,
                taken(amount), hanging(t, 1).lerp(right, amount), hanging(t, -1).lerp(left, amount), stool);
    }

    /** Draws the stool from the place the model is drawn from. */
    public void drawStool(PoseStack pose, MultiBufferSource buffers, Vec3 standing, float partialTick) {
        drawStool(pose, buffers, player.getPosition(partialTick).add(offset(standing, partialTick)));
    }

    /**
     * It is pushed up from the floor as its owner sits down.
     *
     * @param from where the pose is
     */
    void drawStool(PoseStack pose, MultiBufferSource buffers, Vec3 from) {
        if (stool == null || seated <= 0) return;
        Vec3 at = stool.subtract(from);
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        float size = Ease.smooth(seated * 1.6f);
        pose.scale(size, size, size);
        Props.stool(pose, buffers,
                LevelRenderer.getLightColor(player.level(), BlockPos.containing(stool.add(0, .6, 0))));
        pose.popPose();
    }

    static Vector3f hanging(Torso torso, int side) {
        return torso.shoulder(side, 6).sub(0, Torso.ARM * torso.unit(), 0);
    }

    public Vec3 offset(Vec3 standing, float partialTick) {
        return standing.lerp(feet.subtract(player.getPosition(partialTick)), moved);
    }

    public float bodyYaw(float standing) {
        return Mth.rotLerp(moved, standing, yaw);
    }

    /**
     * Puts a model that some other mod has made larger, smaller or wider into the shape the seat is made for.
     *
     * @param ground the pose the body is drawn from
     * @param model  that of the model, turned already
     */
    public void settle(PoseStack.Pose ground, PoseStack.Pose model, float bodyYaw) {
        if (moved <= 0) return;
        float size = PlayerReach.SCALE * player.getScale();
        PoseStack own = new PoseStack();
        own.last().pose().set(ground.pose());
        own.last().normal().set(ground.normal());
        own.mulPose(Axis.YP.rotationDegrees(180 - bodyYaw(bodyYaw)));
        own.scale(-size, -size, size);
        own.translate(0, -1.501f, 0);
        model.pose().lerp(own.last().pose(), moved);
        model.normal().set(own.last().normal());
    }

    /** The light at the table, not where the player really is. */
    public int light(int standing) {
        return moved < .5f ? standing : LevelRenderer.getLightColor(player.level(), BlockPos.containing(feet.add(0, 1.4, 0)));
    }
}
