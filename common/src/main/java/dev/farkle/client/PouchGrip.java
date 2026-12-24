package dev.farkle.client;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Inspection in camera coordinates. The hand, the die and the mouth follow one clock. */
record PouchGrip(Vector3f bag, Quaternionf tilt, Vector3f die, Quaternionf wrist,
                 Quaternionf spin, float lift) {
    static final int CYCLE = 1130;
    static final float SIZE = .151f;
    /** How much larger the pouch is than on the table, and how far its bottom is below its middle. */
    static final float LARGE = 1.3f, DEEP = .19f;

    /** How a pouch that is simply held is seen by its owner: from above and a little from the side. */
    static Quaternionf held(boolean left) {
        return new Quaternionf().rotationX(.42f).rotateY(left ? -.14f : .14f);
    }

    /** How far its mouth is open after this part of the way to the eyes. */
    static float loose(float rise) {
        return Ease.smooth(rise, .3f, .95f);
    }

    /** What is done with a pouch in the hand: it is taken up, one die after the other is drawn, it is put away. */
    static final class Clock {
        /** When the hand is inside for the first time. */
        private static final int FIRST = 255;
        private final long opened;
        private long changed, closing = -1;
        /** How far from the inside of the pouch the hand was then, and how long it takes to turn around. */
        private float from, turning;

        Clock(long now) {
            opened = now;
            changed = now - CYCLE / 2 + FIRST;
        }

        boolean busy(long now) {
            return now - changed < CYCLE;
        }

        /** The hand lets this die go and takes another one. */
        void draw(long now) {
            changed = now;
        }

        /** The hand has not got any die yet, or has let the last one go. */
        boolean emptyHanded(long now) {
            return (closing < 0 ? now : closing) - opened < FIRST || closing >= 0 && phase(now) <= 0;
        }

        /** The hand has the other one by now. */
        boolean drawn(long now) {
            return closing < 0 && phase(now) >= 0;
        }

        void close(long now) {
            if (closing >= 0) return;
            float phase = phase(now);
            turning = phase > 0 && phase < CYCLE / 2f ? 200 : 0;
            from = Math.min(CYCLE / 2f, Math.abs(phase));
            closing = now;
        }

        boolean closing() {
            return closing >= 0;
        }

        boolean done(long now) {
            return closing >= 0 && now - closing > from + turning + 410;
        }

        private float phase(long now) {
            return closing < 0 ? now - changed - CYCLE / 2f : Math.max(0, from - Ease.back(now - closing, turning));
        }

        /** 0 = where the player holds it otherwise, 1 = in front of the eyes. */
        float rise(long now) {
            return Ease.soft(now - opened, 0, 476) * (closing < 0 ? 1 : 1 - Ease.soft(now - closing - from - turning, -50, 390));
        }

        PouchGrip grip(long now, float yaw, float pitch) {
            return sample(now - opened, phase(now), yaw, pitch);
        }
    }

    static PouchGrip sample(long age, float phase, float yaw, float pitch) {
        // Phase zero is the hand inside the bag. Settle the grip before
        // lifting it vertically, then roll the wrist over to show the face.
        float t = Math.abs(phase);
        float lift = Ease.soft(t, 24, 302);
        float reach = Ease.soft(t, 168, CYCLE / 2f);
        float turn = Ease.soft(t, 225, 545);
        float breath = (float) Math.sin(age * .0026);
        float rock = (float) Math.sin(age * .0037);
        Vector3f bag = new Vector3f(-.229f + .028f * (1 - lift), -.144f + .006f * breath, .01f);
        var tilt = new Quaternionf().rotateX(.312f + .11f * (1 - lift)).rotateZ(-.07f + .017f * rock);
        var die = new Vector3f(0, -.049f + .373f * lift, 0).rotate(tilt).add(bag);
        die.lerp(new Vector3f(.138f, .105f - .006f * breath, .126f), reach);
        var wrist = new Quaternionf(tilt).rotateZ((float) Math.PI * .5f)
                .slerp(new Quaternionf().rotateZ(-.19f + .034f * rock).rotateX(.09f), turn);
        var spin = new Quaternionf().slerp(new Quaternionf().rotateX(pitch).rotateY(yaw), turn);
        return new PouchGrip(bag, tilt, die, wrist, spin, lift);
    }

    Vector3f fist() {
        // Rest the die against the flat end of the vanilla arm. Approach the
        // bag from above until the die clears the rim.
        var axis = new Vector3f(.7f, -.62f, .8f).sub(die).normalize();
        var local = new Quaternionf(wrist).mul(spin).transformInverse(new Vector3f(axis));
        float distance = DieHull.extent(local.x, local.y, local.z) * SIZE / Board.DIE;
        var contact = new Vector3f(die).fma(distance - .009f, axis);
        var above = new Vector3f(.07f, .216f, .04f).rotate(tilt).add(bag);
        return above.lerp(contact, Ease.soft(lift, .39f, 1));
    }
}
