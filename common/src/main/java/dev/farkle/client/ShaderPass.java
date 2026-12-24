package dev.farkle.client;

import dev.farkle.FarkleMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;

import java.lang.reflect.Method;
import java.util.function.BooleanSupplier;

/** What is asked of Iris, when it is there: whether the shadows of the world are being drawn. */
final class ShaderPass {
    private static final BooleanSupplier SHADOWS = find();

    private ShaderPass() {
    }

    private static BooleanSupplier find() {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object iris = api.getMethod("getInstance").invoke(null);
            Method shadows = api.getMethod("isRenderingShadowPass");
            return () -> {
                try {
                    return (boolean) shadows.invoke(iris);
                } catch (ReflectiveOperationException e) {
                    return false;
                }
            };
        } catch (ClassNotFoundException e) {
            return () -> false;
        } catch (ReflectiveOperationException e) {
            FarkleMod.LOG.warn("This version of Iris does not tell when it draws shadows", e);
            return () -> false;
        }
    }

    /**
     * The buffers of the level, which shader packs draw like creatures.
     *
     * @param block what the renderer of a block was given: it is kept while shadows are drawn
     */
    static MultiBufferSource likeCreatures(MultiBufferSource block) {
        return SHADOWS.getAsBoolean() ? block : Minecraft.getInstance().renderBuffers().bufferSource();
    }
}
