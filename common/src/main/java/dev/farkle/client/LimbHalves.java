package dev.farkle.client;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * Cuts whatever is drawn on a straight limb in two stiff halves and turns each with its half of the bend: the skin, a sleeve
 * or armour. Both halves go on beyond the hinge until their outer edges meet. There both show the first row of the lower one,
 * so that a sleeve that ends above the elbow does not begin once more below it, and no cuff gets to the elbow. The half that
 * hangs on the body is whole, and the other one goes into it.
 */
final class LimbHalves {
    /** A corner of a face: down along the limb from the start of its bend, and bent in the space of the model. */
    record Corner(Vector3f at, Vector3f normal, int color, float u, float v, int u1, int v1, int u2, int v2) {
        Corner towards(Corner o, float t) {
            return new Corner(new Vector3f(at).lerp(o.at, t), normal == o.normal ? normal : new Vector3f(normal).lerp(o.normal, t),
                    color, u + (o.u - u) * t, v + (o.v - v) * t, u1, v1, u2, v2);
        }

        /** The same corner in another place. */
        Corner at(Vector3f at, Vector3f normal) {
            return new Corner(at, normal, color, u, v, u1, v1, u2, v2);
        }

        /** The same corner with the colour from so far on the way to that one. */
        private Corner coloured(Corner o, float t) {
            return new Corner(at, normal, color, u + (o.u - u) * t, v + (o.v - v) * t, u1, v1, u2, v2);
        }
    }

    interface Out {
        /**
         * Called for four corners after each other.
         *
         * @param corner what has its colour
         * @param at     where it is by now; the receiver may change this and the normal
         * @param above  whether they belong to the upper half
         */
        void corner(Corner corner, Vector3f at, Vector3f normal, boolean above);
    }

    private static final float HALF = BentLimb.Bend.HALF, NEAR = 1e-5f;
    /** The tangent of half a right angle. Sharper bends end in a flat, because their outer edges would only meet in a wedge. */
    private static final float RIGHT = 1 + 1e-3f;
    /** So much of the lower half is shown beyond the hinge, again and again: the row of pixels next to that. */
    private static final float ROW = 1 / 16f;
    /** So much thinner the lower half of something is than the upper one, whose sides are in one plane with its own. */
    private static final float THINNER = .01f / 16;

    private final BentLimb.Bend bend;
    private final Out out;
    private final Quaternionf lower;
    private final Vector3f joint, axis;
    /** How far the outer side of this thing is from the middle of the limb. */
    private final float reach;
    private final float sin, cos, tan;
    /** Whether it ends in a flat, how far from the hinge that is, where it begins at the outer side, and its length to the middle. */
    private final boolean flat;
    private final float tip, rise, length;

    private LimbHalves(BentLimb.Bend bend, float reach, Out out) {
        this.bend = bend;
        this.reach = reach;
        this.out = out;
        lower = bend.lower();
        joint = bend.joint();
        axis = bend.axis();
        sin = (float) Math.sin(bend.angle() / 2);
        cos = (float) Math.cos(bend.angle() / 2);
        tan = sin / Math.max(cos, NEAR);
        flat = tan > RIGHT;
        // A joint is never thinner than the limb.
        tip = reach * Math.max(1, 2 * cos);
        rise = (tip - reach * cos) / Math.max(sin, NEAR);
        length = reach * sin - rise * cos;
    }

    /** @param solid whether nothing of it is transparent, so that whatever is behind it need not be drawn */
    static void bend(List<Corner> face, BentLimb.Bend bend, boolean solid, Out out) {
        float reach = 0;
        for (Corner c : face) reach = Math.max(reach, Math.abs(c.at.dot(bend.outer())));
        new LimbHalves(bend, reach, out).bend(face, solid);
    }

    private float side(Vector3f at) {
        return at.dot(bend.outer());
    }

    // How far a half goes on beyond the hinge so that it ends inside of the other one or at its outer edge.
    private float lap(float side) {
        if (!flat) return reach * tan;
        // Beyond a right angle its inner edge would come out on the other side.
        float inner = reach / tan;
        return inner + (side + reach) * (tip * sin - inner) / (tip * cos + reach);
    }

    // How far it goes on before the flat.
    private float end(float side) {
        return flat ? rise + (reach - side) / tan : Float.MAX_VALUE;
    }

    private void bend(List<Corner> face, boolean solid) {
        List<Corner> own = new ArrayList<>(cut(face, at -> at.y - HALF));
        // How far it goes up and down from the hinge.
        float up = -Float.MAX_VALUE, down = 0;
        for (Corner c : face) up = Math.max(up, HALF - c.at.y);
        for (Corner c : own) down = Math.max(down, c.at.y - HALF);
        // What only touches the hinge belongs to the upper half.
        boolean below = down > NEAR;
        if (tan < 1e-4f) {
            turn(cut(face, at -> HALF - at.y), true);
            if (below) turn(own, false);
            return;
        }
        boolean side = Math.abs(face.getFirst().normal.dot(axis)) > .5f;
        boolean end = Math.abs(face.getFirst().normal.y) > .5f;
        boolean outer = flat && face.getFirst().normal.dot(bend.outer()) > .5f;
        for (var part : below ? rows(face, 1, down) : List.of(face)) {
            List<Corner> above = cut(cut(part, at -> HALF + lap(side(at)) - at.y), at -> HALF + end(side(at)) - at.y);
            // Faces that go into the other half end at its surface: their edges would show as hairs in its sides.
            if (side || end || !below) turn(above, true);
            else beside(above, true, down);
            if (outer) flat(part, true);
        }
        if (!solid) own.replaceAll(c -> c.at(new Vector3f(c.at).fma(-THINNER * Math.signum(c.at.dot(axis)), axis), c.normal));
        if (!below) return;
        // The first row of armour may begin a little beyond the hinge: before that no hair of the one above it shows.
        float row = .4f * Math.min(ROW, down);
        List<List<Corner>> parts = new ArrayList<>(List.of(level(cut(own, at -> HALF + row - at.y), 1, row),
                cut(own, at -> at.y - HALF - row)));
        for (var part : rows(turned(own, HALF), -1, down)) {
            parts.add(cut(cut(part, at -> at.y - HALF + lap(side(at))), at -> at.y - HALF + end(side(at))));
            if (outer) flat(part, false);
        }
        // Where the sides of both halves are in one plane, only the upper one is seen.
        for (var part : parts) {
            if (up <= NEAR || end || side && !solid) turn(part, false);
            else beside(part, false, up);
        }
    }

    /**
     * A face that goes on beyond the hinge with nothing but the row next to that, again and again. Each time it is turned
     * around, so that its pixels do not look longer than they are.
     *
     * @param way  1 for one that goes on downwards, -1 for one that goes on upwards
     * @param down how far it goes on
     */
    private List<List<Corner>> rows(List<Corner> face, int way, float down) {
        List<Corner> ends = cut(cut(face, at -> way * (at.y - HALF)), at -> ROW - way * (at.y - HALF));
        if (ends.size() < 3) return List.of(face);
        List<Corner> before = cut(face, at -> way * (HALF - at.y)), whole = new ArrayList<>(before);
        // Never so close to the row after it that this could show.
        whole.replaceAll(c -> Math.abs(c.at.y - HALF) < NEAR ? c.coloured(opposite(c, before), .0005f) : c);
        // The rows of armour need not be as high as pixels. No bit of another one gets in, and none is met at its edge.
        List<Corner> next = level(ends, way, .4f * Math.min(ROW, down));
        List<List<Corner>> parts = new ArrayList<>(List.of(whole, next));
        // No more of them than the longest side takes.
        float far = Math.min(down, Math.max(lap(-reach), lap(reach)));
        for (int i = 1; i * ROW < far - NEAR; i++) {
            next = turned(next, HALF + way * i * ROW);
            parts.add(cut(next, at -> down - way * (at.y - HALF)));
        }
        return parts;
    }

    // The same place, all of it with the colours that are so far beyond the hinge.
    private static List<Corner> level(List<Corner> face, int way, float row) {
        List<Corner> level = new ArrayList<>(face);
        level.replaceAll(c -> {
            Corner o = opposite(c, face);
            float along = way * (c.at.y - HALF), length = way * (o.at.y - HALF) - along;
            return Math.abs(length) < NEAR ? c : c.coloured(o, (row - along) / length);
        });
        return level;
    }

    // The corner at the other end of the same side.
    private static Corner opposite(Corner c, List<Corner> face) {
        return Collections.max(face, Comparator.comparingDouble(o -> Math.abs(o.at.y - c.at.y) - Math.abs(o.at.x - c.at.x)
                - Math.abs(o.at.z - c.at.z)));
    }

    // Half a turn in its own plane, around the middle of its width at this height.
    private static List<Corner> turned(List<Corner> face, float at) {
        Vector3f low = new Vector3f(face.getFirst().at), high = new Vector3f(low);
        for (Corner c : face) {
            low.min(c.at);
            high.max(c.at);
        }
        List<Corner> turned = new ArrayList<>(face);
        turned.replaceAll(c -> c.at(new Vector3f(low.x + high.x - c.at.x, 2 * at - c.at.y, low.z + high.z - c.at.z), c.normal));
        return turned;
    }

    // What the other half, which is this long, leaves to be seen of a face of this one: beside it, and beyond both its ends.
    private void beside(List<Corner> face, boolean above, float length) {
        int way = above ? 1 : -1;
        ToDoubleFunction<Vector3f> across = at -> side(at) * (2 * cos * cos - 1) + way * (at.y - HALF) * 2 * sin * cos;
        ToDoubleFunction<Vector3f> along = at -> way * (at.y - HALF) * (2 * cos * cos - 1) - side(at) * 2 * sin * cos;
        turn(cut(face, at -> -reach - across.applyAsDouble(at)), above);
        List<Corner> rest = cut(face, at -> across.applyAsDouble(at) + reach);
        turn(cut(rest, at -> -along.applyAsDouble(at) - lap((float) across.applyAsDouble(at))), above);
        turn(cut(rest, at -> along.applyAsDouble(at) - length), above);
    }

    // The flat at the end of a sharp bend shows the last of the outer side once more, mirrored at its edge.
    private void flat(List<Corner> face, boolean above) {
        int way = above ? 1 : -1;
        List<Corner> piece = new ArrayList<>(cut(cut(face, at -> rise - way * (at.y - HALF)), at -> way * (at.y - HALF) - rise
                + length));
        Vector3f normal = new Vector3f(bend.outer()).mul(cos).add(0, way * sin, 0);
        piece.replaceAll(c -> {
            float far = rise - way * (c.at.y - HALF);
            return c.at(new Vector3f(c.at.x, HALF + way * (rise + far * cos), c.at.z).fma(-far * sin, bend.outer()), normal);
        });
        Collections.reverse(piece);
        turn(piece, above);
    }

    // The part of a face where this is not below zero. That may be the face itself.
    private static List<Corner> cut(List<Corner> face, ToDoubleFunction<Vector3f> inside) {
        int count = face.size();
        float[] in = new float[count];
        float least = 0, most = -1;
        for (int i = 0; i < count; i++) {
            in[i] = (float) inside.applyAsDouble(face.get(i).at);
            least = Math.min(least, in[i]);
            most = Math.max(most, in[i]);
        }
        if (least >= -NEAR) return face;
        if (most < -NEAR) return List.of();
        List<Corner> cut = new ArrayList<>(count + 1);
        for (int i = 0; i < count; i++) {
            Corner a = face.get(i);
            int next = (i + 1) % count;
            float from = in[i], to = in[next];
            if (from >= -NEAR) cut.add(a);
            if (from > NEAR && to < -NEAR || from < -NEAR && to > NEAR) cut.add(a.towards(face.get(next), from / (from - to)));
        }
        return cut;
    }

    // Turns it with its half of the limb and gives it away as quads.
    private void turn(List<Corner> face, boolean above) {
        if (face.size() < 3) return;
        Quaternionf turn = above ? bend.upper() : lower;
        for (int i = 1; i + 1 < face.size(); i += 2) for (int k = 0; k < 4; k++) {
            Corner c = face.get(k == 0 ? 0 : Math.min(i + k - 1, face.size() - 1));
            Vector3f at = new Vector3f(c.at);
            if (above) at.rotate(turn).add(bend.start());
            else at.sub(0, HALF, 0).rotate(turn).add(joint);
            out.corner(c, at, new Vector3f(c.normal).rotate(turn), above);
        }
    }
}
