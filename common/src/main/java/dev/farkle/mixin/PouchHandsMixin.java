package dev.farkle.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.client.FarkleScreen;
import dev.farkle.client.PlayerReach;
import dev.farkle.client.PouchScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The hands of one who plays are drawn by the table and hold nothing else. */
@Mixin(ItemInHandRenderer.class)
abstract class PouchHandsMixin {
    @Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void farkle$replaceHands(CallbackInfo ci) {
        var screen = Minecraft.getInstance().screen;
        if (screen instanceof PouchScreen || screen instanceof FarkleScreen) ci.cancel();
    }

    // Hands busy with the dice hold nothing else, also when another mod draws it in a layer of its own.
    @Inject(method = "renderItem", at = @At("HEAD"), cancellable = true)
    private void farkle$putDown(LivingEntity entity, ItemStack item, ItemDisplayContext place, boolean left, PoseStack pose,
                                MultiBufferSource buffers, int light, CallbackInfo ci) {
        boolean inHand = place == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                || place == ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
        if (inHand && PlayerReach.of(entity) != null) ci.cancel();
    }
}
