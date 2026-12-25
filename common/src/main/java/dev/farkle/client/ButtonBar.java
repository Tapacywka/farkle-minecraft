package dev.farkle.client;

import java.util.Arrays;

/**
 * Buttons beside each other, each as wide as its words need: all of them have the same margins on both sides, and the same
 * gap between what a button does and its key.
 */
record ButtonBar(int[] starts, int[] widths, int gap) {
    static final ButtonBar NONE = new ButtonBar(new int[0], new int[0], 0);
    /** How far apart buttons usually are. */
    private static final int APART = 4;

    /** @param words how wide the words of every button are together with their key */
    static ButtonBar of(int left, int width, int... words) {
        int n = words.length, room = width - Arrays.stream(words).sum();
        int apart = APART, gap = 0, margin = 0, least = Integer.MAX_VALUE;
        // Whole pixels only: the space between the buttons gives way, so that nothing is left over inside of them.
        for (int a = APART - 1; a <= APART + 2; a++) {
            for (int k = 4; k <= 16; k++) {
                int rest = room - (n - 1) * a - n * k, m = Math.floorDiv(rest, 2 * n);
                int cost = Math.abs(m - k) + 2 * Math.abs(a - APART) + 100 * (rest - 2 * n * m);
                if (cost >= least) continue;
                least = cost;
                apart = a;
                gap = k;
                margin = m;
            }
        }
        int[] starts = new int[n], widths = new int[n];
        for (int i = 0, x = left; i < n; x += widths[i++] + apart) {
            starts[i] = x;
            widths[i] = words[i] + gap + 2 * margin;
        }
        return new ButtonBar(starts, widths, gap);
    }

    /** The button at this place, or -1. */
    int at(double x, double y, int top) {
        for (int i = 0; i < starts.length; i++) if (Hud.inside(x, y, starts[i], top, widths[i])) return i;
        return -1;
    }
}
