package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.jspecify.annotations.Nullable;

/**
 * Things in the hands of the viewer, in front of the whole window.
 *
 * @param x1      how wide that is, and y1 how high
 * @param scale   how large one block is there
 * @param drawing draws them around the middle of the window, with y up and z towards the viewer
 */
public record HandPicture(int x1, int y1, float scale, Drawing drawing) implements PictureInPictureRenderState {
    interface Drawing {
        void draw(PoseStack pose, SubmitNodeCollector buffers);
    }

    /** Arms come from in front of the window. All of it has to fit into the depth a picture of the game has. */
    private static final float BACK = .25f;

    /** The space of a picture has y down and z away from the viewer. */
    void draw(PoseStack pose, SubmitNodeCollector buffers) {
        pose.scale(1, -1, -1);
        pose.translate(0, 0, -BACK);
        drawing.draw(pose, buffers);
    }

    @Override
    public int x0() {
        return 0;
    }

    @Override
    public int y0() {
        return 0;
    }

    @Override
    public @Nullable ScreenRectangle scissorArea() {
        return null;
    }

    @Override
    public ScreenRectangle bounds() {
        return new ScreenRectangle(0, 0, x1, y1);
    }
}
