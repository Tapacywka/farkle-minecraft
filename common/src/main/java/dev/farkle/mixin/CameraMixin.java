package dev.farkle.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.farkle.client.FarkleClient;
import dev.farkle.client.TableCamera;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While a game is open the camera is at the table: seated at first, then leaning over it. */
@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setPosition(Vec3 pos);

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    public abstract Vec3 position();

    @Shadow
    public abstract float yRot();

    @Shadow
    public abstract float xRot();

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void farkle$tableCamera(float partialTick, CallbackInfo ci) {
        TableCamera.View view = FarkleClient.cameraView(position(), yRot(), xRot());
        if (view != null) {
            setPosition(view.pos());
            setRotation(view.yaw(), view.pitch());
            detached = false; // hides the player's own body in third person
        }
    }

    // The table is framed the same for everybody, whatever field of view they play with. The hands have one of their own.
    @ModifyReturnValue(method = "calculateFov", at = @At("RETURN"))
    private float farkle$zoomOnTable(float fov) {
        return (float) FarkleClient.zoom(fov);
    }
}
