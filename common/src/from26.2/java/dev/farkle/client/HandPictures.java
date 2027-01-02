package dev.farkle.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;

/** Draws what the viewer holds in front of them. */
public final class HandPictures extends PictureInPictureRenderer<HandPicture> {
    @Override
    public Class<HandPicture> getRenderStateClass() {
        return HandPicture.class;
    }

    @Override
    protected void renderToTexture(HandPicture picture, PoseStack pose, SubmitNodeCollector buffers) {
        Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.ITEMS_3D);
        picture.draw(pose, buffers);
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
