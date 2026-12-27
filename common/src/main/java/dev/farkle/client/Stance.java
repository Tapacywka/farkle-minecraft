package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * How somebody sits or stands in this frame.
 *
 * @param feet  where the model stands in the world
 * @param moved 0 = where the player really is, 1 = there
 * @param body  the trunk, the limbs and the head, on their way to the seat already
 * @param eyes  how far they look at what they do instead of where the player looks, 0..1
 * @param taken how far the limbs have left the pose the game gives them, 0..1
 * @param stool the place of the stool on the floor, or null when they sit on something else
 * @param grown how much of the stool has come out of the floor, 0..1
 * @param pouch that of somebody at a table, or null
 * @param shade how much of a shadow they have there: as much as anybody on their feet, and none on their seat
 */
public record Stance(LivingEntity player, Vec3 feet, float yaw, float moved, Posture body, float eyes, float taken, Vec3 stool,
                     float grown, Belt.Beside pouch, float shade) {
    /** Draws the stool and the pouch from the place the model is drawn from. */
    public void drawSeat(PoseStack pose, MultiBufferSource buffers, int light, Vec3 standing, float partialTick) {
        Vec3 from = player.getPosition(partialTick).add(offset(standing, partialTick));
        drawStool(pose, buffers, from);
        drawShadow(pose, buffers, from.y);
        if (pouch == null) return;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - bodyYaw(Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot))));
        // From the feet of the model to its table space.
        Torso torso = body.torso();
        pose.translate(-torso.waist().x, 1.501 * 16 * torso.unit() - torso.waist().y - 12 * torso.unit(), -torso.waist().z);
        pouch.render(player, torso, partialTick, pose, buffers, light);
        pose.popPose();
    }

    // The game draws one where the player really is, which fades as this one goes along with them.
    private void drawShadow(PoseStack pose, MultiBufferSource buffers, double height) {
        var game = Minecraft.getInstance();
        if (shade * moved <= 0 || player.isInvisible() || !game.options.entityShadows().get()) return;
        double floor = player.getY();
        float near = 1 - (float) game.getEntityRenderDispatcher().distanceToSqr(feet.x, floor, feet.z) / 256;
        float bright = LightTexture.getBrightness(player.level().dimensionType(), player.level().getMaxLocalRawBrightness(
                BlockPos.containing(feet.x, floor + .5, feet.z)));
        if (near <= 0) return;
        pose.pushPose();
        pose.translate(0, floor - height, 0);
        Props.footShadow(pose, buffers, .5f * player.getScale(), .5f * shade * moved * near * bright);
        pose.popPose();
    }

    /** @param from where the pose is */
    void drawStool(PoseStack pose, MultiBufferSource buffers, Vec3 from) {
        if (stool == null || grown <= 0) return;
        Vec3 at = stool.subtract(from);
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        pose.scale(grown, grown, grown);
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
