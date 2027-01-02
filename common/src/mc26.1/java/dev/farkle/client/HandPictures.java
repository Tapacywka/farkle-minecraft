package dev.farkle.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.MultiBufferSource;

/** Draws what the viewer holds in front of them. */
public final class HandPictures extends PictureInPictureRenderer<HandPicture> {
    public HandPictures() {
        this(Minecraft.getInstance().renderBuffers().bufferSource());
    }

    public HandPictures(MultiBufferSource.BufferSource buffers) {
        super(buffers);
    }

    @Override
    public Class<HandPicture> getRenderStateClass() {
        return HandPicture.class;
    }

    @Override
    protected void renderToTexture(HandPicture picture, PoseStack pose) {
        var renderer = Minecraft.getInstance().gameRenderer;
        renderer.getLighting().setupFor(Lighting.Entry.ITEMS_3D);
        var features = renderer.getFeatureRenderDispatcher();
        picture.draw(pose, features.getSubmitNodeStorage());
        features.renderAllFeatures();
    }

    @Override
    protected float getTranslateY(int height, int scale) {
        return height * .51f;
    }

    @Override
    protected String getTextureLabel() {
        return "farkle hands";
    }
}
