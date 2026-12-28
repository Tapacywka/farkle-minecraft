package dev.farkle.compat;

import dev.farkle.FarkleMod;
import dev.farkle.client.PlayerReach;

import java.util.function.Function;

/**
 * Entity Model Features plays the animations of resource packs, such as those of Fresh Animations for players. They know nothing
 * of a table: whoever sits at one keeps still for them. The mod is found by name.
 */
public final class ModelFeatures {
    private ModelFeatures() {
    }

    /** Does nothing without that mod. */
    public static void register() {
        Function<Object, Boolean> seated = entity -> PlayerReach.of(entity) != null;
        try {
            Class.forName("traben.entity_model_features.EMFAnimationApi", true, ModelFeatures.class.getClassLoader())
                    .getMethod("registerPauseCondition", Function.class).invoke(null, seated);
        } catch (ClassNotFoundException absent) {
            // Not installed.
        } catch (ReflectiveOperationException | LinkageError e) {
            FarkleMod.LOG.warn("Entity Model Features is here, but its animations cannot be paused at a table", e);
        }
    }
}
