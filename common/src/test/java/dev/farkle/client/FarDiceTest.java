package dev.farkle.client;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/** Whoever sits across the table really touches the dice and the cup they move, wherever the throw has left them. */
class FarDiceTest {
    private static final float UNIT = PlayerReach.SCALE / 16;
    private static final int FRAME = 16;

    @Test void handsHoldWhatTheyMove() {
        for (boolean grounded : new boolean[]{false, true}) {
            for (boolean hurried : new boolean[]{false, true}) {
                String who = (grounded ? "on the floor" : "on a stool") + (hurried ? ", hurried" : "");
                List<String> missed = IntStream.range(0, 60).parallel()
                        .mapToObj(seed -> new Turn(seed, hurried).play(grounded)).filter(s -> !s.isEmpty()).toList();
                assertTrue(missed.isEmpty(), who + ": " + missed);
            }
        }
    }

    /** One to four dice are picked and carried to the row, the others swept into the cup and thrown. */
    private static final class Turn implements Handwork {
        final int seed;
        final float pace, carrying;
        final Vector3f[] dice = new Vector3f[6];
        final List<Integer> picked = new ArrayList<>();
        final QuietHands hands = new QuietHands();
        final long[] contact;
        final long carry, sweep, start;
        final DiceGather gather;
        int touched;
        boolean carried;

        Turn(int seed, boolean hurried) {
            this.seed = seed;
            pace = hurried ? .62f : 1;
            carrying = hurried ? .72f : 1;
            var motion = new DiceMotion(new Random(seed), 63, true, List.of());
            for (int i = 0; i < 6; i++) dice[i] = motion.tracks[i].position(motion.duration).setComponent(1, Board.DIE / 2);
            var rng = new Random(seed * 31L + 7);
            var order = new ArrayList<>(IntStream.range(0, 6).boxed().toList());
            Collections.shuffle(order, rng);
            picked.addAll(order.subList(0, 1 + rng.nextInt(4)));
            contact = new long[picked.size()];
            carry = touch(picked.size() - 1) + Math.round(1500 * pace);
            sweep = carry + Math.round((QuietHands.TAKE + QuietHands.CARRY + QuietHands.LEAVE) * carrying);
            Vector3f[] rest = dice.clone();
            for (int die : picked) rest[die] = null;
            gather = new DiceGather(sweep, rest, false, hurried ? 1.2f : DiceGather.CALM);
            start = gather.at(gather.duration);
        }

        private long touch(int i) {
            return 500 + i * Math.round(700 * pace);
        }

        // What happens at this moment, once.
        private void act(long now) {
            if (touched < contact.length && now >= touch(touched)) {
                contact[touched] = now + hands.touch(dice[picked.get(touched)], .05f, pace, now);
                touched++;
            }
            if (carried || now < carry) return;
            carried = true;
            var row = picked.stream().map(i -> dice[i]).sorted(Comparator.comparingDouble(p -> p.x)).toList();
            for (int i = 0; i < row.size(); i++) {
                if (i != 0 && i != row.size() - 1) continue;
                Vector3f from = row.get(i), to = new Vector3f((i - 2) * .17f - .25f, Board.DIE / 2, (float) Board.KEPT_ROW);
                hands.carry(from, to, true, row.size() == 1 ? from.x < 0 : i == 0, carrying, now);
            }
        }

        private boolean holds(boolean left, long now) {
            if (now >= start) return !left && cycleTime(now) < CupThrow.RELEASE - .07f;
            if (now >= sweep) {
                int ms = gather.elapsed(now);
                return left ? ms >= gather.contact(gather.first()) && ms <= gather.withdraw : ms >= gather.retreat;
            }
            if (now >= carry) {
                return now >= carry + QuietHands.TAKE * carrying && now <= sweep - QuietHands.LEAVE * carrying
                        && (picked.size() > 1 || dice[picked.getFirst()].x < 0 == left);
            }
            for (int i = 0; i < touched; i++) {
                // It lies beside the die it draws towards its owner.
                float aside = hands.point(left, null, now).x - dice[picked.get(i)].x;
                if (now >= contact[i] && now <= contact[i] + QuietHands.DRAW * pace && Math.abs(aside) < .13f
                        && aside < 0 == left) return true;
            }
            return false;
        }

        String play(boolean grounded) {
            var poise = new Poise();
            for (long now = 0; now < start + 2600; now += FRAME) {
                act(now);
                var later = PlayerReach.aim(this, grounded, 1, now + Poise.LEAD);
                poise.step(PlayerReach.aim(this, grounded, 1, now), PlayerReach.aim(this, grounded, 1, now + Poise.GLANCE),
                        later, PlayerReach.back(later, grounded, UNIT).turn(), FRAME / 1000f);
                var body = new Torso(PlayerReach.waist(grounded, UNIT, poise.rise()), poise.turn(), UNIT);
                for (int side = -1; side <= 1; side += 2) {
                    Vector3f hand = side < 0 ? poise.left() : poise.right();
                    // The arms of slim people begin further inside.
                    float gap = Math.max(body.shoulder(side, 6, hand).distance(hand),
                            body.shoulder(side, 5.5f, hand).distance(hand)) - Torso.ARM * UNIT;
                    if (gap > .005f && holds(side < 0, now)) {
                        return String.format("throw %d misses by %.3f at %d of %d/%d/%d", seed, gap, now, carry, sweep, start);
                    }
                }
            }
            return "";
        }

        private int time(long now) {
            return start > now ? Math.min(gather.elapsed(now), gather.duration - 1) : gather.elapsed(now);
        }

        @Override public Vector3f hand(boolean left, long now) {
            return hands.point(left, null, now);
        }

        @Override public float cycleTime(long now) {
            return (now - start) / 1000f;
        }

        @Override public DiceGather gathering(long now) {
            return gather.active(time(now)) ? gather : null;
        }

        @Override public Matrix4f cup(long now) {
            if (gathering(now) != null) return gather.cup(time(now), true);
            float t = cycleTime(now);
            return t < 0 || t >= CupThrow.DURATION ? null : CupCycle.throwPose(t, true, true);
        }
    }
}
