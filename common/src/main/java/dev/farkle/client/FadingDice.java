package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.game.DieKind;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.List;

/** Dice that nobody is there to take away. They become smaller until they are gone. */
final class FadingDice {
    static final int FADE_MS = 340;

    record Left(Vec3 at, Quaternionf turn, DieKind kind, Props.Make make) {
    }

    private List<Left> dice = List.of();
    private long start = Long.MIN_VALUE / 2;

    void leave(List<Left> left, long now) {
        if (left.isEmpty()) return;
        dice = List.copyOf(left);
        start = now;
    }

    List<Left> dice() {
        return dice;
    }

    /** What is left of their size, 1..0. */
    float size(long now) {
        return 1 - Ease.smooth((now - start) / (float) FADE_MS);
    }

    void render(long now, PoseStack pose, MultiBufferSource buffers, int light, float surface) {
        float size = Board.DIE * size(now);
        if (size <= 0) return;
        for (Left die : dice) {
            Vec3 at = die.at.subtract(0, (Board.DIE - size) / 2, 0);
            Props.shadow(pose, buffers, at, size, light, surface, die.make);
            Props.die(die.kind, die.make, at, die.turn, size, pose, buffers, light);
        }
    }
}
