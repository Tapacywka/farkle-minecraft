package dev.farkle.mixin;

import dev.farkle.client.FarkleClient;
import dev.farkle.client.FarkleSession;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {

    @Shadow
    protected abstract void setPosition(Vec3 pos);

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    public abstract Vec3 getPosition();

    @Shadow
    public abstract float getYRot();

    @Shadow
    public abstract float getXRot();

    @Shadow
    private boolean detached;

    // Moves the camera to the table (seated view, then leaning over it) while a game is open.
    @Inject(method = "setup", at = @At("TAIL"))
    private void farkle$tableCamera(BlockGetter level, Entity entity, boolean detached, boolean thirdPersonReverse, float partialTick, CallbackInfo ci) {
        FarkleSession.View view = FarkleClient.cameraView(getPosition(), getYRot(), getXRot());
        if (view != null) {
            setPosition(view.pos());
            setRotation(view.yaw(), view.pitch());
            this.detached = false; // in third person the player's own body would stand in the way
        }
    }
}
