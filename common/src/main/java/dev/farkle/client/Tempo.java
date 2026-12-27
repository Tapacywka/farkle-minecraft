package dev.farkle.client;

/** How fast other people move at a table: how they sit down, wait, handle everything, throw and get up again. */
final class Tempo {
    /** 1 is the pace all of their movements were made for. */
    static final float SPEED = 1.15f;

    private Tempo() {
    }

    /** What takes so long at the pace it was made for. */
    static float time(float made) {
        return made / SPEED;
    }

    static int ms(float made) {
        return Math.round(made / SPEED);
    }

    /** How far the time of these people has gone on. */
    static long now(long now) {
        return Math.round(now * (double) SPEED);
    }
}
