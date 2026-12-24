package dev.farkle.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.client.FarkleClient;
import dev.farkle.client.PlayerReach;
import dev.farkle.client.PouchLook;
import dev.farkle.client.PouchScreen;
import dev.farkle.FarkleMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.Mixin;

/** The hands of one who plays are drawn by the table and hold nothing else. What was in them is put down first. */
@Mixin(ItemInHandRenderer.class)
abstract class PouchHandsMixin {
    @Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void farkle$replaceHands(float partialTick, PoseStack pose, MultiBufferSource.BufferSource buffers,
                                     LocalPlayer player, int light, CallbackInfo ci) {
        float down = FarkleClient.handsDown();
        if (down >= 1 || Minecraft.getInstance().screen instanceof PouchScreen) ci.cancel();
        else pose.translate(0, -.9f * down, 0);
    }

    // Hands busy with the dice hold nothing else, also when another mod draws it in a layer of its own.
    @Inject(method = "renderItem", at = @At("HEAD"), cancellable = true)
    private void farkle$putDown(LivingEntity entity, ItemStack item, ItemDisplayContext place, boolean left, PoseStack pose,
                                MultiBufferSource buffers, int light, CallbackInfo ci) {
        boolean inHand = place == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                || place == ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
        var stance = inHand ? PlayerReach.of(entity) : null;
        if (stance == null) return;
        float size = 1 - stance.taken();
        if (size <= 0 || item.is(FarkleMod.POUCH) && entity instanceof AbstractClientPlayer player && PouchLook.shows(player)) {
            ci.cancel();
        } else {
            pose.scale(size, size, size);
        }
    }
}
