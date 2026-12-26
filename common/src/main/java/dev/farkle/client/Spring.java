package dev.farkle.client;

/** A number that follows another one softly and never swings past it. */
final class Spring {
    private final float firm;
    private float at, speed, to;

    Spring(float firm) {
        this.firm = firm;
    }

    void step(float to, float seconds) {
        this.to = to;
        float off = at - to, push = speed + firm * off, left = (float) Math.exp(-firm * seconds);
        at = to + (off + push * seconds) * left;
        speed = (speed - push * firm * seconds) * left;
    }

    /** Where it will be after this time if nothing changes. */
    float after(float seconds) {
        float off = at - to;
        return to + (off + (speed + firm * off) * seconds) * (float) Math.exp(-firm * seconds);
    }
}
