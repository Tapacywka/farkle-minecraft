package dev.farkle.client;

import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Counts how often joints turn back. A few times is a movement, many times within half a second is a trembling. */
final class Tremble {
    private static final float WINDOW = .5f, SEEN = .02f * Sitting.UNIT;
    static final int MOST = 5;

    private static final class Joint {
        Vector3f last, way;
        final Deque<Float> turns = new ArrayDeque<>();
    }

    private final List<Joint> joints = new ArrayList<>();
    /** The most turns of one joint within half a second, and the moment of that. */
    int most;
    float when;

    /** @param seconds the time of this frame */
    void see(float seconds, Vector3f... points) {
        while (joints.size() < points.length) joints.add(new Joint());
        for (int i = 0; i < points.length; i++) {
            Joint joint = joints.get(i);
            if (joint.last != null) {
                Vector3f way = new Vector3f(points[i]).sub(joint.last);
                if (way.length() > 1e-5f) {
                    if (joint.way != null && joint.way.dot(way) < 0 && way.length() > SEEN) joint.turns.add(seconds);
                    joint.way = way;
                }
            }
            joint.last = new Vector3f(points[i]);
            while (!joint.turns.isEmpty() && joint.turns.peek() < seconds - WINDOW) joint.turns.poll();
            if (joint.turns.size() > most) {
                most = joint.turns.size();
                when = seconds;
            }
        }
    }
}
