package dev.farkle.client;

import dev.farkle.game.DieKind;
import dev.farkle.game.FarkleGame;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.MatchState;
import dev.farkle.game.TurnStep;
import dev.farkle.table.TableNet;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Nobody is around in these matches, as after both have left the game: dice and cups must not move by themselves. */
class AbsentPlayerTest {
    private static final List<DieKind> PLAIN = Collections.nCopies(6, DieKind.ORDINARY);

    private static FarkleSession watched() {
        var session = new FarkleSession(new BlockPos(0, 0, 0), 1);
        session.watch(new TableNet.Shown(new MatchState(MatchSettings.DEFAULT, PLAIN, List.of(0, 0), List.of(1, 2, 3, 4, 5, 6),
                0, 0, 0, 0, true, PLAIN, 0), new UUID(1, 1), Optional.of(new UUID(2, 2)), 0));
        return session;
    }

    private static void tick(FarkleSession session, int times) {
        for (int i = 0; i < times; i++) session.tick();
    }

    private static TurnStep thrown(int... faces) {
        return new TurnStep(Arrays.stream(faces).boxed().toList(), 5, 0, false);
    }

    private static int onBoard(FarkleSession session) {
        int count = 0;
        for (int i = 0; i < 6; i++) if (session.isVisible(i, System.nanoTime() / 1_000_000)) count++;
        return count;
    }

    @Test void theOpeningThrowWaitsForItsPlayer() {
        var session = watched();
        session.receive(new TableNet.Steps(BlockPos.ZERO, 1, List.of(thrown(1, 2, 3, 4, 5, 6))));
        tick(session, 200);
        assertEquals(FarkleGame.Phase.START, session.game.phase);
        assertFalse(session.isThrowing());
        assertEquals(0, onBoard(session));
        assertEquals(6, session.parkedLoad(false).length, "the dice are still in the cup");
        assertNull(session.cup(0), "which stands where it stood");
    }

    /** Once the match has gone on without them there is nothing to wait for, but still nothing flies about. */
    @Test void whatHappenedSinceIsSimplyThere() {
        var session = watched();
        session.receive(new TableNet.Steps(BlockPos.ZERO, 1, List.of(thrown(1, 1, 3, 4, 6, 6))));
        tick(session, 30);
        session.receive(new TableNet.Steps(BlockPos.ZERO, 2,
                List.of(new TurnStep(List.of(), 0, 0b11, false), thrown(1, 1, 2, 3, 4, 6), thrown(1, 5, 2, 2, 3, 4))));
        for (int i = 0; i < 300 && session.game.phase != FarkleGame.Phase.FARKLE; i++) {
            session.tick();
            assertFalse(session.isThrowing(), "no throw is played");
            assertNull(session.cup(0));
        }
        assertEquals(FarkleGame.Phase.FARKLE, session.game.phase, "the second throw brought nothing");
        assertEquals(6, onBoard(session));
        tick(session, 100);
        assertEquals(FarkleGame.RIVAL, session.game.current, "so it is the other one's turn");
        assertEquals(FarkleGame.Phase.START, session.game.phase, "who is not here either");
        assertEquals(0, onBoard(session));
        assertEquals(6, session.parkedLoad(true).length);
    }
}
