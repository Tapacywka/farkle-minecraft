package dev.farkle.client;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/** What another person does with their hands at a table. Everything is in their own table space. */
interface Handwork {
    /** Tells how the one whose hands these are sits. Nothing is asked before that is known. */
    default void sit(Sitting way) {
    }

    /** Where a hand is as long as it does not deal with the cup. */
    Vector3f hand(boolean left, long now);

    /** Seconds since the start of a throw, below 0 before it and without one. */
    default float cycleTime(long now) {
        return -1;
    }

    /** The cup in the hand, or null when it stands on the board. */
    default Matrix4f cup(long now) {
        return null;
    }

    /** Whether these hands reach past the cup while it stands on the board, so that the arm has to go around it. */
    default boolean besideCup() {
        return false;
    }

    /** The dice on their way into the cup, or null. */
    default DiceGather gathering(long now) {
        return null;
    }

    /** How far they have got up from the seat to see and reach further, 0..1. */
    default float rise(long now) {
        return 0;
    }

    /** The place on the board they look at, or null when they look up. */
    default Vector3f gaze(long now) {
        return null;
    }
}
