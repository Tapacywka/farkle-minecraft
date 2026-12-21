package dev.farkle.client;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Separating axes for the corner-cut cube drawn by TableMeshes. */
final class DieHull {
    private static final float HALF = FarkleSession.DIE / 2;
    private static final float INSET = FarkleSession.DIE * TableMeshes.CUT;
    private static final float DIAMETER_SQ = 4 * (2 * HALF * HALF + (HALF - INSET) * (HALF - INSET));
    private final Vector3f[] edges = new Vector3f[9];
    private final Vector3f[] faces = new Vector3f[7];
    private final Vector3f cross = new Vector3f();
    final Vector3f normal = new Vector3f();
    float penetration;
    float width, height, depth;

    DieHull() {
        for (int i = 0; i < edges.length; i++) edges[i] = new Vector3f();
        for (int i = 0; i < faces.length; i++) faces[i] = i < 3 ? edges[i] : new Vector3f();
        set(new Quaternionf());
    }

    void set(Quaternionf q) {
        q.transformPositiveX(edges[0]);
        q.transformPositiveY(edges[1]);
        q.transformPositiveZ(edges[2]);
        // Cutting each corner adds diagonal edges and a triangular face.
        for (int i = 0; i < 3; i++) {
            Vector3f a = edges[i], b = edges[(i + 1) % 3];
            a.add(b, edges[3 + 2 * i]);
            a.sub(b, edges[4 + 2 * i]);
        }
        edges[3].add(edges[2], faces[3]);
        edges[3].sub(edges[2], faces[4]);
        edges[4].add(edges[2], faces[5]);
        edges[4].sub(edges[2], faces[6]);
        width = extent(edges[0].x, edges[1].x, edges[2].x);
        height = extent(edges[0].y, edges[1].y, edges[2].y);
        depth = extent(edges[0].z, edges[1].z, edges[2].z);
    }

    static float extent(float x, float y, float z) {
        x = Math.abs(x);
        y = Math.abs(y);
        z = Math.abs(z);
        return HALF * (x + y + z) - INSET * Math.min(x, Math.min(y, z));
    }

    private float project(Vector3f axis) {
        return extent(axis.dot(edges[0]), axis.dot(edges[1]), axis.dot(edges[2]));
    }

    // Keep the 3D normal for momentum and a separate in-plane correction
    // (out.x/z, distance out.y) so a pile cannot settle on the scoring faces.
    boolean contact(DieHull b, float dx, float dy, float dz, Vector3f out) {
        if (dx * dx + dy * dy + dz * dz >= DIAMETER_SQ ||
                Math.abs(dx) >= width + b.width || Math.abs(dy) >= height + b.height ||
                Math.abs(dz) >= depth + b.depth) return false;
        out.set(0, Float.POSITIVE_INFINITY, 0);
        penetration = Float.POSITIVE_INFINITY;
        for (Vector3f n : faces) if (separated(n, b, dx, dy, dz, out)) return false;
        for (Vector3f n : b.faces) if (separated(n, b, dx, dy, dz, out)) return false;
        for (Vector3f aEdge : edges) for (Vector3f bEdge : b.edges) {
            aEdge.cross(bEdge, cross);
            if (cross.lengthSquared() > 1e-10f && separated(cross, b, dx, dy, dz, out)) return false;
        }
        return true;
    }

    private boolean separated(Vector3f n, DieHull b, float dx, float dy, float dz, Vector3f out) {
        float offset = n.dot(dx, dy, dz);
        float overlap = project(n) + b.project(n) - Math.abs(offset);
        if (overlap <= 0) return true;
        float horizontal = n.x * n.x + n.z * n.z;
        float lengthSq = horizontal + n.y * n.y;
        if (overlap * overlap < penetration * penetration * lengthSq) {
            float inv = 1f / (float)Math.sqrt(lengthSq);
            penetration = overlap * inv;
            normal.set(n).mul(Math.copySign(inv, offset));
        }
        if (horizontal > 1e-10f && overlap * overlap < out.y * out.y * horizontal) {
            float inv = 1f / (float)Math.sqrt(horizontal);
            float sign = Math.copySign(inv, offset);
            out.set(n.x * sign, overlap * inv, n.z * sign);
        }
        return false;
    }
}
