package dev.farkle.table;

import dev.farkle.game.DieKind;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PouchTest {
    private static final Pouch OPEN = Pouch.open(Collections.nCopies(8, DieKind.LUCKY), 5);

    @Test void dieTakesTheFirstFreePlaceAndGoesBack() {
        Pouch two = OPEN.swap(3).swap(7);
        assertEquals(List.of(3, 7, -1, -1, -1, -1), two.row());
        Pouch one = two.swap(3);
        assertEquals(List.of(-1, 7, -1, -1, -1, -1), one.row());
        assertEquals(List.of(2, 7, -1, -1, -1, -1), one.swap(2).row());
        assertEquals(DieKind.ORDINARY, one.kind(0));
        assertEquals(List.of(DieKind.ORDINARY, DieKind.LUCKY), one.kit().subList(0, 2));
        assertEquals(1, one.face(0));
        assertEquals(2, one.face(1));
    }

    @Test void nothingImpossibleHappens() {
        Pouch full = OPEN;
        for (int i = 0; i < 6; i++) full = full.swap(i);
        assertSame(full, full.swap(6), "the row is full");
        assertSame(OPEN, OPEN.swap(8));
        assertSame(OPEN, OPEN.swap(-1));
        assertSame(OPEN, OPEN.lift(14));
        assertSame(OPEN, OPEN.turn(1, 1), "no die in the hand");
        assertSame(OPEN, OPEN.putBack());
        Pouch held = OPEN.lift(13);
        assertSame(held, held.swap(1));
        assertSame(held, held.lift(2));
        assertSame(held, held.turn(Float.NaN, 0));
        assertEquals(.5f, held.turn(.5f, 2).yaw());
        Pouch closed = held.close(Pouch.End.STOW);
        assertEquals(-1, closed.held());
        assertSame(closed, closed.swap(1));
        assertSame(closed, closed.close(Pouch.End.CANCEL));
    }
}
