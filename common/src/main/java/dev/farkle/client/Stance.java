package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * How somebody sits or stands in this frame.
 *
 * @param feet   where the seated model stands in the world
 * @param moved  0 = where the player really stands, 1 = at the table
 * @param body   the trunk, the limbs and the head, on their way into the seat already
 * @param eyes   how far they look at what they do instead of where the player looks, 0..1
 * @param taken  how far the limbs have left the pose the game gives them, 0..1
 * @param stool  the place of the stool on the floor, or null when they sit on something else
 * @param pouch  that of somebody at a table, or null
 */
public record Stance(LivingEntity player, Vec3 feet, float yaw, float moved, Posture body, float eyes, float taken, Vec3 stool,
                     Belt.Beside pouch) {
    /** After this part of the way the limbs are entirely in the new pose. */
    static float taken(float way) {
        return Ease.smooth(2.5f * way);
    }

    Stance rising(float amount, boolean far) {
        if (amount >= 1) return this;
        Posture risen = body.rising(amount);
        if (pouch != null) risen = pouch.carried(player, risen, amount);
        return new Stance(player, feet, yaw, far ? amount > 0 ? 1 : 0 : amount, risen, amount, taken(amount), stool, pouch);
    }

    /** Draws the stool and the pouch from the place the model is drawn from. */
    public void drawSeat(PoseStack pose, MultiBufferSource buffers, int light, Vec3 standing, float partialTick) {
        drawStool(pose, buffers, player.getPosition(partialTick).add(offset(standing, partialTick)));
        if (pouch == null) return;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - bodyYaw(Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot))));
        // From the feet of the model to its table space.
        Torso torso = body.torso();
        pose.translate(0, 1.501 * 16 * torso.unit() - torso.waist().y - 12 * torso.unit(), -torso.waist().z);
        pouch.render(player, torso, eyes, partialTick, pose, buffers, light);
        pose.popPose();
    }

    /**
     * It is pushed up from the floor as its owner sits down.
     *
     * @param from where the pose is
     */
    void drawStool(PoseStack pose, MultiBufferSource buffers, Vec3 from) {
        if (stool == null || eyes <= 0) return;
        Vec3 at = stool.subtract(from);
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        float size = Ease.smooth(eyes * 1.6f);
        pose.scale(size, size, size);
        int light = LevelRenderer.getLightColor(player.level(), BlockPos.containing(stool.add(0, .6, 0)));
        Props.stool(pose, buffers, light);
        if (pouch != null) Props.peg(pouch.spot(), pose, buffers, light);
        pose.popPose();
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
