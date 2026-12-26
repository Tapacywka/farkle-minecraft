package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class TorsoTest {
    private static final float UNIT = .9375f / 16;
    private static final Vector3f WAIST = new Vector3f(0, .445f - 12 * UNIT, 1.22f);
    private static final Vector3f RIGHT = new Vector3f(.138f, .146f, .853f), LEFT = new Vector3f(-.152f, .149f, .864f);

    private static Torso working(float lean, Vector3f left) {
        var aim = new Poise.Aim(RIGHT, left, 0, 0, lean, 0, 0, 0);
        return Torso.working(Sitting.OVER, UNIT, aim, 0, 1).body();
    }

    @Test void restingHandsNeedNoBending() {
        Torso torso = working(.037f, LEFT);
        assertEquals(.037f, torso.bend(), .03f);
        assertTrue(torso.neck().z < WAIST.z && torso.shoulder(1, 6).x > 0 && torso.shoulder(-1, 6).x < 0);
    }

    /** The hand of another person really is where the dice they gather are. */
    @Test void handKeepsToTheDiceWithoutStretchingTheArm() {
        int samples = 0, missed = 0;
        for (int seed = 0; seed < 300; seed++) {
            var motion = new DiceMotion(new Random(seed), seed % 63 + 1, true, List.of());
            Vector3f[] sources = new Vector3f[6];
            for (int i = 0; i < 6; i++) {
                if (motion.tracks[i] != null) sources[i] = motion.tracks[i].position(motion.duration).add(0, .053f, 0);
            }
            boolean stowing = seed % 2 == 0;
            var gather = new DiceGather(0, sources, stowing, 1);
            for (int ms = 0; ms < gather.duration; ms += 5) {
                Vector3f left = new Vector3f(LEFT).lerp(gather.fist(ms), gather.reaching(ms));
                Torso torso = working(.1f, left);
                assertTrue(torso.bend() < .92f, "never lies on the table"); // forwards and a little to one side
                if (ms >= gather.contact(gather.first()) && ms <= gather.withdraw) {
                    samples++;
                    float gap = torso.shoulder(-1, 6).distance(left) - Torso.ARM * UNIT;
                    if (gap > .02f) missed++;
                    assertTrue(gap < .2f, "gap " + gap);
                }
            }
        }
        assertTrue(missed < samples * .03f, missed + " of " + samples);
    }

    /** The model part of the body turns about the waist as the torso does. */
    @Test void modelPartTurnsAboutTheWaist() {
        var torso = new Torso(WAIST, new Quaternionf().rotationAxis(.6f, -.8f, 0, -.6f).rotateY(-.7f), UNIT);
        var part = new ModelPart(List.of(), Map.of());
        var turn = torso.turn();
        SeatedModel.place(part, torso.neck().sub(WAIST).div(UNIT), new Quaternionf(-turn.x, -turn.y, turn.z, turn.w));
        var pose = new PoseStack();
        part.translateAndRotate(pose);
        assertTrue(pose.last().pose().transformPosition(new Vector3f(0, .75f, 0)).distance(0, .75f, 0) < 1e-4f);
        // the left shoulder of the model, 2 pixels below the neck
        Vector3f shoulder = pose.last().pose().transformPosition(new Vector3f(6 / 16f, 2 / 16f, 0)).mul(16 * UNIT);
        Vector3f expected = torso.shoulder(-1, 6).sub(WAIST);
        assertTrue(shoulder.distance(-expected.x, 12 * UNIT - expected.y, expected.z) < 1e-4f, shoulder + " " + expected);
    }
}
