package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WornLimbsTest {
    private static final float FAR = 2048 / 16f;

    private static BentLimb.Bend bend(int limb, float angle) {
        Vector3f outer = limb > 1 ? new Vector3f(0, 0, -1) : new Vector3f(limb == 0 ? -1 : 1, 0, 0);
        return BentLimb.Bend.towards(new Vector3f(limb * .3f, .1f, -.2f), new Vector3f(.3f, .8f, -.2f), new Vector3f(.5f, 0, -1),
                outer, angle);
    }

    /** The armour of the game is bent to exactly the shape of the arms and legs below it. */
    @Test void aSleeveOfTheGameTakesTheShapeOfTheLimb() {
        for (float angle = 0; angle < 2.4f; angle += .4f) {
            BentLimb.Bend[] bends = {bend(0, angle), bend(1, angle), bend(2, angle), bend(3, angle) };
            for (int limb = 0; limb < 4; limb++) {
                var pose = new PoseStack();
                pose.translate(.4f, 1.2f, -3);
                pose.last().rotate(Axis.YP.rotationDegrees(33));
                var model = new Matrix4f(pose.last().pose());
                var wanted = new BentLimbTest.Capture();
                boolean mirror = limb % 2 == 1;
                new BentLimb(40, 16, 4, 1, 32).draw(bends[limb], mirror, pose.last(), wanted, 0, 0, -1);

                var worn = new BentLimbTest.Capture();
                var sleeves = new WornLimbs.Sleeves(worn, model, new Matrix4f(model).invert(), bends, 1 / 16f);
                float way = mirror ? -FAR : FAR;
                pose.translate(limb < 2 ? way : 0, 0, limb < 2 ? 0 : way);
                float x = limb == 0 ? -3 : limb == 1 ? -1 : -2, y = limb < 2 ? -2 : 0;
                new ModelPart.Cube(40, 16, x, y, -2, 4, 12, 4, 1, 1, 1, mirror, 64, 32, EnumSet.allOf(Direction.class))
                        .compile(pose.last(), sleeves, 0, 0, -1);
                assertEquals(wanted.points.size(), worn.points.size());
                for (var p : wanted.points) {
                    assertTrue(worn.points.stream().anyMatch(q -> q.at().distance(p.at()) < 2e-3f
                            && Math.abs(q.u() - p.u()) < 1e-4f && Math.abs(q.v() - p.v()) < 1e-4f),
                            limb + " at " + angle + ": " + p);
                }
            }
        }
    }

    /** Helmets, chest plates, capes and the like are left alone. */
    @Test void whatIsNotWornOnLimbsStaysWhereItIs() {
        var pose = new PoseStack();
        var plain = new BentLimbTest.Capture();
        var same = new BentLimbTest.Capture();
        var cube = new ModelPart.Cube(16, 16, -4, 0, -2, 8, 12, 4, 1, 1, 1, false, 64, 32, EnumSet.allOf(Direction.class));
        cube.compile(pose.last(), plain, 0, 0, -1);
        BentLimb.Bend[] bends = {bend(0, 1), bend(1, 1), bend(2, 1), bend(3, 1) };
        cube.compile(pose.last(), new WornLimbs.Sleeves(same, new Matrix4f(), new Matrix4f(), bends, 1 / 16f), 0, 0, -1);
        assertEquals(plain.points, same.points);
    }

    /** The rows of armour of other mods need not be as high as pixels. Beyond the hinge there is still only one of them. */
    @Test void nothingOfTheNextRowGetsBeyondTheHinge() {
        float half = BentLimb.Bend.HALF, top = half - .3f / 16, high = 7 / 16f;
        for (float angle : new float[]{.3f, 1.2f, 2, 2.6f}) for (int side = -1; side <= 1; side += 2) {
            var bend = bend(0, angle);
            Vector3f out = new Vector3f(bend.outer()).mul(side), across = bend.axis();
            List<LimbHalves.Corner> face = new ArrayList<>();
            for (int[] c : new int[][]{{-1, 0}, {1, 0}, {1, 1}, {-1, 1}}) {
                Vector3f at = new Vector3f(out).add(new Vector3f(across).mul(c[0])).mul(3 / 16f).add(0, top + c[1] * high, 0);
                face.add(new LimbHalves.Corner(at, out, -1, c[0], 6 * c[1], 0, 0, 0, 0));
            }
            List<float[]> quad = new ArrayList<>();
            LimbHalves.bend(face, bend, false, (c, at, normal, above) -> {
                if (above) at.sub(bend.start()).rotate(bend.upper().conjugate(new Quaternionf()));
                else at.sub(bend.joint()).rotate(bend.lower().conjugate());
                quad.add(new float[]{above ? at.y - half : -at.y, c.v()});
                if (quad.size() < 4) return;
                float beyond = 0, least = 9, most = -9;
                for (float[] one : quad) {
                    beyond += one[0] / 4;
                    least = Math.min(least, one[1]);
                    most = Math.max(most, one[1]);
                }
                quad.clear();
                assertTrue(beyond < 1e-4f || most - least < 1e-3f, angle + " " + above + ": from " + least + " to " + most);
            });
        }
    }

    /** However far it is bent, a joint sticks out no more than the corner of a block. */
    @Test void noJointEndsInAWedge() {
        float half = BentLimb.Bend.HALF, wide = 3 / 16f;
        for (int degrees = 5; degrees <= 170; degrees += 5) for (int side = -1; side <= 1; side += 2) {
            var bend = bend(0, (float) Math.toRadians(degrees));
            Vector3f out = new Vector3f(bend.outer()).mul(side), across = bend.axis();
            List<LimbHalves.Corner> face = new ArrayList<>();
            for (int[] c : new int[][]{{-1, 0}, {1, 0}, {1, 1}, {-1, 1}}) {
                Vector3f at = new Vector3f(out).add(new Vector3f(across).mul(c[0])).mul(wide).add(0, (c[1] * 12 - 1) / 16f, 0);
                face.add(new LimbHalves.Corner(at, out, -1, c[0], 12 * c[1], 0, 0, 0, 0));
            }
            String where = degrees + " degrees, side " + side;
            LimbHalves.bend(face, bend, true, (c, at, normal, above) -> {
                if (above) at.sub(bend.start()).rotate(bend.upper().conjugate(new Quaternionf())).sub(0, half, 0);
                else at.sub(bend.joint()).rotate(bend.lower().conjugate()).mul(1, -1, 1);
                if (at.y > 0) assertTrue(Math.hypot(at.y, at.dot(bend.outer())) < Math.sqrt(2) * wide + 1e-4f, where + ": " + at);
            });
        }
    }

    /** A row that ends just beyond the hinge does not show there as a hair. */
    @Test void nothingOfTheRowAboveGetsBelowTheHinge() {
        float half = BentLimb.Bend.HALF, high = 1.125f / 16, top = half + .05f / 16 - 6 * high;
        for (float angle : new float[]{.3f, 1.2f, 2, 2.6f}) for (int side = -1; side <= 1; side += 2) {
            var bend = bend(0, angle);
            Vector3f out = new Vector3f(bend.outer()).mul(side), across = bend.axis();
            List<LimbHalves.Corner> face = new ArrayList<>();
            for (int[] c : new int[][]{{-1, 0}, {1, 0}, {1, 1}, {-1, 1}}) {
                Vector3f at = new Vector3f(out).add(new Vector3f(across).mul(c[0])).mul(3 / 16f).add(0, top + c[1] * 12 * high,
                        0);
                face.add(new LimbHalves.Corner(at, out, -1, c[0], 12 * c[1], 0, 0, 0, 0));
            }
            LimbHalves.bend(face, bend, false, (c, at, normal, above) -> assertTrue(above || c.v() > 6.1f, angle + ": "
                    + c.v()));
        }
    }

    /** Pieces of other mods may cross the joint at any angle. */
    @Test void aSlantedPieceIsCutWithoutHoles() {
        BentLimb.Bend[] bends = {bend(0, 1.2f), bend(1, 1), bend(2, 1), bend(3, 1) };
        var out = new BentLimbTest.Capture();
        var sleeves = new WornLimbs.Sleeves(out, new Matrix4f(), new Matrix4f(), bends, 1 / 16f);
        float[][] face = {{0, .1f}, {.2f, .3f}, {.1f, .5f}, {-.1f, .2f}};
        for (float[] c : face) {
            sleeves.addVertex(FAR + c[0], c[1], .1f).setColor(-1).setUv(c[0], c[1]).setUv1(0, 0).setUv2(0, 0).setNormal(0, 0,
                    1);
        }
        assertTrue(out.points.size() >= 8 && out.points.size() % 4 == 0);
        for (var p : out.points) assertTrue(p.at().isFinite() && p.at().length() < 2, "" + p);
    }
}
