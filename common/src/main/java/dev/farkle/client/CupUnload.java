package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.game.PouchKind;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * The dice that waited in the cup for an opponent go back to the belt: one hand tips the cup, the other one catches
 * them and puts them away. In the table space of their owner, times in milliseconds.
 */
final class CupUnload implements Handwork {
    /** The cup is in the hand; the first die slides out; the cup stands again; both hands are back. */
    static final int TAKE = 430, POUR = 900, DOWN = 1900, DURATION = 2400;
    private static final int NEXT = 62, FALL = 230, CAUGHT = POUR + 5 * NEXT + FALL;
    /** How long it takes with the viewer's own hands and with those of others. */
    private static final float OWN = .82f, CALM = Tempo.time(1.65f);
    private static final float TILT = 1.95f;
    private static final Vector3f OVER = new Vector3f(.2f, .43f, .8f), CATCH = new Vector3f(-.07f, .245f, .87f),
            BELT = PouchMotion.BELT;

    private final PouchKind make;
    private final PackedDie[] dice;
    private final TableSide side;
    private final boolean outside;
    private final long start;
    /** Where the hands of another person come from, the left one first. */
    private final Vector3f[] ready = {PlayerReach.rest(true), PlayerReach.rest(false)};
    private final Vector3f lower = new Vector3f();

    CupUnload(PouchKind make, PackedDie[] dice, TableSide side, boolean outside, TableAudio audio, long now) {
        this.make = make;
        this.dice = dice;
        this.side = side;
        this.outside = outside;
        start = now;
        audio.pickup(at(TAKE), side.at(CupThrow.REST));
        for (int i = 0; i < dice.length; i++) audio.placed(at(landing(i)), side.at(palm(landing(i))), dice.length);
        audio.pouch(at(CAUGHT + 430), side.at(CATCH), .19f);
        audio.putAway(at(DOWN), side.at(CupThrow.REST));
    }

    private float pace() {
        return outside ? CALM : OWN;
    }

    private long at(int ms) {
        return start + Math.round(ms * pace());
    }

    private float time(long now) {
        return Math.max(0, (now - start) / pace());
    }

    boolean done(long now) {
        return time(now) >= DURATION;
    }

    // Those on top come out first.
    private static int landing(int i) {
        return POUR + (5 - i) * NEXT + FALL;
    }

    /** How far a die is on its way from the cup to the hand, 0..1. */
    static float falling(int i, float t) {
        return Math.clamp((t - landing(i) + FALL) / FALL, 0, 1);
    }

    private static float leaving(int i, float t) {
        return Math.min(t, landing(i) - FALL);
    }

    static Matrix4f cupAt(float t) {
        float over = Ease.soft(t, TAKE, POUR + 60) * (1 - Ease.soft(t, CAUGHT, DOWN));
        float tip = Ease.soft(t, TAKE + 190, POUR + 170) * (1 - Ease.soft(t, CAUGHT - 40, DOWN - 110));
        Vector3f at = new Vector3f(CupThrow.REST).lerp(OVER, over).add(0, .34f * over * (1 - over), 0);
        return new Matrix4f().translate(at).rotateZ(TILT * tip);
    }

    /** The hand that catches the dice, once it has left its place of rest. */
    static Vector3f palm(float t) {
        float down = Ease.soft(t, CAUGHT + 40, CAUGHT + 520);
        // It gives way a little under every die.
        float give = 0;
        for (int i = 0; i < 6; i++) give += Math.max(0, 1 - Math.abs(t - landing(i) - 45) / 90f);
        return new Vector3f(CATCH).lerp(BELT, down).add(-.1f * 4 * down * (1 - down),
                .05f * 4 * down * (1 - down) - .012f * give,
                0);
    }

    /** Where a die is, and how much of it can still be seen. */
    static Vector4f die(int i, int count, float t) {
        Matrix4f cup = cupAt(leaving(i, t));
        Vector3f p = cup.transformPosition(CupLoad.rest(i, count));
        float u = falling(i, t);
        if (u <= 0) return new Vector4f(p, 1);
        // Out through the mouth first, then down into the hand.
        Vector3f mouth = cup.transformPosition(new Vector3f(0, CupThrow.CUP_H * .56f, 0));
        Vector3f hand = palm(t).add((i % 3 - 1) * .062f - .03f, .118f + .074f * (i / 3), -.02f + .045f * (i % 2));
        Vector3f way = new Vector3f(p).lerp(mouth, u).lerp(new Vector3f(mouth).lerp(hand, u), u);
        return new Vector4f(way, 1 - Ease.soft(t, CAUGHT + 220, CAUGHT + 440));
    }

    @Override
    public void sit(Sitting way) {
        ready[0] = way.ready(true);
        ready[1] = way.ready(false);
        // The hand goes to the mouth of the pouch.
        lower.set(way.spot()).sub(BELT).add(0, PouchMotion.SMALL * PouchMotion.HEM, 0);
    }

    // How far the hand with the dice is from the place where it is with somebody on a stool.
    private Vector3f lowered(float t) {
        return new Vector3f(lower).mul(Ease.soft(t, CAUGHT + 40, CAUGHT + 520));
    }

    private Vector3f rest(boolean left) {
        return outside ? new Vector3f(ready[left ? 0 : 1]) : PickingHands.home(left).add(0, 0, .94f);
    }

    @Override
    public Vector3f hand(boolean left, long now) {
        float t = time(now);
        if (left) {
            float out = Ease.soft(t, 230, 800) * (1 - Ease.soft(t, CAUGHT + 560, DURATION));
            return rest(true).lerp(palm(t).add(lowered(t)), out).add(0, .22f * out * (1 - out), 0);
        }
        float grip = Ease.soft(t, 0, TAKE) * (1 - Ease.soft(t, DOWN, DURATION - 60));
        Matrix4f cup = cupAt(t);
        return rest(false).lerp(cup.transformPosition(new Vector3f(.125f, .02f, .155f)), grip)
                .add(0, .36f * grip * (1 - grip), .05f * grip * (1 - grip));
    }

    @Override
    public Vector3f gaze(long now) {
        return time(now) < CAUGHT ? new Vector3f(.05f, 0, .62f) : new Vector3f(-.2f, 0, .8f);
    }

    /** The arm of the viewer's own hand. */
    Matrix4f arm(boolean left, long now) {
        Vector3f p = hand(left, now), dir = Grip.Arms.OWN.way(p, left);
        if (dir.z > -.1f) dir.z = -.1f;
        dir.normalize();
        if (left) return CupThrow.reach(p, dir, true);
        float t = time(now), grip = Ease.soft(t, 0, TAKE) * (1 - Ease.soft(t, DOWN, DURATION - 60));
        Matrix4f cup = cupAt(t), held = CupThrow.holdingArm(cup, 0);
        p = rest(false).lerp(held.transformPosition(new Vector3f(-6 / 16f, .75f, 0)), grip).add(0, .3f * grip * (1 - grip), 0);
        dir.lerp(held.transformDirection(new Vector3f(0, 1, 0)).normalize(), grip).normalize();
        CupThrow.clearRim(cup, dir, p);
        return CupThrow.reach(p, dir, false);
    }

    /** @param scale how large it all is drawn, 0..1 */
    void render(long now, float scale, PoseStack pose, SubmitNodeCollector buffers, int light) {
        float t = time(now);
        for (int i = 0; i < dice.length; i++) {
            var p = die(i, dice.length, t);
            if (p.w <= 0) continue;
            float size = Board.DIE * p.w * scale, out = falling(i, t);
            Vec3 at = side.at(new Vector3f(p.x, p.y, p.z).add(lowered(t)));
            if (out > 0) Props.shadow(pose, buffers, at, size, light, side.surface());
            // In the cup it turns with that, in the hand it lies as it falls.
            Quaternionf held = cupAt(leaving(i, t)).getNormalizedRotation(new Quaternionf())
                    .slerp(new Quaternionf().rotateY(.5f * i), Ease.smooth(out));
            Quaternionf turn = new Quaternionf(side.turn()).mul(held).mul(dice[i].rotation());
            Props.die(dice[i].kind(), at, turn, size, pose, buffers, light);
        }
        Props.cup(make, side, cupAt(t).scale(scale), null, 0, pose, buffers, light);
    }
}
