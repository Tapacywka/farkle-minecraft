package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Somebody at a table as they are drawn in this frame. The game takes a picture of everybody first and draws them from that
 * later; this is what the table adds to it.
 */
public final class Portrait {
    /** The picture of the game, which has room for this. */
    public interface Frame {
        @Nullable Portrait farkle$portrait();

        void farkle$portrait(@Nullable Portrait portrait);
    }

    public final Stance stance;
    /** From where they really are to where they are drawn. */
    public final Vec3 offset;
    private final float partialTick;
    private SeatedModel.@Nullable Limbs limbs;

    private Portrait(Stance stance, Vec3 offset, float partialTick) {
        this.stance = stance;
        this.offset = offset;
        this.partialTick = partialTick;
    }

    public static @Nullable Portrait of(Object picture) {
        return picture instanceof Frame frame ? frame.farkle$portrait() : null;
    }

    /** Called with every picture when nothing but the shadow is missing. */
    @SuppressWarnings("unchecked")
    public static void take(EntityRenderer<?, ?> renderer, LivingEntity person, EntityRenderState picture, float partialTick) {
        if (!SeatedModel.fits(renderer) || !(picture instanceof AvatarRenderState state)) return;
        Stance stance = PlayerReach.prepare(person);
        if (stance == null) {
            ((Frame) state).farkle$portrait(null);
            return;
        }
        Vec3 standing = ((EntityRenderer<?, EntityRenderState>) renderer).getRenderOffset(state);
        ((Frame) state).farkle$portrait(new Portrait(stance, stance.offset(standing, partialTick), partialTick));
        state.isCrouching = false;
        state.lightCoords = stance.light(state.lightCoords);
        // Names are hidden with the rest of the interface while the viewer plays.
        if (Minecraft.getInstance().level != null && Game.screen() instanceof FarkleScreen) state.nameTag = state.scoreText = null;
    }

    /** Their arms and legs. The first time in a frame they are worked out from how the game would hold those of this model. */
    SeatedModel.Limbs limbs(PlayerModel model, AvatarRenderState state) {
        if (limbs == null) {
            model.setupAnim(state);
            limbs = SeatedModel.limbs(model, stance);
        }
        return limbs;
    }

    /** What belongs to the seat, drawn from where the body is drawn from. */
    public void drawSeat(PoseStack pose, SubmitNodeCollector buffers, int light) {
        stance.drawSeat(pose, buffers, light, offset, partialTick);
    }
}
