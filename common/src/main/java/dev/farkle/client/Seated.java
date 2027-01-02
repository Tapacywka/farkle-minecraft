package dev.farkle.client;

import org.jspecify.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Somebody at a table from one frame to the next: the way they sit, what their hands do, and everything that moves with that. */
final class Seated {
    /** It takes this long until the hands are at the table when there is something to do, and to sit back afterwards. */
    static final int START = Tempo.ms(640), SETTLE = Tempo.ms(1250);
    /** What an arm has to go around: the top of the table or the floor, the board, and the frame of that. */
    private static final List<Box> TABLE = List.of(box(-1, -.25f, -1, 1, -.125f, 1), box(-.906f, -.125f, -.906f, .906f, 0, .906f),
            box(-.906f, 0, .78f, .906f, .0625f, .906f), box(.78f, 0, -.906f, .906f, .0625f, .78f),
            box(-.906f, 0, -.906f, -.78f, .0625f, .78f));
    private static final List<Box> FLOOR = List.of(box(-3, -1, -3, 3, -.125f, 3), TABLE.get(1), TABLE.get(2), TABLE.get(3),
            TABLE.get(4));
    /** The cup of its owner while nobody holds it, with some room before it. */
    private static final Box STANDING = Box.between(new Vector3f(CupThrow.REST).sub(CupThrow.HALF).sub(.1f, 0, .1f),
            new Vector3f(CupThrow.REST).add(CupThrow.HALF));
    /** So much worse than anything else it is to knock over the cup. */
    private static final float FULL = 3;
    /** So far the hips turn with the shoulders, on a stool and on the floor. */
    private static final float SWIVEL = .45f, SHIFT = .25f;
    /** A neck turns this far without effort, and only that much further. */
    private static final float NECK = .7f, STIFF = .45f;
    private static final float CHIN = .7f;
    /** This much of their way to sit people keep during a move. */
    static final float MANNER = .4f;
    /** So many pixels at most a hand goes aside to touch a cup better. */
    private static final float FIRM = 2.5f;
    /** From where on a hand gives way to its own shoulder, how softly, and how far in front of that it passes, in pixels. */
    private static final float ROOM = 6.5f, SOFT = 3, PASS = 17;

    final Sitting way;
    private final float unit, person;
    private final Poise poise = new Poise();
    /** 1 = with nothing to do. */
    private final Glide ease = new Glide(1);
    /** How far the hands have gone aside to touch the cup, the right one first. */
    private final Vector3f[] grasp = {new Vector3f(), new Vector3f()};
    /** 1 = leans on this hand, the right one first. */
    private final Spring[] free = {new Spring(10 * Tempo.SPEED), new Spring(10 * Tempo.SPEED)};
    private final Elbow[] elbows = {new Elbow(), new Elbow()};
    private @Nullable Feeling feeling;
    private @Nullable Acting acting;

    Seated(Sitting way, float unit, float person) {
        this.way = way;
        this.unit = unit;
        this.person = person;
    }

    /** What is there for the arms of somebody who sits like this to go around, apart from themselves. */
    static List<Box> around(Sitting way) {
        return way.floor() ? FLOOR : TABLE;
    }

    private static Box box(float x, float y, float z, float toX, float toY, float toZ) {
        return Box.between(new Vector3f(x, y, z), new Vector3f(toX, toY, toZ));
    }

    /** The same while they show what they feel, or with null for nothing. */
    Posture at(Handwork playing, @Nullable Feeling shows, float seconds, long now) {
        Posture p = at(playing, seconds, now);
        if (shows == null || now < shows.start || shows.over(now)) {
            feeling = null;
            return p;
        }
        if (feeling != shows) acting = new Acting(shows.act, person, shows.path);
        feeling = shows;
        return acting.play(p, shows.time(now), shows.share(now), Math.min(seconds, .35f), now);
    }

    /** @param seconds since it was asked last */
    Posture at(Handwork playing, float seconds, long now) {
        if (playing != null) playing.sit(way);
        ease.go(playing == null ? 1 : 0, playing == null ? SETTLE : START, now);
        release(playing, seconds, now);
        long soon = now + Poise.LEAD;
        Poise.Aim here = aim(playing, now), later = aim(playing, soon);
        later.right().add(lean(0, now, Poise.LEAD));
        later.left().add(lean(1, now, Poise.LEAD));
        Torso.Working back = Torso.working(way, unit, later, hips(soon), 1 - ease.at(soon));
        later = later.rising(back.rise());
        float[] turns = arms(playing, back.body(), later, soon);
        poise.step(here, aim(playing, now + Poise.GLANCE), later, back.body().turn(), turns[2], seconds);
        Torso torso = new Torso(way.waist(unit, poise.rise()), poise.turn(), unit);
        Matrix4f cup = playing == null ? null : playing.cup(now);
        Vector3f[] hands = {poise.right().add(lean(0, now, 0)), poise.left().add(lean(1, now, 0))}, outs = new Vector3f[2];
        for (int i = 0; i < 2; i++) {
            int side = 1 - 2 * i;
            outs[i] = elbows[i].step(along(torso, side, new Vector3f(hands[i]).add(grasp[i])), turns[i], seconds,
                    beyond(torso, side, hands[i]));
            Vector3f aside = cup == null ? new Vector3f() : grasp(torso, side, hands[i], outs[i], cup, playing.cycleTime(now),
                    i == 0 ? here.holdRight() : here.holdLeft());
            hands[i].add(grasp[i].lerp(aside, 1 - (float) Math.exp(-seconds * Tempo.SPEED / .06f)));
            // No hand goes through the shoulder it hangs on: it passes before that.
            float close = Math.max(0, 1 - (float) Math.hypot(torso.shoulder(side, 6).distance(hands[i]) / unit, SOFT) / ROOM);
            hands[i].add(0, -5 * unit * close * close, -PASS * unit * close * close);
        }
        return posture(torso, hands[0], hands[1], outs[0], outs[1], poise.lean(), poise.pitch(), poise.look(), poise.chin(),
                poise.rise(), now);
    }

    private static Vector3f along(Torso torso, int side, Vector3f hand) {
        return new Vector3f(hand).sub(torso.shoulder(side, 6, hand)).normalize();
    }

    private Posture posture(Torso torso, Vector3f right, Vector3f left, Vector3f rightElbow, Vector3f leftElbow, float lean,
                            float pitch, float look, float chin, float rise, long now) {
        float base = hips(now), hips = base + (way.floor() ? SHIFT : SWIVEL) * (torso.yaw() - base);
        // The eyes stay on the dice while the back bends further than usual.
        float bow = pitch + .45f * Math.max(0, torso.bend() - Math.abs(lean)) - chin;
        float aside = look + torso.yaw(), most = Math.abs(aside);
        if (most > NECK) look += Math.signum(aside) * (NECK + STIFF * (float) Math.tanh((most - NECK) / STIFF) - most);
        return new Posture(torso, hips, right, left, rightElbow, leftElbow, legs(rise, hips, now), bow, look);
    }

    // How far a hand has to go aside so that the arm touches the cup as it really comes to it.
    private Vector3f grasp(Torso torso, int side, Vector3f hand, Vector3f out, Matrix4f cup, float t, float hold) {
        if (hold <= 0) return new Vector3f();
        Box arm = Posture.arm(torso, side, 6, new Vector3f(hand).add(grasp[side > 0 ? 0 : 1]), out).boxes(Posture.ARM, unit)[1];
        Vector3f way = Grip.touch(cup, CupThrow.HALF, new Matrix3f(arm.x(), arm.y(), arm.z()), PlayerReach.hold(cup, side < 0, t),
                Posture.ARM / 2 * unit).fma(-Limb.PAST * unit, arm.y()).sub(PlayerReach.touch(cup, side < 0, t)).mul(hold);
        return way.length() > FIRM * unit ? way.normalize(FIRM * unit) : way;
    }

    // --- the legs ---

    private float hips(long now) {
        return way.turn() * (MANNER + (1 - MANNER) * ease.at(now)) + .02f * Idle.sway(person, now);
    }

    private Limb[] legs(float rise, float hips, long now) {
        float rest = ease.at(now);
        return way.legs(unit, rest, rise, hips, Idle.foot(person, now) * rest);
    }

    // --- the hands ---

    /** What the hands, the back and the head are meant to do at this moment, as if they weighed nothing. */
    Poise.Aim aim(Handwork playing, long now) {
        float rest = ease.at(now);
        Poise.Aim work = rest >= 1 ? null : PlayerReach.aim(playing, way, person, now);
        if (rest <= 0) return work;
        Limb[] legs = legs(0, hips(now), now);
        float breath = Idle.breath(person, now);
        float[] eyes = Idle.glance(person, now);
        Vector3f right = Sitting.place(way.idle()[0], legs, unit), left = Sitting.place(way.idle()[1], legs, unit);
        right.y += .8f * unit * Idle.hand(person, now);
        Poise.Aim idle = new Poise.Aim(right, left, 0, 0, way.lean() + .012f * breath + .012f * Idle.sway(person, now + 900),
                way.bow() + .022f * breath + .3f * (1 - eyes[1]) - .08f, .62f * eyes[0], 0);
        if (work == null) return idle;
        return new Poise.Aim(between(work.right(), right, rest), between(work.left(), left, rest), work.holdRight() * (1 - rest),
                work.holdLeft() * (1 - rest), mix(work.lean(), idle.lean(), rest), mix(work.pitch(), idle.pitch(), rest),
                mix(work.look(), idle.look(), rest), work.rise() * (1 - rest));
    }

    // How far a hand goes aside to be leaned on, the right one first.
    private Vector3f lean(int hand, long now, int ahead) {
        return PlayerReach.support(hand == 1).sub(way.ready(hand == 1))
                .mul(free[hand].after(ahead / 1000f) * (1 - ease.at(now + ahead)));
    }

    // Whoever bends far over the table leans on the hand that has nothing to do, now and in the next moment.
    private void release(Handwork playing, float seconds, long now) {
        float bend = new Torso(new Vector3f(), poise.turn(), unit).bend(),
                far = 1 - (1 - Ease.smooth((bend - .3f) / .35f)) * (1 - Ease.smooth(poise.rise() / .8f));
        for (int i = 0; i < 2; i++) {
            boolean idle = playing != null;
            for (int ahead = 0; ahead <= Poise.LEAD && idle; ahead += Poise.LEAD) {
                Poise.Aim aim = PlayerReach.aim(playing, way, person, now + ahead);
                idle = way.ready(i == 1).distance(i == 0 ? aim.right() : aim.left()) < .002f;
            }
            free[i].step(idle ? far : 0, Math.min(seconds, .35f));
        }
    }

    private static float mix(float a, float b, float way) {
        return a + (b - a) * way;
    }

    // A hand comes up to the table around its edge.
    private static Vector3f between(Vector3f a, Vector3f b, float way) {
        float over = Math.min(1.4f, 2.2f * a.distance(b)) * way * (1 - way);
        return new Vector3f(a).lerp(b, way).add(0, .42f * over, .14f * over);
    }

    // --- the back and the elbows ---

    // How far both elbows have to turn and the chin has to be lifted so that the arms pass by everything that is there.
    private float[] arms(Handwork playing, Torso torso, Poise.Aim aim, long now) {
        Posture body = posture(torso, aim.right(), aim.left(), null, null, aim.lean(), aim.pitch(), aim.look(), poise.chin(),
                aim.rise(), now);
        Matrix4f cup = playing == null ? null : playing.cup(now);
        List<Box> around = new ArrayList<>(around(way));
        if (cup == null && playing != null && playing.besideCup()) around.add(STANDING);
        around.add(Posture.head(torso.neck(), body.head(), unit));
        for (Limb leg : body.legs()) around.addAll(List.of(leg.boxes(4, unit)));
        Box chest = body.chest(), held = cup == null ? null : of(cup);
        float[] turns = new float[3];
        Box[][] halves = new Box[2][];
        for (int i = 0; i < 2; i++) {
            int side = 1 - 2 * i;
            Vector3f hand = i == 0 ? aim.right() : aim.left(), to = along(torso, side, hand);
            // Wherever the elbow goes, the arm stays within a ball around its middle.
            Vector3f shoulder = torso.shoulder(side, 6, hand), middle = new Vector3f(shoulder).lerp(hand, .5f);
            float ball = Math.max(shoulder.distance(hand) / 2, Limb.HALF * unit) + (2 * Limb.THICK + Limb.PAST) * unit;
            List<Box> near = around.stream().filter(box -> box.meets(middle, ball)).toList();
            turns[i] = elbows[i].best(to, (out, most) -> {
                Limb limb = Limb.bent(shoulder, hand, out, unit);
                Box[] arm = limb.boxes(Posture.ARM, unit);
                // An elbow at ease hangs.
                float pain = .5f * (1 + out.y) + Anatomy.effort(torso, side, limb);
                if (pain >= most) return pain;
                pain += pain(arm[1].depth(chest)) + .3f * pain(arm[0].depth(chest));
                if (held != null) pain += .3f * pain(arm[1].depth(held)) + pain(arm[0].depth(held));
                for (Box box : near) {
                    if (pain >= most) return pain;
                    for (Box half : arm) pain += (box == STANDING ? FULL : 1) * pain(half.depth(box));
                }
                return pain;
            }, beyond(torso, side, hand));
            halves[i] = Posture.arm(torso, side, 6, hand, elbows[i].turned(to, turns[i])).boxes(Posture.ARM, unit);
            around.addAll(List.of(halves[i])); // the left arm goes around the right one
        }
        float least = Float.POSITIVE_INFINITY;
        for (float chin = 0; chin <= CHIN; chin += CHIN / 14) {
            Box head = Posture.head(torso.neck(), Posture.head(body.pitch() + poise.chin() - chin, body.look()), unit);
            float pain = chin * chin;
            if (pain >= least) break;
            for (Box[] arm : halves) for (Box half : arm) pain += pain(head.depth(half));
            if (pain < least) {
                least = pain;
                turns[2] = chin;
            }
        }
        return turns;
    }

    private static Elbow.Says beyond(Torso torso, int side, Vector3f hand) {
        Vector3f shoulder = torso.shoulder(side, 6, hand);
        return out -> Anatomy.beyond(torso, side, Limb.bent(shoulder, hand, out, torso.unit()));
    }

    static Box of(Matrix4f cup) {
        return new Box(cup.getTranslation(new Vector3f()), cup.transformDirection(new Vector3f(1, 0, 0)),
                cup.transformDirection(new Vector3f(0, 1, 0)), cup.transformDirection(new Vector3f(0, 0, 1)), CupThrow.HALF);
    }

    private float pain(float depth) {
        float pixels = depth / unit;
        return 6 * pixels * pixels;
    }
}
