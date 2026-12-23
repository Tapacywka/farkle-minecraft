package dev.farkle.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.farkle.client.PlayerReach;
import dev.farkle.client.SeatedModel;
import dev.farkle.client.Stance;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Whoever sits at a table bends their arms and legs. */
@Mixin(PlayerModel.class)
abstract class PlayerModelMixin extends HumanoidModel<LivingEntity> {
    @Shadow @Final private boolean slim;
    @Unique private Stance farkle$seat;
    @Unique private static final String farkle$SETUP = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V";

    protected PlayerModelMixin(ModelPart root) {
        super(root);
    }

    // Clears the pose of whoever was drawn with this model before.
    @Inject(method = farkle$SETUP, at = @At("HEAD"))
    private void farkle$reset(LivingEntity player, float swing, float swingAmount, float age, float headYaw, float headPitch,
            CallbackInfo ci) {
        if (farkle$seat != null) {
            for (ModelPart part : new ModelPart[]{head, body, rightArm, leftArm, rightLeg, leftLeg}) part.resetPose();
        }
        farkle$seat = PlayerReach.of(player);
        if (farkle$seat != null) crouching = false;
    }

    @Inject(method = farkle$SETUP, at = @At("TAIL"))
    private void farkle$sit(LivingEntity player, float swing, float swingAmount, float age, float headYaw, float headPitch,
            CallbackInfo ci) {
        if (farkle$seat != null) SeatedModel.pose(this, slim, farkle$seat);
    }

    @Override
    public void renderToBuffer(PoseStack pose, VertexConsumer out, int light, int overlay, int color) {
        if (farkle$seat == null) super.renderToBuffer(pose, out, light, overlay, color);
        else SeatedModel.render((PlayerModel<?>) (Object) this, farkle$seat, pose, out, light, overlay, color);
    }
}
