package dev.farkle.client;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Where a die is seen, for the mouse: worked out anew whenever it is drawn, in the pixels of the interface. */
final class ScreenSpot {
    float x, y;
    /** How large it is there; 0 while it is not to be seen. */
    float r;

    /** @param at the middle of the die, relative to the pose */
    void project(Matrix4f toClip, PoseStack pose, Vec3 at) {
        Vector4f clip = toClip.transform(pose.last().pose().transform(new Vector4f((float) at.x, (float) at.y, (float) at.z,
                1)));
        if (clip.w <= .01f) {
            hide();
            return;
        }
        Window window = Minecraft.getInstance().getWindow();
        x = (clip.x / clip.w * .5f + .5f) * window.getGuiScaledWidth();
        y = (.5f - clip.y / clip.w * .5f) * window.getGuiScaledHeight();
        // 1 / tan(fov / 2), whichever way the camera looks: converts the size at this depth to screen height
        float zoom = new Vector3f(toClip.m01(), toClip.m11(), toClip.m21()).length();
        r = Math.max(6, Board.DIE * zoom / clip.w * .5f * window.getGuiScaledHeight());
    }

    void hide() {
        r = 0;
    }

    double distance(double x, double y) {
        return Math.hypot(x - this.x, y - this.y);
    }
}
