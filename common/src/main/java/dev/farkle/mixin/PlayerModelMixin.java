package dev.farkle.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.farkle.client.PlayerReach;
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

@Mixin(PlayerModel.class)
abstract class PlayerModelMixin extends HumanoidModel<LivingEntity> {
    @Shadow @Final private boolean slim;
    @Unique private PlayerReach.Stance farkle$seat;

    protected PlayerModelMixin(ModelPart root) { super(root); }

    private static final String SETUP = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V";

    // The model is shared by everyone with this kind of skin, and the game does not reset every part of a pose.
    @Inject(method = SETUP, at = @At("HEAD"))
    private void farkle$reset(LivingEntity player, float swing, float swingAmount, float age, float headYaw, float headPitch, CallbackInfo ci) {
        if (farkle$seat != null) {
            for (ModelPart part : new ModelPart[]{head, body, rightArm, leftArm, rightLeg, leftLeg}) part.resetPose();
        }
        farkle$seat = PlayerReach.of(player);
        if (farkle$seat != null) crouching = false;
    }

    @Inject(method = SETUP, at = @At("TAIL"))
    private void farkle$sit(LivingEntity player, float swing, float swingAmount, float age, float headYaw, float headPitch, CallbackInfo ci) {
        if (farkle$seat != null) PlayerReach.pose(this, slim, farkle$seat);
    }

    @Override
    public void renderToBuffer(PoseStack pose, VertexConsumer out, int light, int overlay, int color) {
        if (farkle$seat == null) super.renderToBuffer(pose,out,light,overlay,color);
        else PlayerReach.render((PlayerModel<?>)(Object)this,farkle$seat,pose,out,light,overlay,color);
    }
}
