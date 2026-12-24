package dev.farkle.client;

import dev.farkle.game.DieKind;
import dev.farkle.table.Pouch;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.function.LongConsumer;

import static org.junit.jupiter.api.Assertions.*;

/** Other people move calmly: no blows, no jerks, and yet their hands are where the dice are. */
class PoiseTest {
    private static final float UNIT = PlayerReach.SCALE / 16;

    /** Peak speeds in blocks and radians a second, their changes, and how often an arm is too short. */
    private record Peaks(float hand, float push, float back, float jolt, float missed) {
    }

    private static Peaks watch(Handwork work, long end, int frame, LongConsumer events) {
        var poise = new Poise();
        float hand = 0, push = 0, back = 0, jolt = 0;
        int missed = 0, frames = 0;
        Vector3f[] last = new Vector3f[2], speed = new Vector3f[2];
        Quaternionf turn = null;
        Vector3f spin = null;
        float s = frame / 1000f;
        for (long now = 0; now <= end; now += frame) {
            events.accept(now);
            var later = PlayerReach.aim(work, false, 1, now + Poise.LEAD);
            poise.step(PlayerReach.aim(work, false, 1, now), PlayerReach.aim(work, false, 1, now + Poise.GLANCE), later,
                    PlayerReach.back(later, false, UNIT).turn(), s);
            var body = new Torso(PlayerReach.waist(false, UNIT, poise.rise()), poise.turn(), UNIT);
            Vector3f[] at = {poise.right(), poise.left() };
            frames++;
            if (Math.max(body.shoulder(1, 6).distance(at[0]), body.shoulder(-1, 6).distance(at[1])) > Torso.ARM * UNIT
                    + .05f) {
                missed++;
            }
            for (int i = 0; i < 2; i++) {
                if (last[i] != null) {
                    Vector3f v = new Vector3f(at[i]).sub(last[i]).div(s);
                    hand = Math.max(hand, v.length());
                    if (speed[i] != null) push = Math.max(push, new Vector3f(v).sub(speed[i]).length() / s);
                    speed[i] = v;
                }
                last[i] = at[i];
            }
            Quaternionf q = poise.turn();
            if (turn != null) {
                Quaternionf d = new Quaternionf(turn).conjugate().premul(q);
                Vector3f w = new Vector3f(d.x, d.y, d.z).mul((d.w < 0 ? -2 : 2) / s);
                back = Math.max(back, w.length());
                if (spin != null) jolt = Math.max(jolt, new Vector3f(w).sub(spin).length() / s);
                spin = w;
            }
            turn = q;
        }
        return new Peaks(hand, push, back, jolt, missed / (float) frames);
    }

    private static void calm(String what, Peaks p, float hand, float push) {
        assertTrue(p.hand < hand && p.push < push, what + ": the hand is too quick, " + p);
        assertTrue(p.back < 3 && p.jolt < 30, what + ": the back is too quick, " + p);
        assertTrue(p.missed < .05f, what + ": out of reach, " + p);
    }

    @Test void handsTouchDiceGently() {
        for (int frame : new int[]{7, 16, 33}) {
            var hands = new QuietHands();
            Vector3f[] dice = {new Vector3f(-.25f, .05f, .15f), new Vector3f(.2f, .05f, .3f), new Vector3f(0, .05f, .05f),
                    new Vector3f(.35f, .05f, .2f) };
            long[] next = {500, 0};
            Peaks p = watch((left, now) -> hands.point(left, null, now), 6000, frame, now -> {
                if (next[1] < dice.length && now >= next[0]) {
                    next[0] = now + hands.touch(dice[(int) next[1]++], .05f, 1, now) + QuietHands.DRAW;
                }
            });
            calm("picking at " + frame, p, 2.4f, 16);
        }
    }

    /** The viewer's own hands answer a click soon and yet without a blow, also when several clicks come at once. */
    @Test void ownHandsAreCalmToo() {
        var hands = new PickingHands();
        Vector3f[] dice = {new Vector3f(.25f, .05f, .15f), new Vector3f(.4f, .05f, .3f), new Vector3f(-.3f, .05f, .1f),
                new Vector3f(.1f, .05f, .4f) };
        int[] clicks = {200, 450, 600, 760};
        Vector3f[] last = new Vector3f[2], speed = new Vector3f[2];
        int next = 0;
        for (int now = 0; now < 4500; now += 16) {
            if (next < clicks.length && now >= clicks[next]) {
                int reach = hands.touch(dice[next], .05f, now);
                assertTrue(reach > 200 && reach < 1000, "click " + next + " answered after " + reach);
                next++;
            }
            for (int i = 0; i < 2; i++) {
                float side = i == 0 ? 6 / 16f : -6 / 16f;
                Vector3f at = hands.pose(i == 0, null, 1, now).transformPosition(new Vector3f(side, .75f, 0));
                if (last[i] != null) {
                    Vector3f v = new Vector3f(at).sub(last[i]).div(.016f);
                    assertTrue(v.length() < 4, "too quick at " + now + ": " + v.length());
                    if (speed[i] != null) {
                        float push = new Vector3f(v).sub(speed[i]).length() / .016f;
                        assertTrue(push < 60, "a blow at " + now + ": " + push);
                    }
                    speed[i] = v;
                }
                last[i] = at;
            }
        }
        for (int i = 0; i < 2; i++) assertTrue(last[i].distance(PickingHands.home(i == 0)) < .01f, "back at rest");
    }

    @Test void handIsOnTheDieWhenItMoves() {
        var hands = new QuietHands();
        Vector3f die = new Vector3f(-.3f, .053f, .1f);
        int reach = hands.touch(die, .05f, 1, 1000);
        assertTrue(reach > 450, "not a blow: " + reach);
        Vector3f there = hands.point(true, null, 1000 + reach);
        assertTrue(Math.hypot(there.x - die.x, there.z - die.z) < .13f && there.y < .2f);
        assertEquals(.05f, hands.point(true, null, 1000 + reach + QuietHands.DRAW).z - there.z, 1e-3f);
        // Another wish on the way there changes the way, not the place the hand is at.
        Vector3f before = hands.point(true, null, 1000 + reach / 2);
        hands.touch(new Vector3f(-.5f, .053f, .5f), .05f, 1, 1000 + reach / 2);
        assertTrue(hands.point(true, null, 1000 + reach / 2).distance(before) < 1e-4f);
        assertTrue(hands.point(true, null, 1004 + reach / 2).distance(before) < .012f);
        assertTrue(hands.point(true, null, 9000).distance(PlayerReach.rest(true)) < 1e-4f);
    }

    /** Picked dice, the rest swept into the cup and the throw run into each other. */
    @Test void aWholeTurnFlows() {
        var hands = new QuietHands();
        Vector3f row = new Vector3f(-.59f, .053f, .711f);
        hands.carry(new Vector3f(-.25f, .05f, .25f), row, true, true, 1, 500);
        hands.carry(new Vector3f(.2f, .05f, .35f), new Vector3f(row).add(.17f, 0, 0), true, false, 1, 500);
        var gather = new DiceGather(500 + QuietHands.TAKE + QuietHands.CARRY + QuietHands.LEAVE, new Vector3f[]{
                new Vector3f(0, .053f, .15f), new Vector3f(.3f, .053f, .2f), new Vector3f(-.1f, .053f, .4f), null, null, null},
                        false, DiceGather.CALM);
        long start = gather.at(gather.duration);
        Peaks p = watch(new Handwork() {
            private int time(long now) {
                return start > now ? Math.min(gather.elapsed(now), gather.duration - 1) : gather.elapsed(now);
            }

            @Override
            public Vector3f hand(boolean left, long now) {
                return hands.point(left, null, now);
            }

            @Override
            public float cycleTime(long now) {
                return (now - start) / 1000f;
            }

            @Override
            public DiceGather gathering(long now) {
                return gather.active(time(now)) ? gather : null;
            }

            @Override
            public Matrix4f cup(long now) {
                if (gathering(now) != null) return gather.cup(time(now), true);
                float t = cycleTime(now);
                return t < 0 || t >= CupThrow.DURATION ? null : CupCycle.throwPose(t, true, true);
            }
        }, start + 5000, 16, now -> { });
        calm("a turn", p, 4.2f, 95); // the shaking and the slam themselves stay brisk
    }

    @Test void pouchIsHandledCalmly() {
        var side = new TableSide(new Vec3(0, 0, 0), new Quaternionf());
        var spread = new PouchSpread(Pouch.open(Collections.nCopies(9, DieKind.LUCKY), 1), side, true, new TableAudio(), 500,
                500);
        int[] step = {0};
        Peaks p = watch(spread, 17000, 16, now -> {
            if (spread.busy(now)) return;
            switch (step[0]++) {
                case 0 -> spread.swap(8, now);
                case 1 -> spread.lift(4, now);
                case 2 -> spread.putBack(now);
                case 3 -> spread.close(Pouch.End.STOW, now);
                default -> step[0] = 9;
            }
        });
        assertTrue(step[0] >= 4 && spread.done(17000), "all of it has been shown");
        calm("the pouch", p, 3.8f, 60);
    }

    /** Where one action takes over from another somewhere else, the hand gets there without a jump. */
    @Test void aGapBetweenActionsIsBridged() {
        Vector3f here = new Vector3f(-.15f, .15f, .86f), there = new Vector3f(-.45f, .3f, .4f);
        Peaks p = watch((left, now) -> !left ? PlayerReach.rest(false) : new Vector3f(now < 1000 ? here : there), 3000, 16,
                now -> { });
        calm("a gap", p, 2.6f, 45);
    }
}
