package dev.farkle.game;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** The pouches one can own. The cup that stands beside a pouch is of the same make. */
public enum PouchKind {
    PLAIN, FOREST, OCEAN, NETHER, END;

    /** Both sides of a match play with the ordinary cup. */
    public static final List<PouchKind> BOTH_PLAIN = Collections.nCopies(2, PLAIN);

    public String id() {
        return this == PLAIN ? "dice_pouch" : part("pouch");
    }

    /** @param name what this is called with the ordinary pouch: its cup or one of its shapes */
    public String part(String name) {
        return this == PLAIN ? name : name().toLowerCase(Locale.ROOT) + "_" + name;
    }
}
