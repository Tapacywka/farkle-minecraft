package dev.farkle.client;

import dev.farkle.game.DieKind;
import dev.farkle.game.PouchKind;
import dev.farkle.table.Pouch;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Whatever somebody does at a table, in every way to sit there: joints bend like real ones, hands go around the head, the table
 * and the knees, and nothing jerks. All depths are in pixels of the model, speeds in blocks a second.
 */
class SittingTest {
    private static final float UNIT = Sitting.UNIT;
    private static final int FRAME = 16;
    private static final List<Sitting> WAYS = Stream.concat(Sitting.STOOL.stream(), Sitting.GROUND.stream()).toList();

    private static final Box TOP = box(-1, -.25f, -1, 1, -.125f, 1), FLOOR = box(-3, -1, -3, 3, -.125f, 3),
            BOARD = box(-.875f, -.125f, -.875f, .875f, 0, .875f), RIM = box(-.875f, 0, .78f, .875f, .0625f, .875f);
    /** The seat, the rail and the legs of the stool as its model has them. */
    private static final List<Box> STOOL = List.of(stool(0, 15, 0, 16, 19, 16), stool(0, 7.5, -2, 16, 9.5, 0),
            stool(1, 0, 1.5, 5, 15, 5.5), stool(11, 0, 1.5, 15, 15, 5.5), stool(1, 0, 10.5, 5, 15, 14.5),
            stool(11, 0, 10.5, 15, 15, 14.5));

    private static Box box(float x, float y, float z, float toX, float toY, float toZ) {
        return Box.between(new Vector3f(x, y, z), new Vector3f(toX, toY, toZ));
    }

    private static Box stool(double x, double y, double z, double toX, double toY, double toZ) {
        float s = Props.STOOL / 16;
        return box((float) (x - 8) * s, (float) y * s - 1, (float) (z - 8) * s + 1.25f,
                (float) (toX - 8) * s, (float) toY * s - 1, (float) (toZ - 8) * s + 1.25f);
    }

    /** What must not happen: how much of it is hardly to be seen, the most there may be, and in which part of all frames. */
    private enum Fault {
        // For one who has nothing to do, then for one who does something.
        ARM_IN_HEAD(1, .5, 0, 3.6, .08), ARM_IN_TABLE(1, 1, 0, 3.6, .1), ARM_IN_LEGS(1, 1, 0, 4.4, .13),
        FOREARM_IN_CHEST(1, 1.2, .02, 6, .16), ARMS_IN_EACH_OTHER(1, .5, 0, 3.2, .02), HAND_IN_CUP(1, 0, 0, 3, .1),
        HAND_OFF_WHAT_IT_HOLDS(.1, 0, 0, .9, .01), HAND_ABOVE_ITS_REST(.8, 1.5, .03, 1.5, .03), LEG_IN_TABLE(1, 1.2, .01, 3, .45),
        LEG_IN_STOOL_OR_FLOOR(1.5, 1.5, 0, 3.3, .35),
        LEGS_IN_EACH_OTHER(2.2, 2.2, 0, 2.4, .01), HEAD_IN_TABLE(.3, 0, 0, 0, 0), CHEST_IN_TABLE(1, .5, 0, 3.6, .1),
        // In degrees. A shoulder never turns further than one of flesh and blood does.
        ELBOW(148, 148, 0, 152, .01), KNEE(150, 150, 0, 152.1, .13), SHOULDER_BEYOND(1, 0, 0, 4, .01),
        ARM_ACROSS(50, 40, 0, 72, .02), ARM_BEHIND(45, 40, 0, 74, .01), TWIST(45, 10, 0, 55, .04), NECK(60, 64, .08, 66, .03),
        BEND(42, 25, 0, 50, .3),
        // In blocks a second, and how fast that changes.
        HAND_SPEED(4, 1, 0, 5.6, .02), HAND_PUSH(60, 60, 0, 125, .02), ELBOW_SPEED(4, 1.2, 0, 7.4, .02),
        ELBOW_PUSH(100, 60, 0, 260, .02), KNEE_SPEED(.9, .6, 0, 1.6, .02), KNEE_PUSH(12, 12, 0, 26, .02),
        HEAD_PUSH(30, 16, 0, 65, .03);

        final float seen, idle, idleShare, work, workShare;

        Fault(double seen, double idle, double idleShare, double work, double workShare) {
            this.seen = (float) seen;
            this.idle = (float) idle;
            this.idleShare = (float) idleShare;
            this.work = (float) work;
            this.workShare = (float) workShare;
        }
    }

    private static final class Report {
        private static final class Tally {
            long frames, seen;
            float most;
            String where = "";
        }

        private final Map<Fault, Tally> all = new TreeMap<>();

        synchronized void add(Fault fault, float value, String where) {
            Tally tally = all.computeIfAbsent(fault, k -> new Tally());
            tally.frames++;
            if (value > fault.seen) tally.seen++;
            if (value <= tally.most) return;
            tally.most = value;
            tally.where = where;
        }

        void check(String who, boolean idle, List<String> wrong) {
            all.forEach((fault, t) -> {
                float most = idle ? fault.idle : fault.work, share = idle ? fault.idleShare : fault.workShare;
                if (t.most <= most && t.seen <= share * t.frames) return;
                wrong.add(String.format("%s: %s up to %.2f at %s, to be seen in %.1f%% of the frames", who, fault, t.most,
                        t.where, 100f * t.seen / t.frames));
            });
        }
    }

    private static float most(float... values) {
        float most = 0;
        for (float value : values) most = Math.max(most, value);
        return most;
    }

    private static float shared(Box[] some, List<Box> others) {
        float most = 0;
        for (Box a : some) for (Box b : others) most = Math.max(most, a.depth(b) / UNIT);
        return most;
    }

    private static float shared(Box a, Box... others) {
        return shared(new Box[]{a}, List.of(others));
    }

    /** How far the hand could sink before the arm touched anything. */
    private static float above(Box arm, List<Box> below) {
        for (float gap = 0; gap < 6; gap += .1f) {
            Box down = new Box(new Vector3f(arm.middle()).sub(0, gap * UNIT, 0), arm.x(), arm.y(), arm.z(), arm.half());
            if (shared(new Box[]{down}, below) > .05f) return gap;
        }
        return 6;
    }

    private static void play(Sitting way, Scene scene, Report report) {
        Seated body = new Seated(way, UNIT, scene.name.hashCode() % 7);
        scene.sit(way);
        List<Box> table = way.floor() ? List.of(BOARD, RIM, FLOOR) : List.of(BOARD, RIM, TOP);
        Vector3f[] last = new Vector3f[7], speed = new Vector3f[7];
        for (long now = 0; now < scene.end(); now += FRAME) {
            Handwork work = scene.at(now);
            Posture p = body.at(work, FRAME / 1000f, now);
            String at = scene.name + " " + now;
            Limb[] arms = {p.arm(1, 6), p.arm(-1, 6)}, legs = p.legs();
            Box[] right = arms[0].boxes(4, UNIT), left = arms[1].boxes(4, UNIT), rightLeg = legs[0].boxes(4, UNIT),
                    leftLeg = legs[1].boxes(4, UNIT);
            Box[] both = {right[0], right[1], left[0], left[1]}, below = {rightLeg[0], rightLeg[1], leftLeg[0], leftLeg[1]};
            Box head = Posture.head(p.torso().neck(), p.head(), UNIT), chest = p.chest();
            Matrix4f cup = work == null ? null : work.cup(now);
            report.add(Fault.ARM_IN_HEAD, shared(head, both), at);
            report.add(Fault.ARM_IN_TABLE, shared(both, table), at);
            report.add(Fault.ARM_IN_LEGS, shared(both, List.of(below)), at);
            report.add(Fault.FOREARM_IN_CHEST, shared(chest, right[1], left[1]), at);
            report.add(Fault.ARMS_IN_EACH_OTHER, most(shared(right[1], left), shared(right[0], left[1])), at);
            if (cup != null) report.add(Fault.HAND_IN_CUP, shared(Seated.of(cup), both), at);
            for (int i = 0; i < 2; i++) {
                if (scene.holds(i == 1, now)) report.add(Fault.HAND_OFF_WHAT_IT_HOLDS,
                        arms[i].end().distance(i == 0 ? p.right() : p.left()) / UNIT, at);
                if (work == null && now > 3000 && scene.name.equals("idle")) {
                    report.add(Fault.HAND_ABOVE_ITS_REST, above(i == 0 ? right[1] : left[1],
                            Stream.concat(table.stream(), Stream.of(below)).toList()), at);
                }
            }
            report.add(Fault.LEG_IN_TABLE, shared(below, way.floor() ? List.of(BOARD, RIM) : List.of(TOP)), at);
            report.add(Fault.LEG_IN_STOOL_OR_FLOOR, shared(below, way.floor() ? List.of(FLOOR) : STOOL), at);
            report.add(Fault.LEGS_IN_EACH_OTHER, shared(rightLeg, List.of(leftLeg)), at);
            report.add(Fault.HEAD_IN_TABLE, shared(new Box[]{head}, table), at);
            report.add(Fault.CHEST_IN_TABLE, shared(new Box[]{chest}, table), at);

            report.add(Fault.ELBOW, degrees(Math.max(arms[0].bend(), arms[1].bend())), at);
            report.add(Fault.KNEE, degrees(Math.max(legs[0].bend(), legs[1].bend())), at);
            for (int side = -1; side <= 1; side += 2) {
                Limb arm = p.arm(side, 6);
                Vector3f upper = p.torso().turn().transformInverse(arm.upper());
                report.add(Fault.SHOULDER_BEYOND, degrees(Anatomy.beyond(p.torso(), side, arm)), at);
                report.add(Fault.ARM_ACROSS, degrees((float) Math.asin(Math.clamp(-side * upper.x, 0, 1))), at);
                report.add(Fault.ARM_BEHIND, degrees((float) Math.asin(Math.clamp(upper.z, 0, 1))), at);
            }
            report.add(Fault.TWIST, degrees(p.torso().yaw() - p.hips()), at);
            report.add(Fault.NECK, degrees(p.look() + p.torso().yaw()), at);
            report.add(Fault.BEND, degrees(p.torso().bend()), at);

            Vector3f[] points = {arms[0].end(), arms[1].end(), arms[0].joint(), arms[1].joint(), legs[0].joint(), legs[1].joint(),
                    new Vector3f(0, 0, -1).rotate(p.head())};
            float[] fast = new float[7], push = new float[7];
            for (int i = 0; i < 7; i++) {
                Vector3f v = last[i] == null ? null : new Vector3f(points[i]).sub(last[i]).div(FRAME / 1000f);
                if (v != null) fast[i] = v.length();
                if (speed[i] != null) push[i] = new Vector3f(v).sub(speed[i]).length() / (FRAME / 1000f);
                speed[i] = v;
                last[i] = points[i];
            }
            report.add(Fault.HAND_SPEED, most(fast[0], fast[1]), at);
            report.add(Fault.HAND_PUSH, most(push[0], push[1]), at);
            report.add(Fault.ELBOW_SPEED, most(fast[2], fast[3]), at);
            report.add(Fault.ELBOW_PUSH, most(push[2], push[3]), at);
            report.add(Fault.KNEE_SPEED, most(fast[4], fast[5]), at);
            report.add(Fault.KNEE_PUSH, most(push[4], push[5]), at);
            report.add(Fault.HEAD_PUSH, push[6], at);
        }
    }

    private static float degrees(float angle) {
        return (float) Math.toDegrees(Math.abs(angle));
    }

    private static void check(boolean idle, List<Supplier<Scene>> scenes) {
        List<String> wrong = new ArrayList<>();
        for (int k = 0; k < WAYS.size(); k++) {
            Report report = new Report();
            Sitting way = WAYS.get(k);
            scenes.parallelStream().forEach(scene -> play(way, scene.get(), report));
            report.check("way " + k, idle, wrong);
        }
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    @Test void whoeverWaitsSitsAtEase() {
        check(true, List.of(() -> Scene.nothing(60_000)));
    }

    @Test void whateverTheyDoTheirBodiesStayWhole() {
        List<Supplier<Scene>> scenes = new ArrayList<>(List.of(() -> Scene.stakes(true), () -> Scene.stakes(false),
                () -> Scene.pouch(18, Pouch.End.STOW), () -> Scene.pouch(9, Pouch.End.CANCEL), Scene::unload));
        IntStream.range(0, 8).forEach(seed -> scenes.add(() -> new Scene.Turn(seed, seed % 3 == 2)));
        check(false, scenes);
    }

    /** Knees give way to the front and elbows to the back, also on the way from the feet to the seat. */
    @Test void sittingDownBendsTheKnees() {
        for (Sitting way : WAYS) {
            Posture seat = new Seated(way, UNIT, 1).at(null, 0, 0);
            Limb[] before = null;
            for (float part = 0; part <= 1; part += .02f) {
                Posture p = seat.rising(part);
                for (int i = 0; i < 2; i++) {
                    Limb leg = p.legs()[i], arm = p.arm(1 - 2 * i, 6);
                    if (part < .5f) assertTrue(leg.out().z < 0, "a knee bends back at " + part);
                    if (part < .5f) assertTrue(arm.out().z > -.2f, "an elbow bends forward at " + part);
                    if (before != null) assertTrue(leg.joint().distance(before[i].joint()) < .05f, "a knee jumps at " + part);
                }
                before = p.legs();
            }
            Limb leg = seat.rising(0).legs()[0];
            assertTrue(leg.bend() < .1f && leg.upper().y < -.99f, "they do not stand upright: " + leg);
        }
    }

    /** The belly of a pouch and its neck, as long as it is tied. */
    private static Box[] leather(PouchMotion.Bag bag) {
        Box[] parts = new Box[2];
        for (int i = 0; i < 2; i++) {
            float low = PouchMotion.HEM * i * 9.5f / 16, high = PouchMotion.HEM * (i == 0 ? 9.5f : 16) / 16;
            float wide = bag.size() * PouchMotion.HEM * (i == 0 ? 7 : 4.5f) / 16;
            parts[i] = new Box(bag.point(new Vector3f(0, (low + high) / 2, 0)), bag.turn().transform(new Vector3f(1, 0, 0)),
                    bag.turn().transform(new Vector3f(0, 1, 0)), bag.turn().transform(new Vector3f(0, 0, 1)),
                    new Vector3f(wide, bag.size() * (high - low) / 2, wide));
        }
        return parts;
    }

    /** How deep a pouch is in other things while it is by the seat, and on its way to the board and back. */
    static Map<String, Float> pouch(Sitting way) {
        Map<String, Float> most = new TreeMap<>();
        Seated body = new Seated(way, UNIT, 3);
        List<Box> table = way.floor() ? List.of(BOARD, RIM) : List.of(BOARD, RIM, TOP), seat = way.floor() ? List.of() : STOOL;
        var spread = new PouchSpread(PouchKind.PLAIN, Pouch.open(Collections.nCopies(9, DieKind.LUCKY), 1),
                Scene.NEAR, true, new TableAudio(), 4000, 4000);
        for (long now = 0; now < 16_000; now += FRAME) {
            boolean idle = now < 4000 || spread.done(now);
            if (now >= 8000 && !spread.closing()) spread.close(Pouch.End.CANCEL, now);
            Posture p = body.at(idle ? null : spread, FRAME / 1000f, now);
            boolean out = !idle && spread.out(now);
            if (out && spread.bag(now).loose() > .02f) continue;
            Box[] bag = leather(out ? spread.bag(now) : PouchMotion.bag(0, PouchMotion.Home.seat(way.spot())));
            Limb[] legs = p.legs();
            List<Box> flesh = Stream.of(legs).flatMap(leg -> Stream.of(leg.boxes(4, UNIT))).toList();
            String when = out ? "moving, " : "";
            most.merge(when + "legs", shared(bag, flesh), Math::max);
            most.merge(when + "seat", shared(bag, seat), Math::max);
            most.merge(when + "table", shared(bag, table), Math::max);
            most.merge(when + "chest", shared(bag, List.of(p.chest())), Math::max);
            if (idle && now > 14_000) most.merge("arms", Math.max(shared(bag, List.of(p.arm(1, 6).boxes(4, UNIT))),
                    shared(bag, List.of(p.arm(-1, 6).boxes(4, UNIT)))), Math::max);
        }
        return most;
    }

    /** The pouch hangs or stands where nothing else is, and passes over the edge of the table. */
    @Test void thePouchHasItsOwnPlace() {
        List<String> wrong = new ArrayList<>();
        for (Sitting way : WAYS) pouch(way).forEach((what, depth) -> {
            if (depth > (what.startsWith("moving") ? 1.8f : .5f)) wrong.add("way " + WAYS.indexOf(way) + ": " + depth + " in " + what);
        });
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    /** The left hand takes the pouch from the belt to its place and back again, without a jump and without a longer arm. */
    @Test void thePouchComesAlongToTheSeat() {
        Vector3f belt = new Vector3f(-4, 3.2f, -1.6f);
        List<String> wrong = new ArrayList<>();
        for (Sitting way : WAYS) {
            var body = new Seated(way, UNIT, 1);
            var amount = new Glide(0);
            Posture seat = null;
            Vector3f last = null;
            float fast = 0, missed = 0, bent = 0;
            for (long now = 0; now < 5000; now += FRAME) {
                boolean up = now >= 3500, settled = amount.at(now) >= 1 || up;
                if (now == 0 || up) amount.go(up ? 0 : 1, 760, now);
                if (!up) seat = body.at(settled ? null : new Belt.Hanging(way), FRAME / 1000f, now);
                float part = amount.at(now);
                Posture p = part >= 1 ? seat : Belt.Beside.carrying(seat.rising(part), belt, way.spot(), part, settled);
                Vector3f hand = p.arm(-1, 6).end();
                if (last != null) fast = Math.max(fast, hand.distance(last) * 1000 / FRAME);
                last = hand;
                if (part > .2f && part < (settled ? .55f : .85f)) missed = Math.max(missed, hand.distance(p.left()) / UNIT);
                bent = Math.max(bent, degrees(p.torso().bend()));
            }
            if (fast > 6 || missed > 2.5f || bent > 50) wrong.add("way " + WAYS.indexOf(way) + ": speed " + fast + ", missed by "
                    + missed + " pixels, bent by " + bent);
        }
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    /** The feet stay where they are while their owner gets up to reach further. */
    @Test void feetStayInTheirPlaces() {
        for (Sitting way : WAYS) for (float rise = 0; rise <= 1.45f; rise += .05f) for (int i = 0; i < 2; i++) {
            float off = way.legs(UNIT, 0, rise, 0, 0)[i].end().distance(way.legs(UNIT, 0, 0, 0, 0)[i].end()) / UNIT;
            assertTrue(off < .9f, "a foot moves by " + off + " at " + rise);
        }
    }

    @Test void nobodySitsLikeTheOneAcross() {
        assertEquals(8, WAYS.size());
        for (int i = 0; i < 8; i++) for (int j = 0; j < i; j++) assertNotSame(WAYS.get(i), WAYS.get(j));
    }
}
