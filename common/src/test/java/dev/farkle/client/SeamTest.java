package dev.farkle.client;

import dev.farkle.game.DieKind;
import dev.farkle.game.FarkleGame;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.MatchState;
import dev.farkle.game.PouchKind;
import dev.farkle.game.Stake;
import dev.farkle.game.TurnStep;
import dev.farkle.table.Pouch;
import dev.farkle.table.TableNet;
import net.minecraft.util.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.TimeSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/** What the viewer sees of a match runs from one movement into the next: nothing jumps, appears or disappears in view. */
class SeamTest {
    private static final int FRAME = 5;
    private static final List<DieKind> COLLECTION = List.of(DieKind.LUCKY, DieKind.EVEN, DieKind.PIE, DieKind.ODD);
    private TimeSource.NanoTimeSource clock;
    private Consumer<CustomPacketPayload> server;
    private long time = 1_000_000;
    private FarkleSession session;
    private String doing;
    private final Map<String, Vector3f> before = new HashMap<>();

    // Sets the clock of the game, which is open only in some versions, and gives back the one before.
    private static TimeSource.NanoTimeSource tell(TimeSource.NanoTimeSource next) throws ReflectiveOperationException {
        Field clock = Util.class.getDeclaredField("timeSource");
        clock.setAccessible(true);
        var before = (TimeSource.NanoTimeSource) clock.get(null);
        clock.set(null, next);
        return before;
    }

    @BeforeEach void sitDown() throws ReflectiveOperationException {
        clock = tell(() -> time * 1_000_000);
        server = TableNet.toServer;
        TableNet.toServer = message -> { };
        session = new FarkleSession(BlockPos.ZERO, 1);
        session.showAt(time);
    }

    @AfterEach void getUp() throws ReflectiveOperationException {
        tell(clock);
        TableNet.toServer = server;
    }

    /** @param most blocks a second */
    private void follow(String what, Vector3f at, float most) {
        Vector3f last = before.put(what, at);
        if (last == null) return;
        float speed = at.distance(last) * 1000 / FRAME;
        assertTrue(speed < most, doing + ": " + what + " jumps from " + last + " to " + at + " at " + (time - 1_000_000));
    }

    private void frame() {
        TableSide side = session.ownSide();
        TableCamera.View view = session.view(new TableCamera.View(side.at(new Vector3f(.2f, .8f, 1.9f)), 180, 25));
        long now = session.frameTime();
        follow("the eye", side.from(view.pos()), 5);
        follow("the view", new Vector3f(0, view.pitch() / 40, 0), 5);
        for (boolean left : new boolean[]{true, false}) {
            String name = left ? "the left " : "the right ";
            Matrix4f arm = session.ownArm(left, now);
            float x = (left ? 6 : -6) / 16f;
            if (arm != null) {
                Vector3f fist = arm.transformPosition(new Vector3f(x, .75f, 0));
                assertTrue(before.containsKey(name + "fist") || fist.z > 1, doing + ": " + name + "arm appears at " + fist);
                follow(name + "fist", fist, 8);
                follow(name + "sleeve", arm.transformPosition(new Vector3f(x, 0, 0)), 10);
            } else {
                Vector3f last = before.remove(name + "fist");
                before.remove(name + "sleeve");
                assertTrue(last == null || last.z > .85f, doing + ": " + name + "arm is gone from " + last);
            }
        }
        Matrix4f cup = session.configuring ? null : session.cup(now);
        if (cup == null || session.game.current != FarkleGame.HOST) before.remove("the cup");
        else follow("the cup", cup.transformPosition(new Vector3f(CupThrow.HALF)), 9);
        for (int i = 0; i < 6; i++) {
            String name = "die " + i;
            if (session.configuring || !session.isVisible(i, now)) {
                before.remove(name);
                continue;
            }
            session.dice[i].spot.r = 10;
            Vec3 at = session.position(i, now);
            boolean thrown = !before.containsKey(name) && !session.isThrowing();
            assertFalse(thrown && session.size(i, now) > .2f, doing + ": " + name + " turns up at " + at);
            follow(name, side.from(at), 12);
        }
    }

    private void run(String what, int milliseconds, BooleanSupplier until) {
        doing = what;
        for (long end = time + milliseconds; time < end && !until.getAsBoolean();) {
            time += FRAME;
            frame();
            if (time % 50 == 0) session.tick();
        }
    }

    private void wait(String what, int milliseconds) {
        run(what, milliseconds, () -> false);
    }

    private void server(int move, TurnStep... steps) {
        session.receive(new TableNet.Steps(BlockPos.ZERO, move, List.of(steps)));
    }

    private static TurnStep thrown(int seed, int... faces) {
        return new TurnStep(Arrays.stream(faces).boxed().toList(), seed, 0, false);
    }

    private boolean chosen() {
        return session.selection.done(session.frameTime());
    }

    @Test void fromThePouchToTheNextTurn() {
        wait("sits down", 800);
        session.selection = new PouchSelection(session, PouchKind.PLAIN, COLLECTION, null);
        wait("opens the pouch", 4200);
        session.selection.spread.swap(1, session.frameTime());
        wait("takes a die", 2300);
        session.selection.spread.lift(2, session.frameTime());
        wait("lifts one", 1500);
        session.selection.spread.putBack(session.frameTime());
        wait("puts it back", 1600);
        session.selection.spread.close(Pouch.End.THROW, session.frameTime());
        run("ties the pouch", 9000, this::chosen);

        session.beginKit(MatchSettings.DEFAULT, session.selection.pouch());
        server(1, thrown(5, 1, 5, 3, 4, 6, 2));
        run("throws", 16000, session::choosing);
        assertTrue(session.choosing());
        session.toggle(0);
        wait("picks one", 900);
        session.throwRest();
        server(2, thrown(6, 1, 1, 3, 4, 5, 2));
        run("throws the rest", 16000, session::choosing);
        assertTrue(session.choosing());
        session.toggle(1);
        wait("picks another", 300);
        session.bank();
        server(3, thrown(8, 1, 2, 3, 4, 6, 6), new TurnStep(List.of(), 0, 1, false), thrown(9, 1, 5, 3, 4, 6, 6),
                new TurnStep(List.of(), 0, 2, true), thrown(10, 2, 2, 3, 4, 6, 6));
        run("watches the bot", 40000, () -> session.game.current == FarkleGame.HOST && session.isThrowing());
        assertTrue(session.isThrowing());
        run("throws nothing of worth", 20000, () -> session.game.current == FarkleGame.RIVAL);
        wait("takes the dice back", 3500);
        assertEquals(FarkleGame.RIVAL, session.game.current);
    }

    @Test void whateverIsBrokenOff() {
        for (int after : new int[]{200, 900, 1700, 2900, 4600}) {
            wait("sits", 600);
            session.selection = new PouchSelection(session, PouchKind.PLAIN, COLLECTION, null);
            wait("opens the pouch", after);
            session.selection.spread.close(Pouch.End.CANCEL, session.frameTime());
            run("drops it after " + after, 9000, this::chosen);
            session.selection = null;
        }
        session.newGame(MatchSettings.DEFAULT);
        server(1, thrown(5, 1, 5, 3, 4, 6, 2));
        run("throws", 16000, session::choosing);
        session.toggle(0);
        wait("picks one", 250);
        assertTrue(session.giveUp());
        wait("gives up", 5000);
        assertTrue(session.over());
    }

    /** The viewer lays out what they play for, wins and draws everything in. */
    @Test void aMatchForStakes() {
        wait("sits down", 800);
        var plain = Collections.nCopies(6, DieKind.ORDINARY);
        var stakes = List.of(Stake.of(16, DieKind.LUCKY), Stake.of(16, DieKind.PIE));
        var state = new MatchState(MatchSettings.DEFAULT, plain, List.of(3950, 0), List.of(1, 1, 1, 1, 1, 1), 0, 0, 0, 0, true, plain, 0,
                stakes, List.of(PouchKind.FOREST, PouchKind.END));
        session.restore(new TableNet.State(BlockPos.ZERO, false, Optional.of(state), Optional.of(new TableNet.Rival(
                TableNet.Rival.Phase.PLAYING, "somebody", Optional.of(new UUID(1, 2)), 0, 0))));
        before.clear(); // the table turns towards the seat
        server(1, thrown(5, 1, 5, 3, 4, 6, 2));
        run("lays the stake out", 6000, () -> session.isThrowing());
        assertTrue(session.stakes.laid(time), "nobody throws before");
        run("throws", 16000, session::choosing);
        assertTrue(session.choosing());
        session.toggle(0);
        wait("picks one", 900);
        session.bank();
        server(2);
        run("puts the dice away", 9000, session::over);
        assertFalse(session.settled(), "the stakes are still there");
        run("draws everything in", 9000, session::settled);
        assertTrue(session.settled());
        wait("sits", 1500);
    }

    /** The pouch in the hand can be put away at any moment. */
    @Test void aHeldPouchTurnsAround() {
        for (int shut = 50; shut < 3000; shut += 130) {
            var held = new PouchGrip.Clock(0);
            before.clear();
            doing = "shut after " + shut;
            boolean drawn = false;
            for (time = 0; !held.done(time); time += FRAME) {
                if (!drawn && time >= 1300) held.draw(time);
                drawn |= time >= 1300;
                if (time >= shut) held.close(time);
                var grip = held.grip(time, .4f, .3f);
                follow("the pouch", new Vector3f(grip.bag()).add(0, held.rise(time), 0), 6);
                follow("the fist", grip.fist(), 6);
                if (!held.emptyHanded(time)) follow("the die", new Vector3f(grip.die()), 6);
            }
        }
    }
}
