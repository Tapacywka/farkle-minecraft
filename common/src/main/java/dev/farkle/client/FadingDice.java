package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.game.DieKind;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.List;

/** Dice that nobody is there to take away. They become smaller until they are gone. */
final class FadingDice {
    static final int FADE_MS = 340;

    record Left(Vec3 at, Quaternionf turn, DieKind kind) {
    }

    private List<Left> dice = List.of();
    private Vec3 drift = Vec3.ZERO;
    private long start = Long.MIN_VALUE / 2;

    /** @param drift how far they move on the way */
    void leave(List<Left> left, Vec3 drift, long now) {
        if (left.isEmpty()) return;
        dice = List.copyOf(left);
        this.drift = drift;
        start = now;
    }

    List<Left> dice() {
        return dice;
    }

    /** What is left of their size, 1..0. */
    float size(long now) {
        return 1 - Ease.smooth((now - start) / (float) FADE_MS);
    }

    void render(long now, PoseStack pose, SubmitNodeCollector buffers, int light, float surface) {
        float left = size(now), size = Board.DIE * left;
        if (size <= 0) return;
        for (Left die : dice) {
            Vec3 at = die.at.subtract(0, (Board.DIE - size) / 2, 0).add(drift.scale(1 - left));
            Props.shadow(pose, buffers, at, size, light, surface);
            Props.die(die.kind, at, die.turn, size, pose, buffers, light);
        }
    }
}
