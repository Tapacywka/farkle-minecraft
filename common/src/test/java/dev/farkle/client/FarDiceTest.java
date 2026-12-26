package dev.farkle.client;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Whoever sits across the table really touches the dice and the cup they move, wherever the throw has left them. */
class FarDiceTest {
    private static final float UNIT = PlayerReach.SCALE / 16;
    private static final int FRAME = 16;

    @Test void handsHoldWhatTheyMove() {
        List<Sitting> ways = Stream.concat(Sitting.STOOL.stream(), Sitting.GROUND.stream()).toList();
        for (int way = 0; way < ways.size(); way++) {
            for (boolean hurried : new boolean[]{false, true}) {
                Sitting sitting = ways.get(way);
                List<String> missed = IntStream.range(0, 40).parallel()
                        .mapToObj(seed -> play(new Scene.Turn(seed, hurried), sitting)).filter(s -> !s.isEmpty()).toList();
                assertTrue(missed.isEmpty(), "sitting " + way + (hurried ? ", hurried: " : ": ") + missed);
            }
        }
    }

    private static String play(Scene.Turn turn, Sitting way) {
        var seated = new Seated(way, UNIT, 1);
        for (long now = 0; now < turn.end(); now += FRAME) {
            Posture body = seated.at(turn.at(now), FRAME / 1000f, now);
            for (int side = -1; side <= 1; side += 2) {
                Vector3f hand = side < 0 ? body.left() : body.right();
                // The arms of slim people begin further inside.
                float gap = Math.max(body.arm(side, 6).end().distance(hand), body.arm(side, 5.5f).end().distance(hand));
                // Less than a pixel is not to be seen.
                if (gap > .9f * UNIT && turn.holds(side < 0, now)) {
                    return String.format("%s misses by %.3f at %d of %d/%d/%d", turn.name, gap, now, turn.carry, turn.sweep,
                            turn.start);
                }
            }
        }
        return "";
    }
}
