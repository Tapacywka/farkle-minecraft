package dev.farkle.client;

import dev.farkle.game.DieKind;
import dev.farkle.game.PouchKind;
import dev.farkle.game.FarkleGame;
import dev.farkle.game.Stake;
import dev.farkle.table.Pouch;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

/** Something that somebody does at a table, from the moment they are asked to until they have nothing to do again. */
abstract class Scene {
    static final TableSide NEAR = new TableSide(Vec3.ZERO, new Quaternionf()),
            FAR = new TableSide(Vec3.ZERO, new Quaternionf().rotationY((float) Math.PI));
    /** Nothing happens for this long in the beginning and in the end. */
    static final int QUIET = 1000;
    final String name;

    Scene(String name) {
        this.name = name;
    }

    /** Tells how the one who does it sits, before anything else. */
    void sit(Sitting way) {
    }

    /** What the hands do at this moment, or null. Asked once for every frame, one after the other. */
    abstract Handwork at(long now);

    /** All is over by then. */
    abstract long end();

    /** Whether something is in this hand. */
    boolean holds(boolean left, long now) {
        return false;
    }

    static Scene nothing(int length) {
        return new Scene("idle") {
            @Override
            Handwork at(long now) {
                return null;
            }

            @Override
            long end() {
                return length;
            }
        };
    }

    /** Lays out a stake and gives it away or draws in both. */
    static Scene stakes(boolean wins) {
        return new Scene(wins ? "stakes won" : "stakes lost") {
            final Stakes stakes = new Stakes(List.of(Stake.of(16, DieKind.LUCKY), Stake.of(16, DieKind.PIE)), false, 7);

            @Override
            void sit(Sitting way) {
                stakes.sit(0, way);
            }

            @Override
            Handwork at(long now) {
                if (now / 16 == QUIET / 16) for (int i = 0; i < 2; i++) stakes.lay(i, new TableAudio(), i == 0 ? NEAR : FAR, now);
                if (now / 16 == 4500 / 16) stakes.take(wins ? 0 : 1, true, null, new TableAudio(), wins ? NEAR : FAR, now);
                return stakes.work(0, now);
            }

            @Override
            long end() {
                return 9500;
            }
        };
    }

    /** Opens a pouch, takes some of the dice, looks at one and puts it away again. */
    static Scene pouch(int dice, Pouch.End end) {
        return new Scene("pouch " + end) {
            final PouchSpread spread = new PouchSpread(PouchKind.PLAIN, Pouch.open(Collections.nCopies(dice, DieKind.LUCKY), 1), NEAR, true,
                    new TableAudio(), QUIET, QUIET);
            int step;
            long over = -1;

            @Override
            Handwork at(long now) {
                if (now < QUIET || spread.done(now)) {
                    if (now >= QUIET && over < 0) over = now;
                    return null;
                }
                if (!spread.busy(now)) switch (step++) {
                    case 0 -> spread.swap(dice - 1, now);
                    case 1 -> spread.lift(dice / 2, now);
                    case 2 -> spread.putBack(now);
                    case 3 -> spread.swap(0, now);
                    case 4 -> spread.close(end, now);
                    default -> step = 9;
                }
                return spread;
            }

            @Override
            long end() {
                return over < 0 ? 60_000 : over + 2500;
            }
        };
    }

    /** Tips the dice out of the cup into the hand and puts them away. */
    static Scene unload() {
        return new Scene("unload") {
            final CupUnload unload = new CupUnload(PouchKind.PLAIN, PackedDie.fresh(FarkleGame.ORDINARY), NEAR, true, new TableAudio(), QUIET);

            @Override
            Handwork at(long now) {
                return now < QUIET || unload.done(now) ? null : unload;
            }

            @Override
            long end() {
                return QUIET + 5500;
            }
        };
    }

    /** One to four dice are picked and carried to the row, the others swept into the cup and thrown. */
    static final class Turn extends Scene implements Handwork {
        private static final int FROM = QUIET + 500;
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
            super("turn " + seed + (hurried ? "h" : ""));
            pace = Tempo.time(hurried ? .72f : .95f);
            carrying = Tempo.time(hurried ? .85f : 1.3f);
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
            gather = new DiceGather(sweep, rest, false, hurried ? DiceGather.QUICK : DiceGather.CALM);
            start = gather.at(gather.duration);
        }

        private long touch(int i) {
            return FROM + i * Math.round(700 * pace);
        }

        @Override
        Handwork at(long now) {
            if (now < QUIET || cycleTime(now) >= CupThrow.DURATION) return null;
            if (touched < contact.length && now >= touch(touched)) {
                contact[touched] = now + hands.touch(dice[picked.get(touched)], .05f, pace, now);
                touched++;
            }
            if (carried || now < carry) return this;
            carried = true;
            var row = picked.stream().map(i -> dice[i]).sorted(Comparator.comparingDouble(p -> p.x)).toList();
            for (int i = 0; i < row.size(); i++) {
                if (i != 0 && i != row.size() - 1) continue;
                Vector3f from = row.get(i), to = new Vector3f((i - 2) * .17f - .25f, Board.DIE / 2, (float) Board.KEPT_ROW);
                hands.carry(from, to, true, i == 0, carrying, now);
            }
            return this;
        }

        @Override
        long end() {
            return start + 5000;
        }

        @Override
        boolean holds(boolean left, long now) {
            if (now >= start) return !left && cycleTime(now) < CupThrow.RELEASE - .07f;
            if (now >= sweep) {
                int ms = gather.elapsed(now);
                return left ? ms >= gather.contact(gather.first()) && ms <= gather.withdraw : ms >= gather.retreat;
            }
            if (now >= carry) {
                return now >= carry + QuietHands.TAKE * carrying && now <= sweep - QuietHands.LEAVE * carrying
                        && (left || picked.size() > 1);
            }
            for (int i = 0; i < touched; i++) {
                // It lies beside the die it draws towards its owner.
                float aside = hands.point(left, null, now).x - dice[picked.get(i)].x;
                if (now >= contact[i] && now <= contact[i] + QuietHands.DRAW * pace && Math.abs(aside) < .13f
                        && aside < 0 == left) return true;
            }
            return false;
        }

        private int time(long now) {
            return start > now ? Math.min(gather.elapsed(now), gather.duration - 1) : gather.elapsed(now);
        }

        @Override
        public void sit(Sitting way) {
            hands.sit(way);
        }

        @Override
        public Vector3f hand(boolean left, long now) {
            return hands.point(left, null, now);
        }

        @Override
        public float cycleTime(long now) {
            return CupCycle.outside((now - start) / 1000f, 0, 0);
        }

        @Override
        public DiceGather gathering(long now) {
            return gather.active(time(now)) ? gather : null;
        }

        @Override
        public boolean besideCup() {
            return true;
        }

        @Override
        public Matrix4f cup(long now) {
            if (gathering(now) != null) return gather.cup(time(now), true);
            float t = cycleTime(now);
            return t < 0 || t >= CupThrow.DURATION ? null : CupCycle.throwPose(t, true, true);
        }
    }
}
