package dev.farkle.client;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Whatever people show of their feelings, they stay people: every act in every way to sit, from a second before it on. */
class ActsTest {
    private static final float UNIT = Sitting.UNIT;
    private static final int FRAME = 8, START = 41_000;
    private static final List<Sitting> WAYS = Stream.concat(Sitting.STOOL.stream(), Sitting.GROUND.stream()).toList();

    /** What is measured, and how much of it there may be: blocks a second at the pace 1, pixels and degrees. */
    private enum Fault {
        ELBOW_SPEED(2.2f), HAND_SPEED(3.4f), HEAD_SPEED(1.9f), ELBOW(140), KNEE(152), SHOULDER(20), BEHIND(.03f), ARM_IN_HEAD(2.2f),
        ARM_IN_TABLE(2.9f), FOREARM_IN_CHEST(2.9f), HEAD_IN_TABLE(.3f), JUMP(.62f);

        final float most;

        Fault(float most) {
            this.most = most;
        }
    }

    private static Map<String, Act> acts(Sitting way) {
        Map<String, Act> acts = new TreeMap<>(Map.of("despair", Acts.DESPAIR, "brow", Acts.BROW, "wince", Acts.WINCE,
                "smile", Acts.SMILE, "ease", Acts.EASE, "yes", Acts.YES, "nod", Acts.NOD, "puzzled", Acts.PUZZLED,
                "peek", Acts.PEEK, "rub", Acts.RUB));
        acts.put("watch", Acts.watch(1.1f, 4.2f, 7.4f));
        acts.put("breathless", Acts.breathless(1, 3));
        acts.put("holds on", Acts.holdsOn(1, 3));
        acts.put("wins", Acts.wins(way));
        acts.put("loses", Acts.loses(way));
        return acts;
    }

    private static Feeling feeling(Sitting way, Act act) {
        return new Feeling(act, act.handy() ? ElbowPath.wait(way, act) : null, START);
    }

    private static Vector3f[] points(Posture p) {
        return new Vector3f[]{p.arm(1, 6).joint(), p.arm(-1, 6).joint(), p.arm(1, 6).end(), p.arm(-1, 6).end(),
                new Vector3f(0, 8 * UNIT, 0).rotate(p.head()).add(p.torso().neck())};
    }

    /** @param stop when something else comes up, or -1 */
    private static Map<Fault, String> play(Sitting way, Feeling feeling, long stop) {
        Map<Fault, Float> most = new TreeMap<>();
        Map<Fault, String> where = new TreeMap<>();
        var body = new Seated(way, UNIT, 2);
        Vector3f[] last = null;
        List<Box> table = Seated.around(way);
        for (long now = START - 1000; now < feeling.at(feeling.act.length) + 300; now += FRAME) {
            if (stop >= 0 && now >= stop) feeling.stop(now);
            Posture p = body.at(null, feeling, FRAME / 1000f, now);
            Vector3f[] points = points(p);
            Limb[] arms = {p.arm(1, 6), p.arm(-1, 6)};
            Box head = Posture.head(p.torso().neck(), p.head(), UNIT);
            float time = feeling.time(now);
            Map<Fault, Float> seen = new TreeMap<>();
            for (int i = 0; i < 2; i++) {
                Box[] arm = arms[i].boxes(4, UNIT);
                for (Box half : arm) {
                    seen.merge(Fault.ARM_IN_HEAD, half.depth(head) / UNIT, Math::max);
                    for (Box box : table) seen.merge(Fault.ARM_IN_TABLE, half.depth(box) / UNIT, Math::max);
                }
                seen.merge(Fault.FOREARM_IN_CHEST, arm[1].depth(p.chest()) / UNIT, Math::max);
                seen.merge(Fault.ELBOW, degrees(arms[i].bend()), Math::max);
                seen.merge(Fault.KNEE, degrees(p.legs()[i].bend()), Math::max);
                seen.merge(Fault.SHOULDER, degrees(Anatomy.beyond(p.torso(), 1 - 2 * i, arms[i])
                        - ElbowPath.over(p.torso(), i == 0 ? p.right() : p.left())), Math::max);
                seen.merge(Fault.BEHIND, Anatomy.behind(p.torso(), arms[i]), Math::max);
                if (last == null) continue;
                seen.merge(Fault.ELBOW_SPEED, speed(points[i], last[i]), Math::max);
                seen.merge(Fault.HAND_SPEED, speed(points[2 + i], last[2 + i]), Math::max);
            }
            for (Box box : table) seen.merge(Fault.HEAD_IN_TABLE, head.depth(box) / UNIT, Math::max);
            if (last != null) {
                seen.put(Fault.HEAD_SPEED, speed(points[4], last[4]));
                for (int i = 0; i < 5; i++) seen.merge(Fault.JUMP, points[i].distance(last[i]) / UNIT, Math::max);
            }
            last = points;
            seen.forEach((fault, much) -> {
                if (much <= most.getOrDefault(fault, 0f)) return;
                most.put(fault, much);
                if (much > fault.most) where.put(fault, String.format(Locale.ROOT, "%.1f at %.2f", much, time));
            });
        }
        return where;
    }

    private static float speed(Vector3f now, Vector3f before) {
        return Tempo.time(now.distance(before) / (FRAME / 1000f));
    }

    private static float degrees(float angle) {
        return (float) Math.toDegrees(angle);
    }

    @Test void nobodyEverHurriesOrBreaks() {
        List<String> wrong = Collections.synchronizedList(new ArrayList<>());
        WAYS.parallelStream().forEach(way -> acts(way).forEach((name, act) -> {
            var faults = play(way, feeling(way, act), -1);
            if (!faults.isEmpty()) wrong.add("way " + WAYS.indexOf(way) + ", " + name + ": " + faults);
        }));
        Collections.sort(wrong);
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    /** Hands that are needed for the dice come from wherever they are. In a match they do not go to the lap like here. */
    @Test void anyOfItCanEndAtOnce() {
        List<String> wrong = Collections.synchronizedList(new ArrayList<>());
        WAYS.parallelStream().forEach(way -> Acts.handy(way).forEach(act -> {
            for (float part = .15f; part < .9f; part += .25f) {
                long stop = START + (long) (1000 * Tempo.time(act.length) * part);
                var faults = play(way, feeling(way, act), stop);
                faults.keySet().retainAll(List.of(Fault.JUMP, Fault.ELBOW));
                if (!faults.isEmpty()) wrong.add("way " + WAYS.indexOf(way) + ", act " + Acts.handy(way).indexOf(act)
                        + " stopped at " + part + ": " + faults);
            }
        }));
        Collections.sort(wrong);
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    /** Before the act and after it they sit as if there were none. */
    @Test void itBeginsAndEndsWithNothing() {
        for (Sitting way : WAYS) for (Act act : acts(way).values()) {
            Feeling feeling = feeling(way, act);
            var body = new Seated(way, UNIT, 2);
            var calm = new Seated(way, UNIT, 2);
            long end = feeling.at(act.length);
            for (long now = START - 200; now < end + 40; now += 16) {
                Vector3f[] shows = points(body.at(null, feeling, .016f, now)), rests = points(calm.at(null, .016f, now));
                if (now > START + 16 && now < end - 32) continue;
                for (int i = 0; i < 5; i++) assertTrue(shows[i].distance(rests[i]) < .35f * UNIT, "a jump at " + (now - START));
            }
        }
    }

    @Test void whatIsALotDependsOnTheGoalAndTheTemper() {
        assertEquals(Feelings.LITTLE, Feelings.size(300, 5000, 1));
        assertEquals(Feelings.MUCH, Feelings.size(500, 5000, 1));
        assertEquals(Feelings.ALL, Feelings.size(1000, 5000, 1));
        assertEquals(Feelings.ALL, Feelings.size(1000, 10_000, 1));
        assertEquals(Feelings.ALL, Feelings.size(500, 2000, 1));
        assertEquals(Feelings.MUCH, Feelings.size(1000, 5000, .7f));
        assertEquals(Feelings.ALL, Feelings.size(750, 5000, 1.4f));
    }

    @Test void oneFeelingFollowsTheOther() {
        var feelings = new Feelings();
        assertEquals(-1, feelings.feel(0, Acts.NOD, 0, 0), "nobody sits there");
        feelings.sit(0, Sitting.OVER);
        ElbowPath.wait(Sitting.OVER, Acts.YES);
        assertEquals(1000, feelings.feel(0, Acts.YES, 1000, 500));
        assertNull(feelings.of(0, 900));
        assertTrue(feelings.takes(0, 1100));
        long next = feelings.feel(0, Acts.NOD, 1600, 1500);
        assertEquals(1500 + Feeling.FADE, next);
        assertSame(Acts.YES, feelings.of(0, next - 100).act);
        assertFalse(feelings.takes(0, 1600));
        assertSame(Acts.NOD, feelings.of(0, next).act);
        assertNull(feelings.of(0, next + 10_000));
    }

    /** From the cup to a feeling and from there to a die in one go: the hand is there in time and never hurries. */
    @Test void handsGoStraightFromAFeelingToTheDice() {
        var wrong = new ArrayList<String>();
        for (Sitting way : WAYS) for (Act act : List.of(Acts.YES, Acts.DESPAIR, Acts.BROW)) for (float x : new float[]{-.3f, .3f}) {
            var feelings = new Feelings();
            feelings.sit(0, way);
            ElbowPath.wait(way, act);
            feelings.feel(0, act, START, START);
            var hands = new QuietHands();
            hands.sit(way);
            Handwork work = (left, now) -> hands.point(left, null, now);
            var body = new Seated(way, UNIT, 2);
            long freed = -1, there = -1;
            Vector3f[] last = null;
            Vector3f die = new Vector3f(x, 0, .45f);
            float[] most = new float[2];
            for (long now = START - 1500; there < 0 || now < there + 300; now += FRAME) {
                if (now > START + 1800 && freed < 0 && feelings.frees(0, now)) {
                    freed = now;
                    there = now + hands.touch(die, 0, 1.04f, now);
                }
                Posture p = body.at(work, feelings.of(0, now), FRAME / 1000f, now);
                Vector3f[] points = points(p);
                if (last != null && now > START - 200) for (int i = 0; i < 4; i++) {
                    most[i / 2] = Math.max(most[i / 2], speed(points[i], last[i]));
                }
                last = points;
                if (now >= there && now < there + FRAME && there > 0) {
                    // The right one keeps away from the cup and lies a little higher there.
                    float off = (x < 0 ? p.left() : p.right()).distance(x < 0 ? new Vector3f(-.419f, .192f, .488f)
                            : new Vector3f(.357f, .227f, .488f));
                    if (off > .03f) wrong.add("way " + WAYS.indexOf(way) + " misses the die by " + off);
                }
            }
            if (freed - START > 1800 + Feeling.FADE - Feelings.EARLY + 2 * FRAME) wrong.add("waits too long");
            if (most[0] > 4 || most[1] > 4) wrong.add("way " + WAYS.indexOf(way) + " hurries: " + most[0] + ", " + most[1]);
        }
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    /** A strike is heard once, and not at all when the hand was needed before. */
    @Test void handsAreHeard() {
        ElbowPath.wait(Sitting.ASIDE, Acts.wins(Sitting.ASIDE));
        for (boolean stopped : new boolean[]{false, true}) {
            var feelings = new Feelings();
            feelings.sit(0, Sitting.ASIDE);
            feelings.feel(0, Acts.wins(Sitting.ASIDE), 1000, 0);
            List<Long> heard = new ArrayList<>();
            for (long now = 0; now < 9000; now += 50) {
                feelings.of(0, now);
                if (stopped && now == 1500) feelings.stop(0, now);
                feelings.listen(now + 100, (side, sound, time) -> heard.add(time));
            }
            assertEquals(stopped ? List.of() : List.of(1000L + Tempo.ms(1120)), heard);
        }
    }

    /** The cup that is shaken for longer never jumps, and every moment of the throw is shown when it should be. */
    @Test void aLongShakeHasNoSeam() {
        float last = 0;
        for (float t = 0; t < 4.5f; t += .004f) {
            float moment = CupCycle.outside(t, CupCycle.LONGER, 0);
            assertTrue(Math.abs(moment - last) < .008f, "a seam at " + t);
            last = moment;
        }
        for (float moment : new float[]{.1f, .5f, CupThrow.SLAM, CupThrow.REVEAL, CupThrow.DURATION}) {
            assertEquals(moment, CupCycle.outside(CupCycle.shown(moment, true, CupCycle.LONGER, 0), CupCycle.LONGER, 0), 1e-4f);
        }
    }
}
