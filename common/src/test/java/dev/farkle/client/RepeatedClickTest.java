package dev.farkle.client;

import dev.farkle.game.DieKind;
import dev.farkle.game.FarkleGame;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.MatchState;
import dev.farkle.game.PouchKind;
import dev.farkle.table.TableNet;
import net.minecraft.util.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/** With a slow connection a table is easily clicked several times before its screen appears; each click is answered. */
class RepeatedClickTest {
    private static final List<DieKind> COLLECTION = Collections.nCopies(8, DieKind.LUCKY);
    private final List<CustomPacketPayload> sent = new ArrayList<>();
    private Consumer<CustomPacketPayload> before;

    @BeforeEach void listen() {
        before = TableNet.toServer;
        TableNet.toServer = sent::add;
    }

    @AfterEach void restore() {
        TableNet.toServer = before;
    }

    private static TableNet.State answer(TableNet.Rival.Phase phase) {
        return new TableNet.State(BlockPos.ZERO, true, Optional.empty(),
                Optional.of(new TableNet.Rival(phase, "Host", Optional.empty(), 4000, 0)));
    }

    @Test void theSecondAnswerDoesNotDisturbTheScreen() {
        var session = new FarkleSession(BlockPos.ZERO, 1);
        assertTrue(session.open(answer(TableNet.Rival.Phase.INVITED)), "the first answer opens the screen");
        session.show();
        var choice = session.selection = new PouchSelection(session, PouchKind.PLAIN, COLLECTION, null);
        sent.clear();

        assertFalse(session.open(answer(TableNet.Rival.Phase.INVITED)), "it is open already");
        assertSame(choice, session.selection, "the pouch stays open");
        assertEquals(List.of(), sent, "and the others are not told otherwise");
    }

    @Test void newsInTheSecondAnswerIsShown() {
        var session = new FarkleSession(BlockPos.ZERO, 1);
        session.open(answer(TableNet.Rival.Phase.INVITED));
        session.show();
        assertFalse(session.open(new TableNet.State(BlockPos.ZERO, true, Optional.empty(), Optional.empty())));
        assertFalse(session.hasNotice(), "the host has left meanwhile");
    }

    /** All six dice are thrown once more, but first the hands are rubbed: nothing else is accepted until the cup is taken. */
    @Test void rubbingTheHandsIsNoTimeToDecide() {
        var session = new FarkleSession(BlockPos.ZERO, 1);
        List<DieKind> plain = Collections.nCopies(6, DieKind.ORDINARY);
        session.open(new TableNet.State(BlockPos.ZERO, true, Optional.of(new MatchState(MatchSettings.DEFAULT, plain,
                List.of(0, 0), List.of(1, 1, 1, 5, 5, 5), 0, 0, 7, 3, false, plain, FarkleGame.HOST)), Optional.empty()));
        session.showAt(Util.getMillis());
        session.game.select(63);
        for (int i = 0; i < 60 && !session.canRoll(); i++) session.tick();
        sent.clear();
        session.throwRest();
        assertFalse(session.isThrowing(), "the hands are rubbed first");
        for (int i = 0; i < 60 && !session.isThrowing(); i++) {
            assertFalse(session.canRoll() || session.canBank() || session.choosing(), "after " + i + " ticks");
            session.throwRest();
            session.bank();
            session.tick();
        }
        assertTrue(session.isThrowing());
        assertEquals(1, sent.size(), "the server is asked once");
    }
}
