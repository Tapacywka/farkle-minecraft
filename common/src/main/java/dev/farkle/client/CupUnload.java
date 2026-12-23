package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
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
    /** One's own hands waste no time, since the menu waits for them. */
    private static final float OWN = .82f, CALM = 1.4f;
    private static final float TILT = 1.95f;
    private static final Vector3f OVER = new Vector3f(.20f, .43f, .80f), CATCH = new Vector3f(-.07f, .245f, .87f),
            BELT = new Vector3f(-.37f, -.33f, 1.19f);

    private final FarkleSession.PackedDie[] dice;
    private final PouchSpread.Side side;
    private final boolean outside;
    private final long start;

    CupUnload(FarkleSession.PackedDie[] dice, PouchSpread.Side side, boolean outside, TableAudio audio, long now) {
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

    private static float ease(float t, float a, float b) {
        return PouchMotion.ease(t, a, b);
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
        float over = ease(t, TAKE, POUR + 60) * (1 - ease(t, CAUGHT, DOWN));
        float tip = ease(t, TAKE + 190, POUR + 170) * (1 - ease(t, CAUGHT - 40, DOWN - 110));
        Vector3f at = new Vector3f(CupThrow.REST).lerp(OVER, over).add(0, .34f * over * (1 - over), 0);
        return new Matrix4f().translate(at).rotateZ(TILT * tip);
    }

    /** The hand that catches the dice, once it has left its place of rest. */
    static Vector3f palm(float t) {
        float down = ease(t, CAUGHT + 40, CAUGHT + 520);
        // It gives way a little under every die.
        float give = 0;
        for (int i = 0; i < 6; i++) give += Math.max(0, 1 - Math.abs(t - landing(i) - 45) / 90f);
        return new Vector3f(CATCH).lerp(BELT, down).add(-.10f * 4 * down * (1 - down), .05f * 4 * down * (1 - down) - .012f * give, 0);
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
        return new Vector4f(way, 1 - ease(t, CAUGHT + 220, CAUGHT + 440));
    }

    private Vector3f rest(boolean left) {
        return outside ? PlayerReach.rest(left) : PickingHands.home(left).add(0, 0, .94f);
    }

    @Override
    public Vector3f hand(boolean left, long now) {
        float t = time(now);
        if (left) {
            float out = ease(t, 230, 800) * (1 - ease(t, CAUGHT + 560, DURATION));
            return rest(true).lerp(palm(t), out).add(0, .22f * out * (1 - out), 0);
        }
        float grip = ease(t, 0, TAKE) * (1 - ease(t, DOWN, DURATION - 60));
        Matrix4f cup = cupAt(t);
        return rest(false).lerp(cup.transformPosition(new Vector3f(.125f, .02f, .155f)), grip).add(0, .36f * grip * (1 - grip), .05f * grip * (1 - grip));
    }

    @Override
    public Vector3f gaze(long now) {
        return time(now) < CAUGHT ? new Vector3f(.05f, 0, .62f) : new Vector3f(-.2f, 0, .8f);
    }

    /** The arm of the viewer's own hand. */
    private Matrix4f arm(boolean left, long now) {
        Vector3f p = hand(left, now), dir = new Vector3f(p).sub(left ? -.78f : .78f, .55f, 1.62f);
        if (dir.z > -.1f) dir.z = -.1f;
        dir.normalize();
        if (left) return CupThrow.reach(p, dir, true);
        float t = time(now), grip = ease(t, 0, TAKE) * (1 - ease(t, DOWN, DURATION - 60));
        Matrix4f cup = cupAt(t), held = CupThrow.holdingArm(cup, 0);
        p = rest(false).lerp(held.transformPosition(new Vector3f(-6 / 16f, .75f, 0)), grip).add(0, .3f * grip * (1 - grip), 0);
        dir.lerp(held.transformDirection(new Vector3f(0, 1, 0)).normalize(), grip).normalize();
        CupThrow.clearRim(cup, dir, p);
        return CupThrow.reach(p, dir, false);
    }

    void render(long now, PoseStack pose, MultiBufferSource buffers, int light) {
        float t = time(now);
        for (int i = 0; i < dice.length; i++) {
            var p = die(i, dice.length, t);
            if (p.w <= 0) continue;
            float size = FarkleSession.DIE * p.w, out = falling(i, t);
            Vec3 at = side.at(new Vector3f(p.x, p.y, p.z));
            if (out > 0) DiceTableRenderer.shadow(pose, buffers, at, size, light, (float) side.middle().y);
            pose.pushPose();
            pose.translate(at.x, at.y, at.z);
            pose.mulPose(side.turn());
            pose.mulPose(cupAt(leaving(i, t)).getNormalizedRotation(new Quaternionf())
                    .slerp(new Quaternionf().rotateY(.5f * i), PickingHands.smooth(out)));
            pose.mulPose(dice[i].rotation());
            pose.scale(size, size, size);
            DiceTableRenderer.die(dice[i].kind(), pose, buffers, light);
            pose.popPose();
        }
        DiceTableRenderer.cup(side, cupAt(t), dice, 0, pose, buffers, light);
        if (outside) return;
        pose.pushPose();
        pose.translate(side.middle().x, side.middle().y, side.middle().z);
        pose.mulPose(side.turn());
        DiceTableRenderer.arms(arm(true, now), arm(false, now), pose, buffers, light);
        pose.popPose();
    }
}
