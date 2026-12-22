package dev.farkle.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.farkle.client.PlayerReach;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(HumanoidArmorModel.class)
abstract class SeatedArmorMixin extends HumanoidModel<LivingEntity> {
    protected SeatedArmorMixin(ModelPart root) { super(root); }

    @Override
    public void renderToBuffer(PoseStack pose, VertexConsumer out, int light, int overlay, int color) {
        var seat = PlayerReach.armor();
        if (seat == null) super.renderToBuffer(pose,out,light,overlay,color);
        else PlayerReach.render(this,seat,pose,out,light,overlay,color);
    }
}
