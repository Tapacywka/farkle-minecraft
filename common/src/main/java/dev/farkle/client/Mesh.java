package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.FastColor;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** A flat-shaded shape that is worked out once and then only drawn. Each four corners in a row form a face. */
final class Mesh {
    private record Vertex(Vector3f pos, Vector3f normal, float u, float v, int color) {
    }

    private final List<Vertex> vertices = new ArrayList<>();

    void draw(PoseStack.Pose pose, VertexConsumer out, int light, int overlay) {
        draw(pose, out, light, overlay, -1);
    }

    void draw(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int tint) {
        for (Vertex v : vertices) {
            Vector3f p = v.pos, n = v.normal;
            out.addVertex(pose, p.x, p.y, p.z).setColor(FastColor.ARGB32.multiply(v.color, tint)).setUv(v.u, v.v)
                    .setOverlay(overlay).setLight(light).setNormal(pose, n.x, n.y, n.z);
        }
    }

    void corner(Vector3f at, Vector3f normal, float u, float v) {
        vertices.add(new Vertex(at, normal, u, v, -1));
    }

    /**
     * A face with a place in the texture for each of its corners.
     *
     * @param outward points roughly to where the face is seen from
     */
    void face(Vector3f[] corners, float[] u, float[] v, int color, Vector3f outward) {
        Vector3f normal = new Vector3f(corners[2]).sub(corners[0]).cross(new Vector3f(corners[3]).sub(corners[1]));
        if (normal.lengthSquared() < 1e-12f) return;
        boolean turned = normal.normalize().dot(outward) < 0;
        if (turned) normal.negate();
        for (int i = 0; i < 4; i++) {
            int k = turned ? 3 - i : i;
            vertices.add(new Vertex(corners[k], normal, u[k], v[k], color));
        }
    }

    /** A face with an upright piece of the texture, whose lower edge lies along the first two corners. */
    void upright(Vector3f[] corners, float left, float top, float right, float bottom, int color, Vector3f outward) {
        Vector3f normal = new Vector3f(corners[1]).sub(corners[0]).cross(new Vector3f(corners[2]).sub(corners[0]));
        // Seen from the other side, left and right change places.
        boolean turned = normal.dot(outward) < 0;
        float a = turned ? right : left, b = turned ? left : right;
        face(corners, new float[]{a, b, b, a}, new float[]{bottom, bottom, top, top}, color, outward);
    }
}
