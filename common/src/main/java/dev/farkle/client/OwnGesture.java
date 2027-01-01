package dev.farkle.client;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * What the viewer's own hands show of a feeling. Nobody sees their own face or the back of their own head, so these are moves
 * that stay before the eyes. They begin and end wherever the hands are, see OwnArms.
 */
final class OwnGesture {
    private static final int RIGHT = 0, LEFT = 1;
    /** A movement to and fro begins and ends within this time. */
    private static final float EDGE = .12f;

    /** The eyes of the viewer in table space, and how far down they look, in radians. */
    record Eyes(Vector3f at, float down) {
        /** A place to the right of the middle of the picture, above it and ahead. */
        Vector3f before(Vector3f place) {
            return new Vector3f(place.x, place.y, -place.z).rotateX(-down).add(at);
        }
    }

    /** A hand and the elbow it comes from, both mirrored for the left one. Seen ones go along with the eyes. */
    private record Key(float time, Vector3f fist, Vector3f elbow, boolean seen) {
        Vector3f at(Vector3f place, int side, Eyes eyes) {
            Vector3f at = new Vector3f(side == LEFT ? -place.x : place.x, place.y, place.z);
            return seen ? eyes.before(at) : at;
        }
    }

    private record Beat(float from, float to, float rate, Vector3f far) {
    }

    final float length;
    private final List<List<Key>> keys = List.of(new ArrayList<>(), new ArrayList<>());
    private final List<List<Beat>> beats = List.of(new ArrayList<>(), new ArrayList<>());
    final List<Act.Sound> sounds = new ArrayList<>();

    private OwnGesture(double length) {
        this.length = (float) length;
    }

    private static Vector3f at(double x, double y, double z) {
        return new Vector3f((float) x, (float) y, (float) z);
    }

    private OwnGesture seen(int side, double time, Vector3f fist, Vector3f elbow) {
        keys.get(side).add(new Key((float) time, fist, elbow, true));
        return this;
    }

    private OwnGesture table(int side, double time, Vector3f fist, Vector3f elbow) {
        keys.get(side).add(new Key((float) time, fist, elbow, false));
        return this;
    }

    private OwnGesture bothSeen(double time, Vector3f fist, Vector3f elbow) {
        return seen(RIGHT, time, fist, elbow).seen(LEFT, time + .03, fist, elbow);
    }

    private OwnGesture bothOnTable(double time, Vector3f fist, Vector3f elbow) {
        return table(RIGHT, time, fist, elbow).table(LEFT, time + .02, fist, elbow);
    }

    /** Goes there and back again and again. */
    private OwnGesture beat(int side, double from, double to, double rate, double x, double y, double z) {
        beats.get(side).add(new Beat((float) from, (float) to, (float) rate, at(x, y, z)));
        return this;
    }

    private OwnGesture sound(String name, double volume, double... times) {
        for (double time : times) sounds.add(new Act.Sound((float) time, name, (float) volume));
        return this;
    }

    /** This arm at this moment, in table space, or null when the gesture does without it. */
    @Nullable Matrix4f arm(boolean useLeft, float time, Eyes eyes) {
        int side = useLeft ? LEFT : RIGHT;
        List<Key> all = keys.get(side);
        if (all.isEmpty()) return null;
        int i = 0;
        while (i < all.size() - 2 && time >= all.get(i + 1).time) i++;
        Key a = all.get(i), b = all.get(Math.min(i + 1, all.size() - 1));
        float way = a == b ? 0 : Ease.soft(time, a.time, b.time);
        Vector3f fist = a.at(a.fist, side, eyes).lerp(b.at(b.fist, side, eyes), way),
                elbow = a.at(a.elbow, side, eyes).lerp(b.at(b.elbow, side, eyes), way);
        for (Beat beat : beats.get(side)) {
            if (time <= beat.from || time >= beat.to) continue;
            float much = Ease.soft(time, beat.from, beat.from + EDGE) * (1 - Ease.soft(time, beat.to - EDGE, beat.to));
            fist.fma(much * .5f * (1 - (float) Math.cos(2 * Math.PI * beat.rate * (time - beat.from))), beat.far);
        }
        return CupThrow.reach(fist, new Vector3f(fist).sub(elbow).normalize(), useLeft);
    }

    // --- all of them: places before the eyes go right, up and ahead, those on the table are in table space ---

    private static final Vector3f SIDE = at(.78, .55, 1.62);
    /** Where the hands wait for the dice, see PickingHands: whatever they show in between ends there. */
    private static final Vector3f HOME = at(.54, .183, .85);

    /** A very good throw: the fist comes up and is pulled down. */
    static final OwnGesture YES = new OwnGesture(2)
            .seen(RIGHT, 0, at(.36, -.3, .64), at(.46, -.84, .3)).seen(RIGHT, .36, at(.2, .05, .68), at(.36, -.6, .44))
            .seen(RIGHT, .42, at(.2, .05, .68), at(.36, -.6, .44)).seen(RIGHT, .64, at(.23, -.16, .58), at(.42, -.72, .24))
            .seen(RIGHT, 1.45, at(.24, -.17, .58), at(.42, -.73, .24)).table(RIGHT, 2, HOME, SIDE)
            .beat(RIGHT, .68, 1.45, 2.6, 0, .04, .012);

    /** A good one: knocks on the table. */
    static final OwnGesture KNOCK = new OwnGesture(1.6)
            .table(RIGHT, 0, at(.54, .2, .87), SIDE).table(RIGHT, .3, at(.5, .12, .84), SIDE).table(RIGHT, 1.35, at(.5, .12, .84), SIDE)
            .table(RIGHT, 1.6, HOME, SIDE).beat(RIGHT, .3, 1.3, 3, 0, .15, .03).sound("down", .14, .63, .97, 1.3);

    /** Little is lost: the hands go up a little and fall. */
    static final OwnGesture WELL = new OwnGesture(1.9)
            .bothOnTable(0, at(.5, .16, .88), SIDE).bothOnTable(.5, at(.6, .46, .86), at(.84, .24, 1.66))
            .bothOnTable(.85, at(.62, .45, .86), at(.86, .24, 1.66)).bothOnTable(1.12, at(.54, .12, .85), SIDE)
            .bothOnTable(1.6, at(.54, .12, .85), SIDE).bothOnTable(1.88, HOME, SIDE).sound("down", .13, 1.1);

    /** Quite something is lost: the fist comes down on the table. */
    static final OwnGesture THUMP = new OwnGesture(1.9)
            .table(RIGHT, 0, HOME, SIDE).table(RIGHT, .34, at(.46, .44, .9), at(.74, .36, 1.68))
            .table(RIGHT, .48, at(.46, .12, .84), SIDE).table(RIGHT, 1.45, at(.46, .12, .84), SIDE).table(RIGHT, 1.9, HOME, SIDE)
            .beat(RIGHT, .48, .74, 3.85, 0, .035, .01).sound("down", .24, .46);

    /** Much is lost: both hands go to the head. */
    static final OwnGesture DESPAIR = new OwnGesture(2.6)
            .bothSeen(0, at(.4, -.36, .56), at(.52, -.86, .2)).bothSeen(.55, at(.33, -.02, .46), at(.5, -.7, .3))
            .bothSeen(.92, at(.3, .16, .29), at(.47, -.52, .36)).bothSeen(1.85, at(.29, .14, .28), at(.46, -.54, .35))
            .bothOnTable(2.58, HOME, SIDE);

    /** So long the hands are rubbed before all six dice are thrown again. */
    static final float RUBBED = 1.35f;
    static final OwnGesture RUB = new OwnGesture(RUBBED)
            .bothSeen(0, at(.2, -.3, .6), at(.4, -.8, .24)).bothSeen(.28, at(.096, -.17, .64), at(.2, -.68, .26))
            .bothSeen(RUBBED, at(.096, -.17, .64), at(.2, -.68, .26))
            .beat(RIGHT, .26, 1.1, 3.57, 0, .075, .055).beat(LEFT, .26, 1.1, 3.57, 0, -.03, -.022)
            .sound("cloth", .25, .4, .68, .96);

    /** The match is won: both fists go up. */
    static final OwnGesture WIN = new OwnGesture(2.9)
            .bothSeen(0, at(.38, -.42, .64), at(.5, -.9, .36)).bothSeen(.44, at(.33, .2, .74), at(.43, -.46, .54))
            .bothSeen(2.1, at(.33, .18, .74), at(.43, -.48, .54)).bothOnTable(2.88, at(.5, .14, .88), SIDE)
            .beat(RIGHT, .5, 1.75, 1.6, 0, -.1, -.02).beat(LEFT, .53, 1.78, 1.6, 0, -.1, -.02);

    /** It is lost: both hands fall on the edge of the table. */
    static final OwnGesture LOSE = new OwnGesture(2.6)
            .bothOnTable(0, at(.44, .2, .96), SIDE).bothOnTable(.4, at(.4, .34, .9), at(.78, .36, 1.7))
            .bothOnTable(.62, at(.37, .12, .8), SIDE).bothOnTable(1.5, at(.37, .12, .8), SIDE)
            .bothOnTable(2.58, at(.43, .13, .88), SIDE).sound("down", .2, .6);

    static final List<OwnGesture> ALL = List.of(YES, KNOCK, WELL, THUMP, DESPAIR, RUB, WIN, LOSE);
}
