package dev.farkle.client;

import dev.farkle.game.DieKind;
import dev.farkle.game.FarkleGame;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.MatchState;
import dev.farkle.game.TurnStep;
import dev.farkle.table.TableNet;
import net.minecraft.util.Util;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** A match may stop at any moment. What lies on the board then never just disappears. */
class EarlyEndTest {
    private static final List<DieKind> PLAIN = Collections.nCopies(6, DieKind.ORDINARY);

    private static FarkleSession underWay() {
        return underWay(Optional.of(new UUID(2, 2)));
    }

    private static FarkleSession underWay(Optional<UUID> guest) {
        var session = new FarkleSession(BlockPos.ZERO, 1);
        session.watch(new TableNet.Shown(new MatchState(MatchSettings.DEFAULT, PLAIN, List.of(300, 450),
                List.of(1, 2, 3, 4, 5, 6),
                1, 100, 7, 3, true, PLAIN, 0), new UUID(1, 1), guest, 0));
        return session;
    }

    private static int onBoard(FarkleSession session) {
        int count = 0;
        for (int i = 0; i < 6; i++) if (session.isVisible(i, Util.getMillis())) count++;
        return count;
    }

    /** Nobody is around and no hands take the dice. */
    @Test void diceNobodyTakesFadeAway() throws InterruptedException {
        var session = underWay();
        assertEquals(6, onBoard(session));
        session.unwatch(Optional.empty());
        session.tick();
        assertTrue(session.over());
        assertEquals(0, onBoard(session));
        assertEquals(6, session.fading.dice().size(), "they are still seen");
        assertTrue(session.fading.size(Util.getMillis()) > .5f);
        assertFalse(session.deserted(id -> false), "and the match is kept as long");
        Thread.sleep(400);
        assertEquals(0, session.fading.size(Util.getMillis()));
        assertTrue(session.deserted(id -> false));
    }

    /** The bot needs nobody to throw its dice, and the match may stop right then. */
    @Test void diceInTheAirLandFirst() throws InterruptedException {
        var session = underWay(Optional.empty());
        session.receive(new TableNet.Steps(BlockPos.ZERO, 4, List.of(new TurnStep(List.of(), 0, 0, false, true),
                new TurnStep(List.of(1, 1, 3, 4, 6, 6), 5, 0, false))));
        for (int i = 0; i < 400 && (session.game.current == FarkleGame.HOST || onBoard(session) == 0); i++) {
            Thread.sleep(20);
            session.tick();
        }
        assertEquals(6, onBoard(session), "thrown from its edge of the board");
        assertFalse(session.parkedCup(false), "it has no cup");
        session.unwatch(Optional.empty());
        session.tick();
        assertFalse(session.over());
        assertEquals(6, onBoard(session), "nothing fades in the air");
        for (int i = 0; i < 200 && !session.over(); i++) {
            Thread.sleep(50);
            session.tick();
        }
        assertTrue(session.over());
        assertEquals(0, onBoard(session));
        assertEquals(6, session.fading.dice().size(), "nobody takes them away");
    }

    @Test void aLostTurnGoesToTheOtherOne() {
        var session = underWay();
        session.receive(new TableNet.Steps(BlockPos.ZERO, 4, List.of(new TurnStep(List.of(), 0, 0, false, true),
                new TurnStep(List.of(1, 1, 3, 4, 6, 6), 5, 0, false))));
        for (int i = 0; i < 40; i++) session.tick();
        assertEquals(FarkleGame.RIVAL, session.game.current);
        assertEquals(0, session.game.turnScore);
        assertArrayEquals(new int[]{300, 450}, session.game.totals);
        assertEquals(0, onBoard(session), "the other one has not thrown yet");
    }
}
