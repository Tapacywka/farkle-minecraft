package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import org.joml.Intersectionf;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class BentLimbTest {
    record Point(Vector3f at, float u, float v) {
    }

    static final class Capture implements VertexConsumer {
        final ArrayList<Point> points = new ArrayList<>();
        Vector3f at;

        public VertexConsumer addVertex(float x, float y, float z) {
            at = new Vector3f(x, y, z); return this;
        }
        public VertexConsumer setUv(float u, float v) {
            points.add(new Point(at, u, v)); return this;
        }
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }
        public VertexConsumer setColor(int color) {
            return this;
        }
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }
        public VertexConsumer setUv3(float u, float v) {
            return this;
        }
        public VertexConsumer setLineWidth(float width) {
            return this;
        }
        public VertexConsumer setNormal(float x, float y, float z) {
            assertTrue(new Vector3f(x, y, z).isFinite());
            return this;
        }
    }

    private static final List<BentLimb> LIMBS = List.of(new BentLimb(40, 16, 3, 0, 64), new BentLimb(48, 48, 4, .25f, 64),
            new BentLimb(40, 16, 4, 1, 32), new BentLimb(0, 16, 4, .5f, 32));
    private static final List<Vector3f> SIDES = List.of(new Vector3f(1, 0, 0), new Vector3f(-1, 0, 0), new Vector3f(0, 0, 1),
            new Vector3f(0, 0, -1));

    private static Capture draw(BentLimb limb, Vector3f outer, int angle, boolean mirror) {
        var out = new Capture();
        limb.draw(BentLimb.Bend.towards(new Vector3f(.2f, -.3f, .1f), new Vector3f(.3f, .8f, -.5f), new Vector3f(1, .2f, .4f),
                outer, (float) Math.toRadians(angle)), mirror, new PoseStack().last(), out, 0, 0, -1);
        return out;
    }

    /** Whoever stands up or sits down changes from the model of the game to this one and back without anybody noticing. */
    @Test void aStraightLimbIsThatOfTheGame() {
        for (var limb : LIMBS) for (boolean mirror : new boolean[]{true, false}) {
            var vanilla = new Capture();
            float e = limb.extra();
            new ModelPart.Cube(limb.u(), limb.v(), -limb.width() * .5f, -1, -2, limb.width(), 12, 4, e, e, e, mirror, 64,
                    limb.height(), EnumSet.allOf(Direction.class)).compile(new PoseStack().last(), vanilla, 0, 0, -1);
            for (Vector3f outer : SIDES) {
                var out = new Capture();
                limb.draw(new BentLimb.Bend(new Vector3f(), new Quaternionf(), outer, 0), mirror, new PoseStack().last(), out, 0,
                        0, -1);
                assertEquals(24, vanilla.points.size());
                for (Point p : vanilla.points) assertTrue(out.points.stream().anyMatch(q -> same(p, q)), "" + p);
            }
        }
    }

    private static boolean same(Point p, Point q) {
        return p.at.distance(q.at) < 1e-6f && Math.abs(p.u - q.u) < 1e-6f && Math.abs(p.v - q.v) < 1e-6f;
    }

    /** At no angle is a pixel of the skin longer, shorter or slanted. */
    @Test void noPixelIsStretched() {
        for (var limb : LIMBS) for (Vector3f outer : SIDES) for (int angle = 0; angle <= 170; angle += 10) {
            List<Point> all = draw(limb, outer, angle, false).points;
            for (int i = 0; i < all.size(); i += 4) {
                float more = 2 * limb.extra();
                for (int k = 0; k < 6; k++) {
                    Point a = all.get(i + new int[]{0, 0, 0, 1, 1, 2}[k]), b = all.get(i + new int[]{1, 2, 3, 2, 3, 3}[k]);
                    // What is worn over a skin is a little larger than its pixels, in the game too.
                    float far = 16 * a.at.distance(b.at), across = (b.u - a.u) * 64, down = (b.v - a.v) * limb.height(), best = 9;
                    for (float wide : new float[]{4, limb.width()}) for (float high : new float[]{4, 12}) {
                        double side = across * (wide + more) / wide, like = Math.hypot(side, down * (high + more) / high);
                        // Beyond the hinge there is one and the same row in pieces no longer than a pixel.
                        if (Math.abs(down) < 1e-4f && far > side && far < Math.hypot(side, 1.03)) best = 0;
                        best = Math.min(best, (float) Math.abs(like - far));
                    }
                    assertTrue(best < .03f, limb + " " + outer + " at " + angle + ", face " + i / 4 + ": " + best);
                }
            }
        }
    }

    /** A sleeve that ends above the elbow does not begin once more below it. */
    @Test void theForearmShowsOnlyItsOwnRows() {
        for (var limb : LIMBS) for (Vector3f outer : SIDES) for (int angle = 5; angle <= 150; angle += 5) {
            var bend = new BentLimb.Bend(new Vector3f(), new Quaternionf(), outer, (float) Math.toRadians(angle));
            var sides = limb.faces(false, 0, 0, -1).stream().filter(face -> Math.abs(face.getFirst().normal().y) < .5f).toList();
            for (var face : sides) LimbHalves.bend(face, bend, limb.extra() == 0, (c, at, normal, above) -> {
                float row = c.v() * limb.height() - limb.v() - 4;
                // Nor does a cuff or a boot get to an elbow or a knee: beyond the hinge one sees the row next to it and no other.
                boolean beyond = above || new Vector3f(at).sub(bend.joint()).rotate(bend.lower().conjugate()).y < -1e-4f;
                assertTrue(row > (above ? -1e-3f : 6 - 1e-6f) && row < (beyond ? 7 : 12) + 1e-3f, above + " at " + bend + ": "
                        + row);
            });
        }
    }

    /** At an elbow and at a knee one sees the half that hangs on the body, with whatever is worn on it, and not the other one. */
    @Test void theUpperHalfIsWholeAtTheHinge() {
        for (var limb : LIMBS) for (Vector3f outer : SIDES) for (int angle = 5; angle <= 150; angle += 5) {
            var bend = new BentLimb.Bend(new Vector3f(), new Quaternionf(), outer, (float) Math.toRadians(angle));
            Vector3f axis = bend.axis();
            float[] near = {9, 9};
            var corners = new ArrayList<Vector3f>();
            for (var face : limb.faces(false, 0, 0, -1)) LimbHalves.bend(face, bend, limb.extra() == 0, (c, at, normal, above) -> {
                corners.add(at);
                if (corners.size() < 4) return;
                // From the side, a little above the hinge in the middle of the limb, where both halves are.
                Vector3f from = bend.joint().add(.0013f, -.002f, .0017f).fma(1, axis), way = new Vector3f(axis).negate();
                for (int k = 1; k < 3; k++) {
                    float far = Intersectionf.intersectRayTriangle(from, way, corners.get(0), corners.get(k),
                            corners.get(k + 1), 1e-9f);
                    if (far >= 0) near[above ? 0 : 1] = Math.min(near[above ? 0 : 1], far);
                }
                corners.clear();
            });
            assertTrue(near[0] < near[1] - 1e-4f, limb + " " + outer + " at " + angle + ": " + near[0] + " " + near[1]);
        }
    }

    /** No face of one half goes on inside of the other: its edge would lie in the side of that and show there as a hair. */
    @Test void noFaceGoesIntoTheOtherHalf() {
        for (var limb : LIMBS) for (Vector3f outer : SIDES) for (int angle = 5; angle <= 150; angle += 5) {
            var bend = new BentLimb.Bend(new Vector3f(), new Quaternionf(), outer, (float) Math.toRadians(angle));
            for (var face : limb.faces(false, 0, 0, -1)) {
                Vector3f way = face.getFirst().normal();
                if (Math.abs(way.dot(bend.axis())) > .5f || Math.abs(way.y) > .5f) continue;
                float reach = Math.abs(face.getFirst().at().dot(outer)), length = (6 + limb.extra()) / 16;
                String where = limb + " " + outer + " at " + angle + ", above ";
                LimbHalves.bend(face, bend, limb.extra() == 0, (c, at, normal, above) -> {
                    at.sub(bend.joint());
                    if (above) at.rotate(bend.lower().conjugate());
                    float along = above ? at.y : -at.y;
                    float in = Math.min(reach - Math.abs(at.dot(outer)), Math.min(along, length - along));
                    assertTrue(in < 1e-4f, where + above + ": " + in * 16);
                });
            }
        }
    }

    /** From wherever one looks: there is no hole in a limb, and no two of its faces are in the same place. */
    @Test void aLimbIsClosedAtEveryBend() {
        var random = new Random(7);
        for (var limb : LIMBS) for (Vector3f outer : SIDES) for (int angle = 0; angle <= 150; angle += 5) {
            var bend = new BentLimb.Bend(new Vector3f(), new Quaternionf(), outer, (float) Math.toRadians(angle));
            var quads = new ArrayList<Vector3f[]>();
            var corners = new ArrayList<Vector3f>();
            for (var face : limb.faces(false, 0, 0, -1)) LimbHalves.bend(face, bend, limb.extra() == 0, (c, at, normal, above) -> {
                corners.add(at);
                if (corners.size() < 4) return;
                quads.add(new Vector3f[]{corners.get(0), corners.get(1), corners.get(2), normal});
                quads.add(new Vector3f[]{corners.get(0), corners.get(2), corners.get(3), normal});
                corners.clear();
            });
            int met = 0;
            for (int ray = 0; ray < 400; ray++) {
                Vector3f from = new Vector3f(random.nextFloat() - .5f, random.nextFloat() - .5f, random.nextFloat()
                        - .5f).normalize(2);
                Vector3f to = bend.joint().add((random.nextFloat() - .5f) * .7f, (random.nextFloat() - .5f) * .7f,
                        (random.nextFloat() - .5f) * .7f);
                Vector3f way = to.sub(from).normalize();
                String seen = seen(quads, from, way);
                if (seen.equals("nothing")) continue;
                met++;
                // What is worn is hollow in the game as well.
                if (limb.extra() > 0 && seen.equals(INSIDE)) continue;
                // A ray can slip between two faces that meet. A hole is there for the next one as well.
                if (!seen.isEmpty()) seen = seen(quads, from, new Vector3f(way).add(.0007f, -.0011f, .0005f).normalize());
                assertTrue(seen.isEmpty() || seen.equals("nothing"), seen + " " + limb + " " + outer + " at " + angle + " from "
                        + from + " by " + way);
            }
            assertTrue(met > 40, "" + met);
        }
    }

    private static final String INSIDE = "one sees the inside of";

    // What is wrong with the first thing on this way, if anything.
    private static String seen(List<Vector3f[]> quads, Vector3f from, Vector3f way) {
        float near = 9, next = 9, looks = 0;
        for (Vector3f[] q : quads) {
            float far = Intersectionf.intersectRayTriangle(from, way, q[0], q[1], q[2], 1e-9f);
            if (far < 0) continue;
            if (far < near) {
                next = near;
                near = far;
                looks = way.dot(q[3]);
            } else next = Math.min(next, far);
        }
        if (near > 8) return "nothing";
        if (looks > 1e-3f) return INSIDE;
        return next - near < 1e-6f && looks < -1e-2f && !edge(quads, new Vector3f(from).fma(near, way))
                ? "twice the same place in" : "";
    }

    // Two faces that meet at an edge are both hit there.
    private static boolean edge(List<Vector3f[]> quads, Vector3f at) {
        for (Vector3f[] q : quads) for (int i = 0; i < 3; i++) {
            Vector3f a = q[i], b = q[(i + 1) % 3];
            if (a.distance(b) > 0 && Intersectionf.distancePointLine(at.x, at.y, at.z, a.x, a.y, a.z, b.x, b.y,
                    b.z) < 1e-4f) return true;
        }
        return false;
    }

    /** A hand is where it was when the limb still was in one piece. */
    @Test void aLimbGoesWhereItIsTold() {
        for (Vector3f outer : SIDES) for (int angle = 0; angle <= 150; angle += 15) {
            Vector3f along = new Vector3f(.3f, .8f, -.5f).normalize(), facing = new Vector3f(1, .2f, .4f);
            Vector3f out = new Vector3f(facing).fma(-facing.dot(along), along).normalize();
            var bend = BentLimb.Bend.towards(new Vector3f(1, 2, 3), along, facing, outer, (float) Math.toRadians(angle));
            assertEquals(0, new Vector3f(outer).rotate(bend.upper()).distance(out), 1e-5f);
            double turn = Math.toRadians(angle);
            Vector3f way = new Vector3f(along).mul((float) Math.cos(turn)).fma(-(float) Math.sin(turn), out);
            Vector3f end = new Vector3f(1, 2, 3).fma(5 / 16f, along).fma(5 / 16f, way);
            assertEquals(0, bend.end().distance(end), 1e-5f, outer + " at " + angle);
        }
    }
}
