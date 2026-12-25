package dev.farkle.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ButtonBarTest {
    /** Whatever the words are, the row is filled, and the same room is left in all of its buttons. */
    @Test void allMarginsAreTheSame() {
        for (int longer = 0; longer < 40; longer++) {
            int[] words = {40, 55, 65 + longer, 45};
            var bar = ButtonBar.of(2, 336, words);
            int margins = bar.widths()[0] - words[0] - bar.gap(), apart = bar.starts()[1] - bar.starts()[0] - bar.widths()[0];
            assertEquals(0, margins % 2, "the same on both sides");
            assertTrue(margins >= 6 && Math.abs(margins / 2 - bar.gap()) <= 2, "margins " + margins + " gap " + bar.gap());
            for (int i = 1; i < 4; i++) {
                assertEquals(margins, bar.widths()[i] - words[i] - bar.gap());
                assertEquals(apart, bar.starts()[i] - bar.starts()[i - 1] - bar.widths()[i - 1]);
            }
            assertEquals(338, bar.starts()[3] + bar.widths()[3], "up to the right edge");
        }
    }
}
