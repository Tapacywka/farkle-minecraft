package dev.farkle.client;

import dev.farkle.game.FarkleGame;
import dev.farkle.game.PouchKind;
import dev.farkle.table.Sitter;
import net.minecraft.core.BlockPos;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TableSetupTest {
    private static final UUID GUEST = new UUID(1, 2), VIEWER = new UUID(3, 4);

    private static TableSetup afterMatch() {
        var setup = new TableSetup(BlockPos.ZERO, 1);
        setup.follow(List.of(new Sitter(GUEST, 0, FarkleGame.ORDINARY, PouchKind.PLAIN, Optional.empty())), VIEWER,
                id -> false, id -> true, 0, 0);
        return setup;
    }

    /** As long as their last match can be seen, the cup of everybody is the one they play with there. */
    @Test void nobodyHasTwoCups() {
        var setup = afterMatch();
        assertTrue(setup.cupStands(GUEST, 100), "ready for another match");
        setup.playing(Set.of(GUEST));
        assertFalse(setup.cupStands(GUEST, 100), "still in the last one");
        setup.playing(Set.of());
        assertTrue(setup.cupStands(GUEST, 100), "and now it is over");
        assertFalse(setup.cupStands(VIEWER, 100), "the viewer sees to their own");
    }

    @Test void theDiceStayInTheCup() {
        var setup = afterMatch();
        var played = PackedDie.fresh(FarkleGame.ORDINARY);
        played[0] = new PackedDie(played[0].kind(), new Quaternionf().rotationX(1));
        setup.keep(GUEST, played);
        assertSame(played, setup.cup(GUEST, FarkleGame.ORDINARY));
        setup.keep(GUEST, PackedDie.fresh(FarkleGame.ORDINARY));
        assertSame(played, setup.cup(GUEST, FarkleGame.ORDINARY), "only once");
        setup.keep(null, played);
    }
}
