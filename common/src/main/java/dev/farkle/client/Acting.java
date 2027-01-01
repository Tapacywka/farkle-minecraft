package dev.farkle.client;

import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Somebody plays an act on top of the way they sit. The back, the head and the hands are heavy: they set out and arrive like
 * something that muscles move, and everything else follows them.
 */
final class Acting {
    /** From the shoulder to the palm of an arm that cannot be folded further, in pixels: flesh is in the way. */
    private static final float FOLDED = 2 * Limb.HALF * (float) Math.cos(Math.toRadians(138) / 2);
    /** From where on an arm gets straight softly, how long it is then at most, and how softly it folds. */
    private static final float FREE = 8.9f, MOST = 9.86f, SOFT = .55f;
    /** So far a shoulder comes after a hand that is almost out of reach. */
    private static final float GIVE = 2.2f;
    /** In this time, at the pace 1, the elbows go over to the act and back, and everything else does. */
    private static final float ELBOWS = .6f, REST = .3f;

    /** Follows a goal like something with a mass on a muscle. */
    private static final class Mass {
        private static final float STEP = .002f;
        private final Vector3f at = new Vector3f(), speed = new Vector3f();
        private final float firm, damping;
        private boolean started;

        /** @param damping 1 does not swing at all */
        Mass(double firm, double damping) {
            this.firm = (float) firm;
            this.damping = (float) damping;
        }

        Vector3f to(Vector3f goal, float seconds) {
            if (!started) at.set(goal);
            started = true;
            for (float left = seconds; left > 1e-6f; left -= STEP) {
                float dt = Math.min(STEP, left);
                float pull = dt * firm * firm;
                speed.add(pull * (goal.x - at.x), pull * (goal.y - at.y), pull * (goal.z - at.z))
                        .mul(1 / (1 + 2 * damping * firm * dt));
                at.fma(dt, speed);
            }
            return new Vector3f(at);
        }

        /** How much earlier it has to know its goal to be there in time. */
        float lead() {
            return 2 * damping / firm;
        }
    }

    /** One moment before the elbows have a place. All arrays have the right one first. */
    record Moment(Posture idle, Torso torso, Vector3f[] shoulders, Vector3f[] hands, Limb[] legs, float pitch, float look,
                  float t) {
    }

    final Act act;
    private final float person;
    private final @Nullable ElbowPath path;
    private final Mass back = new Mass(17, .78), head = new Mass(20, .7), waist = new Mass(15, .85), shrug = new Mass(20, .7);
    private final Mass[] hands = {new Mass(34, .8), new Mass(34, .8)};
    /** How high the arms are, 0..1. */
    private final float[] up = new float[2];
    /** How far the elbows of the act are turned from those without it. */
    private final float[] turned = new float[2];
    /** Something else has come up already. */
    private boolean leaves;

    /** @param path that of the elbows, or null for an act without hands */
    Acting(Act act, float person, @Nullable ElbowPath path) {
        this.act = act;
        this.person = person;
        this.path = path;
    }

    private static Vector3f log(Quaternionf q) {
        float side = q.w < 0 ? -1 : 1, sin = (float) Math.sqrt(q.x * q.x + q.y * q.y + q.z * q.z);
        float angle = 2 * (float) Math.atan2(sin, side * q.w);
        return new Vector3f(q.x, q.y, q.z).mul(side * (sin < 1e-6f ? 2 : angle / sin));
    }

    private static Quaternionf exp(Vector3f v) {
        float angle = v.length();
        return angle < 1e-6f ? new Quaternionf() : new Quaternionf().rotationAxis(angle, new Vector3f(v).div(angle));
    }

    /** A point as the trunk sees it, in pixels from the waist. */
    static Vector3f local(Torso torso, Vector3f at) {
        return torso.turn().transformInverse(new Vector3f(at).sub(torso.waist())).div(torso.unit());
    }

    private static Vector3f world(Torso torso, Vector3f at) {
        return torso.turn().transform(new Vector3f(at).mul(torso.unit())).add(torso.waist());
    }

    /** The span an arm really has for one that is asked for, both in pixels. */
    private static float fits(float span) {
        if (span > FREE) return FREE + (MOST - FREE) * (1 - (float) Math.exp((FREE - span) / (MOST - FREE)));
        return FOLDED + SOFT * (float) Math.log1p(Math.exp((span - FOLDED) / SOFT));
    }

    /**
     * @param p       how they sit without the act
     * @param t       seconds of the act at its own pace
     * @param seconds since the last moment
     */
    Moment at(Posture p, float t, float seconds, long now) {
        float unit = p.torso().unit(), own = seconds * Tempo.SPEED;
        // The side of a raised arm gets longer, and whoever bends far pushes the hips back to keep their balance.
        Quaternionf goal = act.back(p.torso().turn(), t + back.lead())
                .premul(new Quaternionf().rotationZ(.06f * (up[0] - up[1])));
        Torso torso = new Torso(new Vector3f(), exp(back.to(log(goal), own)), unit);
        float bend = torso.turn().transformPositiveY(new Vector3f()).z - p.torso().turn().transformPositiveY(new Vector3f()).z;
        Vector3f off = waist.to(act.waist(t + waist.lead()).add(0, 0, -.9f * bend), own).mul(unit);
        torso = new Torso(new Vector3f(off).add(p.torso().waist()), torso.turn(), unit);
        // A head stays behind for a moment when the back sets out below it, and goes on when that stops.
        float soon = t + head.lead();
        Vector3f eyes = head.to(new Vector3f(act.pitch(p.pitch(), soon), act.look(p.look(), soon), 0), own);
        float pitch = eyes.x + Math.clamp(.03f * back.speed.x, -.14f, .14f);
        float look = eyes.y + Math.clamp(.02f * back.speed.y, -.1f, .1f);
        Limb[] legs = new Limb[2];
        for (int i = 0; i < 2; i++) {
            Limb leg = p.legs()[i];
            Vector3f hip = new Vector3f(leg.start()).add(off), foot = new Vector3f(leg.end()).fma(unit, act.foot(i, t));
            legs[i] = Limb.bent(hip, Limb.within(hip, foot, unit), leg.out(), unit);
        }
        var live = new Act.Live(torso, Posture.head(pitch, look), legs);
        float lift = shrug.to(new Vector3f(act.shrug(t + shrug.lead()), 0, 0), own).x;
        Vector3f[] palms = new Vector3f[2], shoulders = new Vector3f[2];
        for (int i = 0; i < 2; i++) {
            Vector3f rest = new Vector3f(i == 0 ? p.right() : p.left());
            // Nobody taps with their fingers out of boredom when they feel something.
            if (i == 0 && act.handy()) {
                rest.y -= .8f * unit * Idle.hand(person, now) * Ease.smooth(t, -.12f, .12f)
                        * (1 - Ease.smooth(t, act.length - .3f, act.length));
            }
            Vector3f there = local(torso, act.hand(i, rest, live, t + hands[i].lead()));
            Vector3f hand = world(torso, hands[i].to(there, own).add(0, lift, 0))
                    .lerp(act.hand(i, rest, live, t), act.firm(i, t));
            up[i] = Ease.smooth(local(torso, hand).y, 9, 18);
            // The whole shoulder comes up with the arm, and after a hand that is almost out of reach.
            int side = 1 - 2 * i;
            Vector3f shoulder = torso.shoulder(side, 6).add(torso.turn()
                    .transform(new Vector3f(-side * .5f * up[i], 1.3f * up[i] + lift, 0).mul(unit)));
            Vector3f reach = new Vector3f(hand).sub(shoulder);
            float span = reach.length() / unit, fits = fits(span);
            shoulders[i] = shoulder.fma(Math.clamp(span - fits, 0, GIVE) / span, reach);
            palms[i] = new Vector3f(shoulder).fma(fits / span, reach);
        }
        return new Moment(p, torso, shoulders, palms, legs, pitch, look, t);
    }

    /**
     * The whole body at this moment.
     *
     * @param share how much of the act is left when something else has come up, 0..1
     */
    Posture play(Posture p, float t, float share, float seconds, long now) {
        Moment m = at(p, t, seconds, now);
        float all = share * Ease.smooth(t, 0, REST) * (1 - Ease.smooth(t, act.length - REST, act.length));
        float elbows = share * Ease.smooth(t, 0, ELBOWS) * (1 - Ease.smooth(t, act.length - ELBOWS, act.length));
        float unit = p.torso().unit();
        Torso torso = new Torso(new Vector3f(p.torso().waist()).lerp(m.torso.waist(), all),
                new Quaternionf(p.torso().turn()).slerp(m.torso.turn(), all), unit);
        Limb[] legs = new Limb[2];
        Vector3f[] palms = new Vector3f[2], lifted = new Vector3f[2], outs = new Vector3f[2];
        for (int i = 0; i < 2; i++) {
            Limb a = p.legs()[i], b = m.legs[i];
            legs[i] = Limb.bent(new Vector3f(a.start()).lerp(b.start(), all), new Vector3f(a.end()).lerp(b.end(), all), a.out(),
                    unit);
            int side = 1 - 2 * i;
            Vector3f idle = i == 0 ? p.right() : p.left(), out = i == 0 ? p.rightElbow() : p.leftElbow();
            // Without a part in the act they stay on whatever they hold.
            palms[i] = new Vector3f(idle).lerp(act.handy() ? m.hands[i] : idle, all);
            Vector3f before = p.lifted() == null ? new Vector3f() : p.lifted()[i];
            lifted[i] = new Vector3f(before).lerp(new Vector3f(m.shoulders[i]).sub(m.torso.shoulder(side, 6, m.hands[i])), all);
            Way way = share == 1 ? null
                    : new Way(torso, side, torso.shoulder(side, 6).add(lifted[i]), m.hands[i], idle, 1 - all);
            if (way != null) palms[i] = way.hand();
            Vector3f to = new Vector3f(palms[i]).sub(torso.shoulder(side, 6, palms[i])).sub(lifted[i]).normalize();
            outs[i] = square(way == null ? out : way.back(out), to);
            if (path == null) continue;
            Vector3f wanted = torso.turn().transform(path.at(i, t));
            wanted = square(way == null ? wanted : way.on(wanted), to);
            float angle = outs[i].angleSigned(wanted, to);
            // On its way to the act and back an elbow keeps to one side. In between a whole turn makes no difference.
            if (elbows < 1 && (share == 1 || leaves)) {
                angle += Math.round((turned[i] - angle) / (2 * Math.PI)) * 2 * (float) Math.PI;
            }
            turned[i] = angle;
            outs[i].rotateAxis(angle * elbows, to.x, to.y, to.z);
        }
        leaves = share < 1;
        return new Posture(torso, p.hips(), palms[0], palms[1], outs[0], outs[1], legs,
                p.pitch() + (m.pitch - p.pitch()) * all, p.look() + (m.look - p.look()) * all, lifted);
    }

    /** The way of a hand that is needed elsewhere: around its shoulder, outside and before the body. The elbow goes along. */
    private static final class Way {
        private final Vector3f shoulder, from, to, near, far, here;
        private final float length;

        Way(Torso torso, int side, Vector3f shoulder, Vector3f start, Vector3f end, float way) {
            this.shoulder = shoulder;
            from = new Vector3f(start).sub(shoulder);
            to = new Vector3f(end).sub(shoulder);
            length = from.length() + (to.length() - from.length()) * way;
            from.normalize();
            to.normalize();
            // The further apart they are, the more it matters where the body is.
            Vector3f middle = torso.turn().transform(new Vector3f(side * .7f, .3f, -.6f)).mul(.75f * (1 - from.dot(to))).add(from)
                    .add(to).normalize();
            near = turned(from, middle, way);
            far = turned(middle, to, way);
            here = turned(near, far, way);
        }

        private static Vector3f turned(Vector3f a, Vector3f b, float way) {
            return new Vector3f(a).rotate(new Quaternionf().slerp(new Quaternionf().rotationTo(a, b), way));
        }

        Vector3f hand() {
            return new Vector3f(here).mul(length).add(shoulder);
        }

        private Vector3f along(Vector3f out, Vector3f a, Vector3f b) {
            return square(out, a).rotate(new Quaternionf().rotationTo(a, b)).rotate(new Quaternionf().rotationTo(b, here));
        }

        /** Where an elbow that has come along from the beginning points. */
        Vector3f on(Vector3f out) {
            return along(out, from, near);
        }

        /** The same from the end. */
        Vector3f back(Vector3f out) {
            return along(out, to, far);
        }
    }

    static Vector3f square(Vector3f v, Vector3f to) {
        Vector3f out = new Vector3f(v);
        return out.fma(-out.dot(to), to).normalize();
    }
}
