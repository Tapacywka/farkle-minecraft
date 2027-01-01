package dev.farkle.client;

import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;

/**
 * How somebody gets from their feet to their seat, and back the same way: they walk up to it, lean on something, bring their
 * weight over and put one foot after the other in its place. Everybody has a way of their own for the way they sit, from
 * either side of a stool. In their table space; the floor is at 0 here, and at time 0 both feet stand beside the seat.
 */
final class SitDown {
    /** The moves below take real people this much longer. */
    private static final float PACE = 1.1f;
    /** From one step to the next, how long a foot is in the air, and how far one step takes and turns them. */
    private static final float BEAT = .5f, STEP = .55f, STRIDE = .66f, TURN = 1.15f;
    /** The ankles of two feet have this much room between them when one passes the other, and across the hips on the way. */
    private static final float PASS = .25f, APART = .16f;
    /** On a bench somebody moves up by this much at a time, how long that takes, and how high they lift themselves. */
    private static final float HOP = .45f, TIME = .5f, LIFT = .035f;
    /** How far from the end of a bench and from the table one passes who comes from behind it. */
    private static final float AROUND = .62f, BACK = 2.35f;
    /** How long a stool takes to come out of the floor. */
    private static final float GROW = .34f;
    /** Before somebody sits their left hand sets out for the pouch; it takes that to its place and comes back. */
    private static final float GRAB = .5f, HANG = .7f, HOME = .6f;

    /** The body as far as it is known already, its pelvis and its chest first. */
    static final class Body {
        final Vector3f waist = new Vector3f();
        final Quaternionf pelvis = new Quaternionf(), yaw = new Quaternionf();
        final Vector3f[] feet = {new Vector3f(), new Vector3f()};
        final Limb[] legs = new Limb[2];
        /** Where all of this ends: the same person on their seat. */
        final Posture seated;
        final float unit, floor;
        Torso torso;

        Body(Posture seated, float floor) {
            this.seated = seated;
            this.floor = floor;
            unit = seated.torso().unit();
        }

        Vector3f lifted(Vector3f tablePlace) {
            return new Vector3f(tablePlace).sub(0, floor, 0);
        }
    }

    // --- places ---

    /** @param up in pixels of the body, on top of y */
    private record Place(float x, float y, float up, float z) implements Keys.At {
        @Override
        public Vector3f of(Body body, int i) {
            return new Vector3f(x, y + up * body.unit, z);
        }

        @Override
        public Keys.At mirrored() {
            return new Place(-x, y, up, z);
        }
    }

    /** A direction, or a number in x. */
    private record Way(float x, float y, float z) implements Keys.At {
        @Override
        public Vector3f of(Body body, int i) {
            return new Vector3f(x, y, z);
        }

        @Override
        public Keys.At mirrored() {
            return new Way(-x, y, z);
        }
    }

    /** The same on both sides. */
    private record Much(float value) implements Keys.At {
        @Override
        public Vector3f of(Body body, int i) {
            return new Vector3f(value, 0, 0);
        }
    }

    /** A hand on the own thigh, this part of the way to the knee; from there in pixels. */
    private record Thigh(float part, float x, float y, float z) implements Keys.At {
        @Override
        public Vector3f of(Body body, int i) {
            return new Vector3f(body.legs[i].start()).lerp(body.legs[i].joint(), part).add(x * body.unit, y * body.unit,
                    z * body.unit);
        }
    }

    private static final Keys.At WAIST = (b, i) -> b.lifted(b.seated.torso().waist()), YAW = (b, i) -> new Vector3f(
            b.seated.torso().yaw(), 0, 0), FOOT = (b, i) -> b.lifted(b.seated.legs()[i].end()),
            KNEE = (b, i) -> new Vector3f(b.seated.legs()[i].out()),
            HAND = (b, i) -> b.lifted(i == 0 ? b.seated.right() : b.seated.left()),
            ELBOW = (b, i) -> new Vector3f(i == 0 ? b.seated.rightElbow() : b.seated.leftElbow()),
            FRONT = (b, i) -> b.pelvis.transform(new Vector3f(.12f - .24f * i, .25f, -1)),
            BEHIND = (b, i) -> b.yaw.transform(new Vector3f(.15f - .3f * i, 0, 1)),
            OUT = (b, i) -> b.yaw.transform(new Vector3f(.8f - 1.6f * i, -.6f, .45f)), DOWN = SitDown::hanging;

    // An arm that hangs swings a little with the other leg.
    private static Vector3f hanging(Body b, int i) {
        Vector3f other = b.yaw.transformInverse(new Vector3f(b.feet[1 - i]).sub(b.waist));
        float swing = Math.clamp(-.25f * other.z, -.075f, .075f);
        return b.torso.shoulder(1 - 2 * i, 6).add(b.yaw.transform(new Vector3f((.35f - .7f * i) * b.unit, -10.5f * b.unit,
                -.35f * b.unit - swing)));
    }

    // --- the moves ---

    /** One way to sit down. All times are those of somebody in a hurry, see PACE. */
    private static final class Move {
        /** The foot that takes the last step before all this. */
        final boolean rightLast;
        final float end;
        final Keys waist = new Keys(), yaw = new Keys(), hips = new Keys(), lean = new Keys(), tilt = new Keys(),
                fold = new Keys(), gaze = new Keys();
        final Keys[] feet = {new Keys(), new Keys()}, knees = {new Keys(), new Keys()}, hands = {new Keys(), new Keys()},
                elbows = {new Keys(), new Keys()};
        /** When a stool may come out of the floor below somebody who has no room beside it, or -1. */
        float stool = -1;

        Move(boolean rightLast, float end) {
            this.rightLast = rightLast;
            this.end = end;
            for (int i = 0; i < 2; i++) {
                hands[i].to(-9, DOWN);
                elbows[i].to(-9, BEHIND);
                knees[i].to(-9, FRONT);
            }
        }

        /** Groups of a time, x, the height of the waist in pixels, and z. It ends on the seat. */
        Move waist(float seated, float... at) {
            for (int i = 0; i < at.length; i += 4) waist.to(at[i], new Place(at[i + 1], 0, at[i + 2], at[i + 3]));
            waist.to(seated, WAIST);
            return this;
        }

        /** Times and angles: how the chest leans forward, and to the right. */
        Move bend(float[] lean, float[] tilt) {
            much(this.lean, lean);
            for (int i = 0; i < tilt.length; i += 2) this.tilt.to(tilt[i], new Way(tilt[i + 1], 0, 0));
            return this;
        }

        /** From when to when the legs get from below the body to in front of it. */
        Move fold(float from, float to) {
            much(fold, from, 0, to, 1);
            return this;
        }

        /** Times and places the eyes are on, before they come to the table. */
        Move gaze(float seated, float... at) {
            for (int i = 0; i < at.length; i += 4) gaze.to(at[i], new Place(at[i + 1], at[i + 2], 0, at[i + 3]));
            gaze.to(seated, HEAD);
            return this;
        }

        private static void much(Keys keys, float... at) {
            for (int i = 0; i < at.length; i += 2) keys.to(at[i], new Much(at[i + 1]));
        }

        static Keys turns(float... at) {
            Keys keys = new Keys();
            for (int i = 0; i < at.length; i += 2) keys.to(at[i], new Way(at[i + 1], 0, 0));
            return keys;
        }

        /** The same from the left side of the seat. The feet change their parts, and so do the hands. */
        Move mirrored() {
            Move other = new Move(!rightLast, end);
            other.waist.then(waist.mirrored(), 1);
            other.yaw.then(yaw.mirrored(), 1);
            other.hips.then(hips.mirrored(), 1);
            other.lean.then(lean, 1);
            other.tilt.then(tilt.mirrored(), 1);
            other.fold.then(fold, 1);
            other.gaze.then(gaze.mirrored(), 1);
            for (int i = 0; i < 2; i++) {
                other.feet[i] = feet[1 - i].mirrored();
                other.knees[i] = knees[1 - i].mirrored();
                other.hands[i] = hands[1 - i].mirrored();
                other.elbows[i] = elbows[1 - i].mirrored();
            }
            return other;
        }
    }

    // What the eyes are on in the end is that of somebody seated, see at.
    private static final Keys.At HEAD = (b, i) -> new Vector3f(0, .9f, .1f);

    /** Keys of a hand, a foot or a direction: groups of a time and a place. */
    private static Keys go(Keys keys, float... at) {
        for (int i = 0; i < at.length; i += 4) keys.to(at[i], new Place(at[i + 1], at[i + 2], 0, at[i + 3]));
        return keys;
    }

    private static Keys point(Keys keys, float... at) {
        for (int i = 0; i < at.length; i += 4) keys.to(at[i], new Way(at[i + 1], at[i + 2], at[i + 3]));
        return keys;
    }

    /** A foot that stands here at first. Its ankle is a pixel above the floor. */
    private static Keys stands(float x, float z) {
        return new Keys().to(0, new Place(x, 0, 1, z));
    }

    /** The height of an ankle while the foot is on the rail of the stool. */
    private static final float RAIL = 1 + Sitting.RAIL + 1.15f * Sitting.UNIT;

    /**
     * The two ways to every stool, from its right side and from its left one, and those to the floor. They are found by the
     * legs of whoever sits like that: their pouch may be somewhere else, see Sitting.with.
     */
    private static final Map<Sitting.Leg[], Move[]> MOVES = Map.of(Sitting.ASIDE.work(), aside(), Sitting.BACK.work(), back(),
            Sitting.OVER.work(), over(), Sitting.HOOKED.work(), hooked(), Sitting.CROSSED.work(), new Move[]{crossed() },
            Sitting.HEELS.work(), new Move[]{heels() }, Sitting.KNEE_UP.work(), new Move[]{kneeUp() },
            Sitting.ONE_KNEE.work(), new Move[]{oneKnee() });
    private static final Move AMID = amid();

    // Sits down sideways, one hand on the table, and turns on the seat until the legs are below the table.
    private static Move[] aside() {
        Move m = new Move(false, 1.99f).waist(1.89f, 0, .58f, 11.7f, 1.31f, .28f, .53f, 11.3f, 1.27f, .59f, .3f, 13.1f, 1.25f,
                .84f, .2f, 13.2f, 1.26f, .99f, .18f, 12.66f, 1.26f, 1.14f, .17f, 12.66f, 1.26f)
                .bend(new float[]{0, .08f, .39f, .32f, .79f, .14f, 1.09f, .03f, 1.89f, .05f},
                        new float[]{.24f, 0, .59f, -.05f, .99f, 0})
                .fold(.14f, .79f)
                .gaze(1.74f, -.96f, .1f, 1, .4f, -.36f, .3f, .55f, 1.1f, .34f, .3f, .6f, .95f, 1.04f, .3f, .8f, .7f);
        m.yaw.then(Move.turns(0, -.92f, .34f, -1, 1.04f, -1), 1).to(1.89f, YAW);
        m.hips.then(Move.turns(.94f, 0, 1.34f, .25f, 1.89f, 0), 1);
        m.feet[0] = go(stands(.68f, 1.43f).hold(.44f), .79f, .62f, .19f, 1.27f, 1.09f, .61f, .2f, 1.2f, 1.39f, .52f, .27f, 1.02f,
                1.66f, .3f, .4f, .905f).to(1.92f, FOOT);
        m.feet[1] = go(stands(.49f, 1.2f).hold(.32f), .69f, .52f, .18f, 1.08f, .99f, .53f, .25f, 1, 1.24f, .4f, .36f, .91f,
                1.46f, .08f, .42f, .89f, 1.68f, -.2f, .42f, .9f).to(1.89f, FOOT);
        m.knees[0].hold(1.14f).to(1.84f, KNEE);
        m.knees[1].hold(1.04f).to(1.74f, KNEE);
        go(m.hands[0].hold(1.09f), 1.49f, .45f, 1, 1.12f).to(1.99f, HAND);
        go(m.hands[1].hold(-.36f), .02f, .2f, 1.02f, 1.06f, .4f, -.12f, 1.18f, .82f, 1.09f, -.16f, 1.18f, .82f).to(1.89f, HAND);
        m.elbows[0].hold(1.02f).to(1.4f, OUT).to(1.8f, ELBOW);
        point(m.elbows[1].hold(-.36f), .19f, -.1f, -.2f, 1, 1.04f, -.2f, -.2f, 1).to(1.64f, ELBOW);
        // From the left the way around is shorter.
        Move left = m.mirrored();
        left.feet[0] = go(stands(-.49f, 1.2f).hold(.32f), .69f, -.52f, .18f, 1.08f, .99f, -.53f, .25f, 1, 1.24f, -.4f, .36f, .91f,
                1.5f, -.1f, .42f, .89f).to(1.82f, FOOT);
        left.feet[1] = go(stands(-.68f, 1.43f).hold(.44f), .79f, -.62f, .19f, 1.27f, 1.09f, -.61f, .22f, 1.2f, 1.45f, -.48f, .36f,
                1.08f).to(1.86f, FOOT);
        left.hands[1] = new Keys().to(-9, DOWN).hold(1.09f).to(1.89f, HAND);
        return new Move[]{m, left};
    }

    // Pushes up on the table and the seat, slides onto it and leans back with one leg hanging.
    private static Move[] back() {
        Move m = new Move(false, 1.93f).waist(1.3f, 0, .52f, 11.7f, 1.33f, .32f, .5f, 10.7f, 1.29f, .62f, .37f, 12.7f, 1.26f,
                .88f, .17f, 14.1f, 1.235f, 1.1f, .04f, 13.4f, 1.22f)
                .bend(new float[]{0, .05f, .34f, .3f, .76f, .15f, 1.26f, 0, 1.91f, -.21f},
                        new float[]{.26f, 0, .66f, -.07f, 1.16f, 0})
                .fold(.11f, .86f).gaze(1.56f, -.94f, .1f, 1, .4f, -.34f, .15f, .6f, 1.15f, .56f, .05f, .7f, .95f);
        m.yaw.then(Move.turns(0, .08f, .66f, .12f), 1).to(1.16f, YAW);
        m.hips.to(0, new Much(0));
        m.feet[0] = go(stands(.62f, 1.36f).hold(.56f), .755f, .58f, .2f, 1.26f, .95f, .47f, .33f, 1.02f, 1.145f, .31f, .42f, .9f)
                .to(1.34f, FOOT);
        m.feet[1] = go(stands(.41f, 1.27f).hold(.48f), .69f, .43f, .22f, 1.12f, .91f, .32f, .42f, .92f, 1.12f, .08f, .45f, .86f,
                1.33f, -.1f, .4f, .79f, 1.55f, -.15f, .37f, .8f).to(1.76f, FOOT);
        m.knees[0].hold(.76f).to(1.36f, KNEE);
        m.knees[1].hold(.66f).to(1.36f, KNEE);
        go(m.hands[0].hold(-.2f), .26f, .5f, .99f, .92f, .81f, .48f, .99f, .92f, 1.16f, .42f, 1.08f, 1.02f).to(1.78f, HAND);
        go(m.hands[1].hold(-.16f), .26f, .13f, .7f, 1.28f, .66f, .12f, .7f, 1.28f, 1.01f, -.33f, .86f, 1.25f).to(1.72f, HAND);
        m.elbows[0].hold(-.2f).to(.3f, OUT).to(1.5f, ELBOW);
        point(m.elbows[1].hold(-.14f), .26f, -.6f, .1f, .8f, .71f, -.7f, .1f, .7f).to(1.36f, ELBOW);
        Move left = m.mirrored();
        left.feet[0] = go(stands(-.41f, 1.27f).hold(.48f), .69f, -.43f, .22f, 1.12f, .91f, -.32f, .42f, .92f, 1.12f, -.08f, .45f,
                .87f).to(1.44f, FOOT);
        return new Move[]{m, left};
    }

    // The leg goes over the stool from behind like over a saddle.
    private static Move[] over() {
        Move m = new Move(false, 2.03f).waist(1.58f, 0, .48f, 11.8f, 1.38f, .33f, .46f, 12, 1.3f, .64f, .39f, 12.5f, 1.26f,
                .92f, .24f, 14.2f, 1.215f, 1.16f, .07f, 14.2f, 1.2f, 1.4f, 0, 13, 1.215f)
                .bend(new float[]{0, .06f, .68f, .36f, 1.08f, .26f, 1.48f, .16f, 1.98f, .34f},
                        new float[]{.13f, 0, .64f, .27f, 1.28f, 0})
                .fold(.18f, .88f).gaze(1.68f, -.92f, .1f, 1, .4f, -.32f, .1f, .6f, 1.15f, .68f, 0, .7f, .9f);
        m.yaw.then(Move.turns(.02f, 0, .68f, -.28f), 1).to(1.38f, YAW);
        m.hips.to(0, new Much(0));
        m.feet[0] = go(stands(.52f, 1.33f).hold(.7f), .92f, .53f, .17f, 1.25f, 1.14f, .46f, .28f, 1.02f, 1.36f, .34f, .4f, .915f)
                .to(1.58f, FOOT);
        m.feet[1] = go(stands(.38f, 1.56f).hold(.18f), .39f, .34f, .36f, 1.78f, .6f, .12f, .78f, 1.65f, .81f, -.24f, .84f, 1.4f,
                1.02f, -.43f, .6f, 1.12f, 1.23f, -.34f, .42f, .93f).to(1.44f, FOOT);
        m.knees[0].hold(.88f).to(1.48f, KNEE);
        point(m.knees[1].hold(.18f), .58f, -.7f, .6f, -.5f, .93f, -.7f, .6f, -.7f).to(1.38f, KNEE);
        go(m.hands[0].hold(-.22f), .24f, .48f, .99f, .92f, 1.08f, .44f, .99f, .92f).to(1.93f, HAND);
        go(m.hands[1].hold(-.3f), .06f, .12f, 1.02f, 1.12f, .42f, .06f, 1.19f, .87f, 1.08f, 0, 1.19f, .87f).to(1.83f, HAND);
        m.elbows[0].hold(-.22f).to(.28f, OUT).to(1.6f, ELBOW);
        m.elbows[1].hold(-.3f).to(.28f, OUT).to(1.6f, ELBOW);
        return new Move[]{m, m.mirrored() };
    }

    // The inner foot steps onto the rail, the other one comes last.
    private static Move[] hooked() {
        Move m = new Move(true, 1.86f).waist(1.42f, 0, .54f, 11.8f, 1.33f, .36f, .52f, 11.8f, 1.29f, .66f, .42f, 12.1f, 1.26f,
                .98f, .19f, 13.8f, 1.22f, 1.22f, .04f, 13.3f, 1.215f)
                .bend(new float[]{0, .05f, .61f, .26f, 1.01f, .22f, 1.61f, .037f},
                        new float[]{0, 0, .36f, .04f, .76f, -.08f, 1.26f, 0})
                .fold(.16f, 1.16f).gaze(1.46f, -.94f, .1f, 1, .4f, -.34f, .2f, .6f, 1.1f, .66f, 0, .7f, .9f);
        m.yaw.then(Move.turns(0, .06f, .61f, .16f), 1).to(1.26f, YAW);
        m.hips.to(0, new Much(0));
        m.feet[0] = go(stands(.62f, 1.26f).hold(.68f), .925f, .6f, .15f, 1.32f, 1.17f, .53f, .33f, 1.3f, 1.415f, .46f, .44f, 1.21f)
                .to(1.66f, FOOT);
        m.feet[1] = go(go(stands(.41f, 1.46f).hold(.04f), .175f, .45f, .19f, 1.26f, .31f, .4f, .35f, 1.03f, .445f, .28f, .42f, .92f,
                .58f, .14f, RAIL, .925f).hold(.98f), 1.16f, -.02f, RAIL + .05f, .92f).to(1.34f, FOOT);
        m.knees[0].hold(.86f).to(1.56f, KNEE);
        m.knees[1].hold(.76f).to(1.36f, KNEE);
        go(m.hands[0].hold(-.12f), .38f, .5f, .99f, .92f, 1.06f, .46f, .99f, .92f).to(1.78f, HAND);
        go(m.hands[1].hold(.96f), 1.32f, -.36f, 1.04f, 1.14f).to(1.78f, HAND);
        m.elbows[0].hold(-.12f).to(.38f, OUT).to(1.5f, ELBOW);
        m.elbows[1].hold(.96f).to(1.46f, OUT).to(1.7f, ELBOW);
        // From the left it is the inner foot that goes around the far leg of the stool.
        Move left = m.mirrored();
        left.feet[0] = go(go(stands(-.41f, 1.46f).hold(.04f), .175f, -.45f, .19f, 1.26f, .31f, -.4f, .35f, 1.03f, .445f, -.28f,
                .42f, .92f, .58f, -.14f, RAIL, .925f).hold(.98f), 1.16f, .08f, .41f, .88f, 1.36f, .32f, .43f, .91f, 1.54f, .42f,
                .44f, 1.02f).to(1.74f, FOOT);
        left.feet[1] = go(stands(-.62f, 1.26f).hold(.68f), .91f, -.58f, .17f, 1.24f, 1.12f, -.47f, .28f, 1.02f, 1.32f, -.33f, .4f,
                .915f).to(1.54f, FOOT);
        return new Move[]{m, left};
    }

    // Nobody can get beside this stool: it comes up below them while they lean on the table.
    private static Move amid() {
        Move m = new Move(true, 1.75f).waist(1.3f, 0, 0, 11.7f, 1.2f, .3f, 0, 12, 1.22f, .62f, 0, 14.2f, 1.225f, .95f, 0, 13.7f,
                1.225f)
                .bend(new float[]{0, .05f, .5f, .26f, .95f, .2f, 1.6f, .05f}, new float[]{0, 0})
                .fold(.1f, .7f).gaze(1.4f, -.94f, 0, 1, .2f, .3f, 0, .8f, .8f);
        m.yaw.to(0, new Way(0, 0, 0)).to(1, YAW);
        m.hips.to(0, new Much(0));
        for (int i = 0; i < 2; i++) {
            float side = 1 - 2 * i;
            m.feet[i] = go(stands(side * .13f, 1.16f).hold(.08f + .1f * i), .36f + .1f * i, side * .17f, .3f, .97f).to(.66f + .1f
                    * i, FOOT);
            m.knees[i].hold(.5f).to(1.2f, KNEE);
            go(m.hands[i].hold(-.3f), .16f, side * .4f, .99f, .93f, .9f, side * .38f, .99f, .93f).to(1.65f, HAND);
            m.elbows[i].hold(-.3f).to(.2f, OUT).to(1.5f, ELBOW);
        }
        m.stool = .55f;
        return m;
    }

    // Crosses the feet and goes down between them.
    private static Move crossed() {
        Move m = new Move(false, 1.94f).waist(1.56f, 0, -.02f, 11.6f, 1.2f, .5f, -.05f, 11.2f, 1.1f, .99f, -.03f, 7.9f, 1.2f,
                1.34f, 0, 4.8f, 1.28f)
                .bend(new float[]{0, .05f, .5f, .18f, .99f, .52f, 1.39f, .32f, 1.89f, .1f}, new float[]{0, 0})
                .fold(.44f, 1.34f).gaze(1.74f, -.96f, .1f, .3f, .4f, .44f, .05f, .1f, .55f);
        m.yaw.to(0, new Way(0, 0, 0)).to(1.6f, YAW);
        m.hips.to(0, new Much(0));
        m.feet[0] = go(stands(.17f, 1.32f).hold(.04f), .28f, .17f, .13f, 1.15f).to(.52f, new Place(.012f, 0, 1, .994f)).hold(.59f)
                .to(.99f, FOOT);
        m.feet[1] = stands(-.17f, .994f).hold(.59f).to(.99f, FOOT);
        for (int i = 0; i < 2; i++) {
            m.knees[i].hold(.49f).to(1.24f, KNEE);
            go(m.hands[i].hold(.46f), 1.04f, .32f - .64f * i, .5f, .88f).to(1.84f, HAND);
            m.elbows[i].hold(.64f).to(1.14f, OUT).to(1.6f, ELBOW);
        }
        return m;
    }

    // One knee, the other knee, and back onto the heels.
    private static Move heels() {
        Move m = new Move(true, 1.99f).waist(1.79f, 0, .02f, 11.4f, 1.22f, .44f, 0, 8.9f, 1.09f, .66f, 0, 8.05f, 1.05f, 1.22f, 0,
                8.05f, 1.05f, 1.56f, 0, 6.8f, 1.17f)
                .bend(new float[]{0, .08f, .54f, .22f, 1.14f, .08f, 1.54f, .22f, 1.94f, .03f}, new float[]{0, 0})
                .fold(.14f, .79f).gaze(1.74f, -.96f, .1f, .3f, .4f, .24f, 0, .1f, .75f);
        m.yaw.to(0, new Way(0, 0, 0)).to(1.6f, YAW);
        m.hips.to(0, new Much(0));
        m.feet[0] = go(stands(.135f, 1.02f).hold(.78f), 1.01f, .135f, .165f, 1.155f).to(1.24f, FOOT);
        m.feet[1] = go(stands(-.123f, 1.38f), .24f, -.129f, .117f, 1.34f).to(.64f, FOOT);
        m.knees[0].hold(.74f).to(1.14f, KNEE);
        m.knees[1].hold(.04f).to(.59f, KNEE);
        go(m.hands[0].hold(0).to(.54f, new Thigh(.85f, .3f, 4.3f, -.2f)).hold(.76f), 1.14f, .37f, .62f, .95f).to(1.84f, HAND);
        m.hands[1].hold(1.14f).to(1.84f, HAND);
        m.elbows[0].hold(0).to(.5f, OUT).to(1.5f, ELBOW);
        m.elbows[1].hold(1.14f).to(1.64f, ELBOW);
        return m;
    }

    // Squats, leans on a hand behind and sits down.
    private static Move kneeUp() {
        Move m = new Move(false, 2.08f).waist(1.38f, 0, .06f, 11.6f, 1.24f, .42f, .03f, 10.7f, 1.13f, .86f, 0, 6.7f, 1.2f, 1.16f,
                0, 4.8f, 1.27f)
                .bend(new float[]{0, .05f, .7f, .42f, 1.16f, 0, 1.88f, .12f},
                        new float[]{.38f, 0, 1.08f, -.34f, 1.38f, -.32f, 1.93f, 0})
                .fold(.28f, 1.18f).gaze(1.78f, -.92f, .1f, .3f, .4f, .48f, -.05f, .1f, .75f);
        m.yaw.then(Move.turns(.38f, 0, .93f, .32f), 1).to(1.83f, YAW);
        m.hips.to(0, new Much(0));
        m.feet[0] = go(stands(.22f, 1.42f), .22f, .2f, .14f, 1.22f).to(.44f, new Place(.1816f, 0, 1.15f, 1.02f)).hold(.6f)
                .to(1, FOOT);
        m.feet[1] = go(stands(-.12f, 1.02f).hold(1.23f), 1.5f, -.11f, .12f, 1.01f).to(1.78f, FOOT);
        m.knees[0].hold(.38f).to(1.08f, KNEE);
        point(m.knees[1].hold(.48f), 1.08f, -.3f, .8f, -.6f).to(1.78f, KNEE);
        go(m.hands[0].hold(.38f), .93f, .31f, .48f, .95f).to(1.88f, HAND);
        go(m.hands[1].hold(.28f), .73f, -.49f, .32f, 1.3f).to(1.03f, new Place(-.52f, 0, 2, 1.4f)).hold(1.38f).to(1.98f, HAND);
        m.elbows[0].hold(.48f).to(.98f, OUT).to(1.6f, ELBOW);
        point(m.elbows[1].hold(.28f), .88f, -.5f, .1f, 1).hold(1.38f).to(1.93f, ELBOW);
        return m;
    }

    // Only one knee goes down, the hand is on the other one.
    private static Move oneKnee() {
        Move m = new Move(true, 1.44f).waist(1.18f, 0, .02f, 11.4f, 1.22f, .44f, 0, 8.8f, 1.1f, .66f, 0, 8, 1.07f)
                .bend(new float[]{0, .08f, .54f, .22f, 1.24f, .06f}, new float[]{0, 0})
                .fold(.14f, .79f).gaze(1.24f, -.96f, .1f, .3f, .4f, .24f, 0, .1f, .75f);
        m.yaw.to(0, new Way(0, 0, 0)).to(1.1f, YAW);
        m.hips.to(0, new Much(0));
        m.feet[0] = new Keys().to(0, new Place(.246f, 0, 1.15f, 1.044f)).hold(.5f).to(.9f, FOOT);
        m.feet[1] = go(stands(-.123f, 1.38f), .24f, -.129f, .117f, 1.34f).to(.64f, FOOT);
        m.knees[0].hold(.14f).to(.94f, KNEE);
        m.knees[1].hold(.04f).to(.59f, KNEE);
        m.hands[0].hold(0).to(.59f, HAND);
        m.hands[1].hold(.54f).to(1.29f, HAND);
        m.elbows[0].hold(0).to(.5f, ELBOW);
        m.elbows[1].hold(.54f).to(1.04f, ELBOW);
        return m;
    }

    // --- one person on their way ---

    private final Sitting way;
    private final Keys waist = new Keys(), yaw = new Keys(), hips = new Keys(), lean = new Keys(), tilt = new Keys(),
            fold = new Keys(), gaze = new Keys();
    private final Keys[] feet = {new Keys(), new Keys()}, knees, hands, elbows;
    private final float floor, sits, hung, stool;
    /** Where they sit down first, from their place; how high they stand on what they sit on; when they are in their place. */
    private final float aside, up, slid;
    private final int hops;
    /** When they set out, and when they are on their seat and their pouch is in its place. */
    final float start, end;
    final boolean pouch;

    /**
     * @param side  1 to get to a stool from the right, -1 from the left, 0 when there is no room beside it
     * @param from  where they stand, in table space
     * @param turn  how far they are turned to the left there
     * @param out   how far from their place the end of a bench is, 0 for a stool: they sit down there and move up
     * @param pouch whether they bring one along
     */
    SitDown(Sitting way, int side, Vector3f from, float turn, float out, boolean pouch) {
        this.way = way;
        this.pouch = pouch;
        floor = way.floor() ? Sitting.FLOOR : -1;
        aside = way.floor() ? 0 : side * out;
        up = side == 0 ? Math.max(0, from.y - floor) : 0;
        Move[] sides = MOVES.get(way.work());
        Move move = way.floor() ? sides[0] : side == 0 ? AMID : sides[side > 0 ? 0 : 1];
        Vector3f ground = new Vector3f(from).sub(aside, floor + up, 0);
        float begin = walk(move, ground, turn, 0), apart = apart(begin);
        // With the other foot first they may get there without crossing their legs.
        if (apart < APART) {
            begin = walk(move, ground, turn, 1);
            if (apart(begin) < apart) begin = walk(move, ground, turn, 0);
        }
        start = begin;
        for (var both : new Keys[][]{{waist, move.waist}, {yaw, move.yaw}, {hips, move.hips}, {lean, move.lean},
                {tilt, move.tilt}, {fold, move.fold}, {gaze, move.gaze}, {feet[0], move.feet[0]}, {feet[1], move.feet[1]}}) {
            both[0].then(both[1], PACE);
        }
        knees = scaled(move.knees);
        hands = scaled(move.hands);
        elbows = scaled(move.elbows);
        sits = move.end * PACE;
        hops = (int) Math.ceil(Math.abs(aside) / HOP);
        slid = sits + hops * TIME;
        hung = slid + (pouch ? HANG : 0);
        end = hung + (pouch ? HOME : 0);
        stool = way.floor() ? Float.NaN : move.stool >= 0 ? move.stool : room();
    }

    private static Keys[] scaled(Keys[] keys) {
        return new Keys[]{new Keys().then(keys[0], PACE), new Keys().then(keys[1], PACE) };
    }

    // The steps up to the seat: one foot after the other, both beside it in the end.
    private float walk(Move move, Vector3f from, float turn, int more) {
        for (Keys keys : new Keys[]{waist, yaw, feet[0], feet[1]}) keys.clear();
        Body stand = new Body(Posture.upright(PlayerReach.SCALE / 16), floor);
        Vector3f to = move.waist.first().of(stand, 0).setComponent(1, 0), corner = null;
        if (aside != 0 && from.z > 1.6f && Math.signum(aside) * from.x < AROUND) {
            corner = new Vector3f(Math.signum(aside) * AROUND, 0, Math.max(from.z, BACK));
        }
        var path = new Path(new Vector3f(from).setComponent(1, 0), corner, to);
        float far = path.length(), facing = move.yaw.first().of(stand, 0).x;
        turn = facing + wrapped(turn - facing);
        // Turning around takes steps as well.
        int steps = Math.max(2, 1 + (int) Math.ceil(Math.max(far / STRIDE - .05f, Math.abs(turn - facing) / TURN))) + more;
        // On a longer way they look where they go.
        float[] ahead = new float[steps + 1];
        ahead[0] = turn;
        for (int step = 1; step <= steps; step++) {
            float part = Math.min(1, (step - .45f) / (steps - 1));
            float there = path.heading(part - .5f / (steps - 1), part + .5f / (steps - 1));
            ahead[step] = far > 1.1f ? ahead[step - 1] + wrapped(there - ahead[step - 1]) : (turn + facing) / 2;
        }
        float begin = -(steps - 1) * BEAT - STEP;
        waist.to(begin, new Place(from.x, from.y, 12, from.z));
        yaw.to(begin, new Way(turn, 0, 0));
        for (int step = 1; step < steps; step++) {
            float time = -(steps - step) * BEAT, part = Math.min(1, (step - .45f) / (steps - 1));
            Vector3f at = path.at(part);
            waist.to(time, new Place(at.x, from.y * (1 - part), 11.7f, at.z));
            if (step < steps - 1 || steps == 2) yaw.to(time, new Way(Mth.lerp(steps == 2 ? .4f : 1, turn, ahead[step]), 0, 0));
        }
        for (int i = 0; i < 2; i++) {
            Vector3f hip = new Vector3f(1.9f - 3.8f * i, 0, 0).mul(stand.unit).rotateY(turn);
            feet[i].to(begin, new Place(from.x + hip.x, from.y, 1, from.z + hip.z));
        }
        for (int step = 1; step <= steps; step++) {
            int i = (steps - step) % 2 == 0 == move.rightLast ? 0 : 1;
            float lands = -(steps - step) * BEAT, part = Math.min(1, step / (float) (steps - 1));
            Vector3f hip = new Vector3f(1.9f - 3.8f * i, 0, 0).mul(stand.unit).rotateY(ahead[step]).add(path.at(part)),
                    last = feet[i].at(9, stand, i);
            Keys.At next = step >= steps - 1 ? move.feet[i].first() : new Place(hip.x, from.y * (1 - part), 1, hip.z);
            Vector3f there = next.of(stand, i);
            // It passes the other foot on its own side, not through it.
            Vector3f middle = new Vector3f(last).lerp(there, .5f), other = feet[1 - i].at(lands - STEP / 2, stand, 1 - i),
                    own = new Vector3f(1 - 2 * i, 0, 0).rotateY(yaw.at(lands - STEP / 2, stand, 0).x);
            middle.fma(Math.max(0, PASS - new Vector3f(middle).sub(other).dot(own)), own);
            feet[i].hold(lands - STEP).to(lands - STEP / 2, new Place(middle.x, Math.max(last.y, there.y) + .035f
                    + .05f * Math.min(1, last.distance(there)), 0, middle.z)).to(lands, next);
        }
        return begin;
    }

    /** How far the right foot is to the right of the left one at least while they walk. */
    private float apart(float begin) {
        Body stand = new Body(Posture.upright(PlayerReach.SCALE / 16), floor);
        float least = Float.MAX_VALUE;
        for (float t = begin; t <= 0; t += .05f) {
            Vector3f right = new Vector3f(1, 0, 0).rotateY(yaw.at(t, stand, 0).x);
            least = Math.min(least, feet[0].at(t, stand, 0).sub(feet[1].at(t, stand, 1)).dot(right));
        }
        return least;
    }

    private static float wrapped(float angle) {
        return (float) Math.IEEEremainder(angle, 2 * Math.PI);
    }

    // The stool comes out of the floor as soon as nobody stands there any more.
    private float room() {
        Body stand = new Body(Posture.upright(PlayerReach.SCALE / 16), floor);
        float free = start;
        for (float t = start; t < 0; t += .02f) {
            Vector3f at = waist.at(t, stand, 0);
            if (Math.abs(at.x) < .43f && at.z < 1.76f) free = t;
        }
        return Math.min(free, -GROW);
    }

    /** How much of the stool is there, 0..1. */
    float stool(float t) {
        return Float.isNaN(stool) ? 0 : Ease.smooth(t, stool, stool + GROW);
    }

    /** How far they have left the pose the game gives them, 0..1. */
    float begun(float t) {
        return Ease.smooth(t, start, start + .28f);
    }

    /** How far they have the size of a player: some mods make their people taller or smaller, which goes as they walk. */
    float sized(float t) {
        return Ease.smooth(t, start, Math.max(0, start + .28f));
    }

    /** How much of the shadow of somebody on their feet they still have, 0..1. */
    float shade(float t) {
        return 1 - Ease.smooth(t, .2f * sits, .8f * sits);
    }

    /** Whether they stand beside their seat, or have not even got there. */
    boolean stands(float t) {
        return t <= .12f;
    }

    /** How firmly the left hand holds the pouch, and how far that is on its way from the belt to its place, 0..1. */
    float holds(float t) {
        return pouch ? Ease.smooth(t, slid - GRAB, slid) * (1 - Ease.smooth(t, hung - .3f, hung)) : 0;
    }

    float carried(float t) {
        return pouch ? Ease.soft(t, slid, hung - .1f) : 1;
    }

    /** How near to the place of the pouch the left hand is while it does not hold it, 0..1. */
    float reaches(float t) {
        return pouch ? 1 - Ease.soft(t, hung, end) : 0;
    }

    /** @param seated the same person on their seat, as they are at this moment */
    Posture at(float t, Posture seated) {
        if (t >= sits) return aside == 0 ? seated : moved(seated, off(t));
        Body body = new Body(seated, floor);
        float unit = body.unit, done = Ease.smooth(t, sits - 1, sits);
        body.waist.set(waist.heavy(t, .09f, body));
        float turn = yaw.heavy(t, .1f, body).x, hip = turn + hips.heavy(t, .1f, body).x;
        body.yaw.rotationY(turn);
        body.pelvis.rotationY(hip);
        Quaternionf chest = new Quaternionf().rotationY(turn).rotateX(-lean.heavy(t, .1f, body).x).rotateZ(-tilt.heavy(t, .1f,
                body).x).slerp(seated.torso().turn(), done);
        body.torso = new Torso(body.waist, chest, unit);
        float folded = fold.heavy(t, .1f, body).x;
        for (int i = 0; i < 2; i++) body.feet[i].set(feet[i].at(t, body, i));
        for (int i = 0; i < 2; i++) {
            Vector3f joint = new Vector3f(1.9f - 3.8f * i, -1, 0).lerp(way.work()[i].hip(), folded).mul(unit);
            joint = body.pelvis.transform(joint).lerp(new Vector3f(seated.legs()[i].start()).sub(seated.torso().waist()), done)
                    .add(body.waist);
            body.legs[i] = Limb.bent(joint, Limb.within(joint, body.feet[i], unit), knees[i].at(t, body, i), unit);
        }
        Vector3f[] hand = {hands[0].at(t, body, 0), hands[1].at(t, body, 1) }, elbow = new Vector3f[2];
        for (int i = 0; i < 2; i++) {
            // An arm on its way down straightens softly, like a leg.
            Vector3f shoulder = body.torso.shoulder(1 - 2 * i, 6, hand[i]);
            hand[i] = new Vector3f(Limb.within(shoulder, hand[i], unit)).lerp(hand[i], done);
            elbow[i] = elbows[i].around(t, new Vector3f(hand[i]).sub(shoulder), body, i);
        }
        // The eyes are on what is next, and no neck turns further than it can.
        Vector3f sight = gaze.heavy(t, .1f, body).sub(body.torso.neck()).sub(0, 4 * unit, 0);
        float look = (float) Math.atan2(sight.x, -sight.z), down = (float) Math.atan2(-sight.y, Math.hypot(sight.x, sight.z));
        look = Math.clamp(wrapped(look + turn), -.95f, .95f) - turn;
        down = .62f * (float) Math.tanh(down / .62f);
        look += wrapped(seated.look() - look) * done;
        down = Mth.lerp(done, down, seated.pitch());
        // Back into the table space, whose floor is lower.
        return moved(new Posture(new Torso(body.waist, chest, unit), Mth.lerp(done, hip, seated.hips()), hand[0], hand[1], elbow[0],
                elbow[1], body.legs, down, look), off(t).add(0, floor, 0));
    }

    // On a bench they move up little by little, and one who stands on it comes down as they sit.
    private Vector3f off(float t) {
        float on = Math.clamp((t - sits) / TIME, 0, hops), hop = on - (float) Math.floor(on);
        float left = hops == 0 ? 0 : 1 - ((float) Math.floor(on) + Ease.soft(hop, 0, 1)) / hops;
        return new Vector3f(aside * left, LIFT * Mth.square(Mth.sin(hop * Mth.PI)) + up * (1 - Ease.smooth(t, 0, .7f * sits)), 0);
    }

    private static Posture moved(Posture p, Vector3f way) {
        Limb[] legs = {moved(p.legs()[0], way), moved(p.legs()[1], way) };
        return new Posture(new Torso(new Vector3f(p.torso().waist()).add(way), p.torso().turn(), p.torso().unit()), p.hips(),
                new Vector3f(p.right()).add(way), new Vector3f(p.left()).add(way), p.rightElbow(), p.leftElbow(), legs, p.pitch(),
                p.look(), p.lifted());
    }

    private static Limb moved(Limb limb, Vector3f way) {
        return new Limb(new Vector3f(limb.start()).add(way), new Vector3f(limb.joint()).add(way), new Vector3f(limb.end()).add(way),
                limb.out());
    }

    /** The way to a seat, around the end of a bench when that has a corner. */
    private record Path(Vector3f from, @Nullable Vector3f corner, Vector3f to) {
        private float first() {
            return corner == null ? 0 : from.distance(corner);
        }

        float length() {
            return corner == null ? from.distance(to) : first() + corner.distance(to);
        }

        Vector3f at(float part) {
            if (corner == null) return new Vector3f(from).lerp(to, part);
            float gone = part * length(), first = first();
            return gone < first ? new Vector3f(from).lerp(corner, gone / first)
                    : new Vector3f(corner).lerp(to, (gone - first) / corner.distance(to));
        }

        /** How far one who walks between these parts of it is turned to the left. */
        float heading(float a, float b) {
            Vector3f way = at(Math.min(1, b)).sub(at(Math.max(0, a)));
            return (float) Math.atan2(-way.x, -way.z);
        }
    }
}
