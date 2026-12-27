package dev.farkle.client;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * How something on the belt of a player swings: a damped pendulum that is pushed whenever its owner gets faster or slower, turns,
 * jumps, lands or crouches. All figures are those of the lantern in Beltborne Lanterns by 0xCoDSnet, so that both of them move
 * alike.
 */
final class Sway {
    /** Its own frequency in radians a second, and how soon it comes to rest. */
    private static final float PACE = 7, DAMP = .42f;
    private static final float TICK = 1 / 20f;
    /** What pushes it forwards: speed, getting faster, and getting faster upwards. */
    private static final float AHEAD = .2f, FASTER = 1.7f, UPWARDS = .3f;
    /** What pushes it to the side: turning, speed and getting faster to that side. */
    private static final float TURNING = 3.2f, ASIDE = .25f, FASTER_ASIDE = 1.4f;
    /** Pushes in radians a second. */
    private static final float JUMP = -1.3f, LANDING = 1.8f, CROUCH = .6f, RISE = -.4f, START = -.7f, STOP = .5f;
    /** From this speed on somebody walks, in blocks a second, and jumps or falls, in blocks a tick. */
    private static final float WALKS = 1.6f, LEAPS = .08f;
    /** How far it is lifted in front of a bent back, and how soon. */
    private static final float BENT = 35 * Mth.DEG_TO_RAD, BENDING = 1 - (float) Math.exp(-TICK / .15f);

    /** Forwards and to the right, in radians, now and a tick ago. */
    private float pitch, roll, bent, lastPitch, lastRoll, lastBent;
    private float pitching, rolling;
    // What its owner did a tick ago.
    private boolean known, grounded, crouched, walked;
    private float yaw;
    private double climbed, ahead, aside;

    /**
     * What the game keeps as the movement of a player. It is known only for the own one, and what is seen of the others has
     * lost as much to the ground and the air.
     */
    private static Vec3 speed(Player player) {
        if (player instanceof LocalPlayer) return player.getDeltaMovement();
        boolean ground = player.onGround();
        double kept = ground ? .546 : .91;
        return new Vec3((player.getX() - player.xo) * kept, ((ground ? 0 : player.getY() - player.yo) - .08) * .98,
                (player.getZ() - player.zo) * kept);
    }

    /** Called once a tick. */
    void step(Player player) {
        step(speed(player), player.getYRot(), player.onGround(), player.isShiftKeyDown());
    }

    void step(Vec3 speed, float facing, boolean ground, boolean crouches) {
        lastPitch = pitch;
        lastRoll = roll;
        lastBent = bent;
        float turned = known ? Mth.wrapDegrees(facing - yaw) * Mth.DEG_TO_RAD / TICK : 0;
        double sin = Mth.sin(facing * Mth.DEG_TO_RAD), cos = Mth.cos(facing * Mth.DEG_TO_RAD);
        double nowAhead = 20 * (speed.z * cos - speed.x * sin), nowAside = 20 * (speed.x * cos + speed.z * sin);
        double forwards = AHEAD * nowAhead + FASTER * (nowAhead - ahead) / TICK
                + UPWARDS * 20 * (speed.y - climbed) / TICK;
        double sideways = TURNING * turned + ASIDE * nowAside + FASTER_ASIDE * (nowAside - aside) / TICK;
        boolean walks = 20 * Math.hypot(speed.x, speed.z) > WALKS;
        if (grounded && !ground && speed.y > LEAPS) pitching += JUMP;
        if (!grounded && ground && climbed < -LEAPS) pitching += LANDING;
        if (crouches != crouched) pitching += crouches ? CROUCH : RISE;
        if (walks != walked) pitching += walks ? START : STOP;
        pitching += TICK * ((float) forwards - PACE * (2 * DAMP * pitching + PACE * pitch));
        rolling += TICK * ((float) sideways - PACE * (2 * DAMP * rolling + PACE * roll));
        pitch += TICK * pitching;
        roll += TICK * rolling;
        bent = known ? bent + BENDING * ((crouches ? BENT : 0) - bent) : crouches ? BENT : 0;
        yaw = facing;
        climbed = speed.y;
        ahead = nowAhead;
        aside = nowAside;
        grounded = ground;
        crouched = crouches;
        walked = walks;
        known = true;
    }

    /** How far it is swung forwards, against the back of its owner. */
    float pitch(float partialTick) {
        return Mth.lerp(partialTick, lastPitch + lastBent, pitch + bent);
    }

    /** How far to the right. */
    float roll(float partialTick) {
        return Mth.lerp(partialTick, lastRoll, roll);
    }
}
