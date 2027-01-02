package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.farkle.mixin.EntityShadowMixin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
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
 * @param sized how far they have the size the seat is made for instead of what some other mod gives them, 0..1
 * @param stool the place of the stool on the floor, or null when they sit on something else
 * @param grown how much of the stool has come out of the floor, 0..1
 * @param pouch that of somebody at a table, or null
 * @param shade how much of a shadow they have there: as much as anybody on their feet, and none on their seat
 */
public record Stance(LivingEntity player, Vec3 feet, float yaw, float moved, Posture body, float eyes, float taken, float sized,
                     Vec3 stool, float grown, Belt.Beside pouch, float shade) {
    /** Draws the stool and the pouch from the place the model is drawn from. */
    public void drawSeat(PoseStack pose, SubmitNodeCollector buffers, int light, Vec3 offset, float partialTick) {
        Vec3 from = player.getPosition(partialTick).add(offset);
        drawStool(pose, buffers, from);
        drawShadow(pose, buffers, from.y, partialTick);
        if (pouch == null) return;
        pose.pushPose();
        pose.last().rotate(Axis.YP.rotationDegrees(180 - bodyYaw(Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot))));
        // From the feet of the model to its table space.
        Torso torso = body.torso();
        pose.translate(-torso.waist().x, 1.501 * 16 * torso.unit() - torso.waist().y - 12 * torso.unit(), -torso.waist().z);
        pouch.render(player, torso, partialTick, pose, buffers, light);
        pose.popPose();
    }

    // The game draws one where the player really is, which fades as this one goes along with them.
    private void drawShadow(PoseStack pose, SubmitNodeCollector buffers, double height, float partialTick) {
        var game = Minecraft.getInstance();
        var camera = game.getEntityRenderDispatcher().camera;
        if (camera == null || game.player == null || player.isInvisible()) return;
        double floor = player.getPosition(partialTick).y, far = camera.position().distanceToSqr(feet.x, floor, feet.z);
        float strength = shade * moved * (1 - (float) far / 256);
        if (strength <= 0) return;
        // The game works out its own one from a picture of somebody who stands there.
        var there = new AvatarRenderState();
        there.x = feet.x;
        there.y = floor;
        there.z = feet.z;
        there.scale = player.getScale();
        there.distanceToCameraSq = 256 * (1 - strength);
        ((EntityShadowMixin) Game.renderer(game.player)).farkle$shade(there, game, player.level());
        if (there.shadowPieces.isEmpty()) return;
        pose.pushPose();
        pose.translate(0, floor - height, 0);
        buffers.submitShadow(pose, there.shadowRadius, there.shadowPieces);
        pose.popPose();
    }

    /** @param from where the pose is */
    void drawStool(PoseStack pose, SubmitNodeCollector buffers, Vec3 from) {
        if (stool == null || grown <= 0) return;
        Vec3 at = stool.subtract(from);
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.last().rotate(Axis.YP.rotationDegrees(180 - yaw));
        pose.scale(grown, grown, grown);
        int light = Game.light(player.level(), BlockPos.containing(stool.add(0, .6, 0)));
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
        if (sized <= 0) return;
        float size = PlayerReach.SCALE * player.getScale();
        PoseStack own = new PoseStack();
        own.last().pose().set(ground.pose());
        own.last().normal().set(ground.normal());
        own.last().rotate(Axis.YP.rotationDegrees(180 - bodyYaw(bodyYaw)));
        own.scale(-size, -size, size);
        own.translate(0, -1.501f, 0);
        model.pose().lerp(own.last().pose(), sized);
        model.normal().set(own.last().normal());
    }

    /** The light at the table, not where the player really is. */
    public int light(int standing) {
        return moved < .5f ? standing : Game.light(player.level(), BlockPos.containing(feet.add(0, 1.4, 0)));
    }
}
