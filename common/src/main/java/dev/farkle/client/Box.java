package dev.farkle.client;

import org.joml.Vector3f;

/**
 * A part of a body or of a table. It may be turned any way.
 *
 * @param x    unit vectors along its edges, like y and z
 * @param half half the length of its edges
 */
record Box(Vector3f middle, Vector3f x, Vector3f y, Vector3f z, Vector3f half) {
    private static final Vector3f X = new Vector3f(1, 0, 0), Y = new Vector3f(0, 1, 0), Z = new Vector3f(0, 0, 1);

    /** One that is not turned, between two of its corners. */
    static Box between(Vector3f from, Vector3f to) {
        return new Box(new Vector3f(from).add(to).div(2), X, Y, Z, new Vector3f(to).sub(from).div(2).absolute());
    }

    /** The shortest way out of the other one, 0 when they do not meet. */
    float depth(Box o) {
        float dx = o.middle.x - middle.x, dy = o.middle.y - middle.y, dz = o.middle.z - middle.z;
        float reach = half.length() + o.half.length();
        if (dx * dx + dy * dy + dz * dz >= reach * reach) return 0;
        Vector3f[] mine = {x, y, z}, its = {o.x, o.y, o.z};
        float least = Float.POSITIVE_INFINITY;
        for (int i = 0; i < 6; i++) {
            Vector3f axis = i < 3 ? mine[i] : its[i - 3];
            least = Math.min(least, shared(o, axis.x, axis.y, axis.z, dx, dy, dz));
            if (least <= 0) return 0;
        }
        for (Vector3f a : mine) for (Vector3f b : its) {
            float cx = a.y * b.z - a.z * b.y, cy = a.z * b.x - a.x * b.z, cz = a.x * b.y - a.y * b.x;
            float length = (float) Math.sqrt(cx * cx + cy * cy + cz * cz);
            if (length < 1e-3f) continue;
            least = Math.min(least, shared(o, cx / length, cy / length, cz / length, dx, dy, dz));
            if (least <= 0) return 0;
        }
        return least;
    }

    /** Whether any of it is within a ball. */
    boolean meets(Vector3f ball, float radius) {
        float dx = ball.x - middle.x, dy = ball.y - middle.y, dz = ball.z - middle.z, far = 0;
        for (int i = 0; i < 3; i++) {
            Vector3f axis = i == 0 ? x : i == 1 ? y : z;
            float out = Math.max(0, Math.abs(dx * axis.x + dy * axis.y + dz * axis.z) - half.get(i));
            far += out * out;
        }
        return far <= radius * radius;
    }

    // How much they share along this axis.
    private float shared(Box o, float ax, float ay, float az, float dx, float dy, float dz) {
        return along(ax, ay, az) + o.along(ax, ay, az) - Math.abs(ax * dx + ay * dy + az * dz);
    }

    private float along(float ax, float ay, float az) {
        return half.x * Math.abs(ax * x.x + ay * x.y + az * x.z) + half.y * Math.abs(ax * y.x + ay * y.y + az * y.z)
                + half.z * Math.abs(ax * z.x + ay * z.y + az * z.z);
    }
}
