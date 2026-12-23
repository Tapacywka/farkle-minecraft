package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

class BentLimbTest {
    record Point(Vector3f at, float u, float v) {
    }

    record Edge(Vector3f a, Vector3f b) {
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
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }
        public VertexConsumer setNormal(float x, float y, float z) {
            assertTrue(new Vector3f(x, y, z).isFinite());
            return this;
        }
    }

    @Test void vanillaCornersAndClosedSurfaceAtEveryBend() {
        var pose = new PoseStack().last();
        for (var limb : new BentLimb[]{new BentLimb(40, 16, 3, 0, 64), new BentLimb(48, 48, 4, .25f, 64),
                new BentLimb(40, 16, 4, 1, 32), new BentLimb(0, 16, 4, .5f, 32) }) {
            for (boolean mirror : new boolean[]{true, false}) {
                var vanilla = new Capture();
                float e = limb.extra();
                new ModelPart.Cube(limb.u(), limb.v(), -limb.width() * .5f, -1, -2, limb.width(), 12, 4,
                        e, e, e, mirror, 64, limb.height(), EnumSet.allOf(Direction.class))
                        .compile(pose, vanilla, 0, 0, -1);
                assertEquals(24, vanilla.points.size());
                for (int angle = 0; angle <= 150; angle += 15) {
                    var out = new Capture();
                    var bend = BentLimb.Bend.between(new Vector3f(), new Vector3f(0, 1, 0),
                            new Vector3f(0, 1, 0).rotateX((float) Math.toRadians(angle)));
                    limb.draw(bend, mirror, pose, out, 0, 0, -1);
                    assertEquals(40, out.points.size());
                    if (angle == 0) assertTrue(out.points.containsAll(vanilla.points));
                    var edges = new HashSet<Edge>();
                    for (int i = 0; i < 40; i++) {
                        var a = out.points.get(i).at();
                        var b = out.points.get(i % 4 == 3 ? i - 3 : i + 1).at();
                        assertTrue(edges.add(new Edge(a, b)));
                    }
                    for (var edge : edges) assertTrue(edges.contains(new Edge(edge.b, edge.a)));
                }
            }
        }
    }
}
