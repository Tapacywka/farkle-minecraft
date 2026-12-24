package dev.farkle.client;

/**
 * The time two people have to decide and to come back to the table, counted from the moment the dice are seen.
 */
final class DecisionClock {
    /** The decision that is awaited from a person, since when, and the last one the server was told is overdue. */
    private int awaited = -1, overdue = -1;
    private long since;
    /** Since when the opponent is not at the table, or -1. */
    private long awayFrom = -1;

    void reset() {
        awaited = overdue = -1;
        awayFrom = -1;
    }

    void await(int move, long now) {
        if (awaited == move) return;
        awaited = move;
        since = now;
    }

    /** The next decision begins with all the time. */
    void stop() {
        awaited = -1;
    }

    boolean awaits(int move) {
        return awaited == move;
    }

    /** Milliseconds left to decide. */
    long left(long now) {
        int most = FarkleClient.rules.decision();
        return most == 0 ? Long.MAX_VALUE : Math.max(0, since + 1000L * most - now);
    }

    /** Whether the time for this decision has run out just now. That is so only once. */
    boolean runsOut(int move, long now) {
        if (left(now) > 0 || overdue == move) return false;
        overdue = move;
        return true;
    }

    boolean overdue(int move) {
        return overdue == move;
    }

    void opponent(boolean here, long now) {
        if (here) awayFrom = -1;
        else if (awayFrom < 0) awayFrom = now;
    }

    boolean away() {
        return awayFrom >= 0;
    }

    /** Milliseconds the opponent has left to come back. */
    long awayLeft(long now) {
        return Math.max(0, awayFrom + 1000L * FarkleClient.rules.away() - now);
    }
}
