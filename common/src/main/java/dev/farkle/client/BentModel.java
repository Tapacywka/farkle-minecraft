package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;

import java.util.List;
import java.util.Map;

/**
 * Stands for a model of the game that is drawn on somebody at a table: their body, or whatever they wear. The game draws models
 * only after everybody has been seen, so each of them is posed once more right before that.
 */
public final class BentModel extends Model<Object> {
    private interface Drawing {
        void draw(PoseStack pose, VertexConsumer out, int light, int overlay, int color);
    }

    /** All there is to this model, in place of boxes. */
    private static final class Whole extends ModelPart {
        private final Drawing drawing;

        Whole(Drawing drawing) {
            super(List.of(), Map.of());
            this.drawing = drawing;
        }

        @Override
        public void render(PoseStack pose, VertexConsumer out, int light, int overlay, int color) {
            drawing.draw(pose, out, light, overlay, color);
        }
    }

    private final Runnable posing;

    private BentModel(Model<?> model, Runnable posing, Drawing drawing) {
        super(new Whole(drawing), model.renderType());
        this.posing = posing;
    }

    @Override
    public void setupAnim(Object state) {
        posing.run();
    }

    /** The body itself, with arms and legs of its own. */
    public static BentModel body(PlayerModel model, AvatarRenderState state, Portrait portrait) {
        SeatedModel.Limbs limbs = portrait.limbs(model, state);
        return new BentModel(model, () -> {
            model.setupAnim(state);
            SeatedModel.pose(model, portrait.stance);
        }, (pose, out, light, overlay, color) -> SeatedModel.render(model, limbs, pose, out, light, overlay, color));
    }

    /** Something that is worn on it. */
    static <S> BentModel worn(Model<? super S> model, S state, Portrait portrait, WornLimbs limbs) {
        return new BentModel(model, () -> {
            model.setupAnim(state);
            if (model instanceof HumanoidModel<?> humanoid && Portrait.of(state) == portrait) {
                SeatedModel.pose(humanoid, portrait.stance);
            }
        }, (pose, out, light, overlay, color) -> model.renderToBuffer(pose, limbs.bend(out), light, overlay, color));
    }
}
