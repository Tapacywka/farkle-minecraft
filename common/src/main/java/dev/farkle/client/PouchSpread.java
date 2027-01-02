package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.game.DieKind;
import dev.farkle.game.PouchKind;
import dev.farkle.table.Pouch;
import net.minecraft.util.Util;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * A dice pouch in use at a table: the leather, the dice and the hands of its owner. The owner's own view and that of
 * the others differ only in the place where the hands rest and in how a die is held up to look at it.
 */
final class PouchSpread implements Handwork {
    private static final Vector3f OWN_VIEW = new Vector3f(0, .92f, .48f), HELD = new Vector3f(.06f, .4f, .8f);
    /** The height of a palm that lies on the board. */
    private static final float PALM = .128f;
    /** How long it takes to turn around in the middle of the opening. */
    private static final int TURN = 260;
    private final TableSide side;
    private final boolean outside;
    private final TableAudio audio;
    private final PouchMotion motion;
    private final long opened;
    /** Where the hands of another person come from, the left one first. */
    private final Vector3f[] ready = {PlayerReach.rest(true), PlayerReach.rest(false)};
    /** Where the pouch is while they do not need it. */
    private PouchMotion.Home home = PouchMotion.HIP;
    private Pouch pouch;
    private long closed = -1;
    /** How it is put away. One that is still being opened then goes back the way it came, which is null here. */
    private @Nullable PouchReturn back;
    /** The moment of the opening at which that began. */
    private float undone;
    private PouchMotion.@Nullable Exchange exchange;
    // A die on its way to the eyes of its owner or back.
    private int moving = -1, contact, landing, finish;
    private long moveStart;
    private Vector3f from, to;
    private boolean returning;
    private float yaw, pitch;
    private final float[] lifts;
    private long lastFrame;
    int hover = -1;
    /** The row on its way into the cup, and how it lies there. */
    private @Nullable DiceGather gather;
    private PackedDie @Nullable [] packed;
    private final PouchKind make;

    /**
     * @param make    that of the pouch and of the cup beside it
     * @param outside another person does it, not the viewer
     * @param opened  when they began
     */
    PouchSpread(PouchKind make, Pouch pouch, TableSide side, boolean outside, TableAudio audio, long opened, long now) {
        this.make = make;
        this.pouch = pouch;
        this.side = side;
        this.outside = outside;
        this.audio = audio;
        this.opened = opened;
        motion = new PouchMotion(count());
        lifts = new float[count() + Pouch.ROW];
        if (!opening(now)) return;
        Vec3 place = side.at(PouchMotion.PLACE);
        audio.pouch(opened + ms(PouchMotion.GRAB), side.at(PouchMotion.bag(PouchMotion.GRAB).at()), .19f);
        audio.touch(opened + ms(PouchMotion.SET), place, true);
        audio.pouch(opened + ms(PouchMotion.NECK + 40), place, .19f);
        audio.pour(opened + ms(PouchMotion.POUR + 90), place, count() + Pouch.ROW);
        audio.pouch(opened + ms(PouchMotion.LAID - 60), place, .12f);
        for (int i = 0; i < count() + Pouch.ROW; i++) {
            audio.placed(opened + ms(motion.landing(i)), side.at(rest(i)), count() + Pouch.ROW);
        }
    }

    Pouch pouch() {
        return pouch;
    }

    int count() {
        return pouch.dice().size();
    }

    // --- what happens ---

    private int ms(float moment) {
        return PouchMotion.ms(moment, outside);
    }

    /** The moment of the opening that is shown now, unless the pouch is put away. */
    private float time(long now) {
        if (closed < 0) return Math.clamp(PouchMotion.moment(now - opened, outside), 0, PouchMotion.READY);
        return PouchMotion.moment(Math.max(0, ms(undone) - Ease.back(now - closed, TURN)), outside);
    }

    /** How far they are with putting everything back, in the time of that. */
    private float since(long now) {
        return (now - closed) / (outside ? PouchReturn.CALM : 1);
    }

    /** When this moment of that is shown. */
    private long shown(int moment) {
        return closed + Math.round(moment * (outside ? PouchReturn.CALM : 1));
    }

    PouchMotion.Bag bag(long now) {
        var bag = back != null ? back.bag(since(now), home) : PouchMotion.bag(time(now), home);
        return bag.moved(aside(now));
    }

    // On its way the pouch passes beside the knee of its owner.
    private Vector3f aside(long now) {
        if (!outside) return new Vector3f();
        float t = back != null ? back.opening(since(now), home) : time(now);
        float near = 1 - Ease.soft(t, home.from(), home.set());
        return new Vector3f(-.05f * 4 * near * (1 - near), 0, 0);
    }

    /** Whether the pouch is in their hands or on the board, and not where it is otherwise. */
    boolean out(long now) {
        return (closed < 0 || now < closed + away()) && (back != null || time(now) > home.from());
    }

    /** How long it takes to put it away. */
    private int away() {
        return back != null ? (int) (shown(back.duration) - closed) : ms(undone) + TURN;
    }

    /** Whether the last thing its owner did is still being shown. */
    boolean busy(long now) {
        return opening(now) || closed >= 0 || now < moveStart + finish
                || exchange != null && exchange.active(now);
    }

    boolean closing() {
        return closed >= 0;
    }

    /** How far the hands have gone with the pouch, 0..1. They stay for the dice that go into the cup. */
    float leaving(long now) {
        return switch (pouch.end()) {
            case CANCEL -> Ease.smooth((now - closed - away() + 420) / 400f);
            case STOW -> now < closed + away() ? 0 : 1;
            default -> 0;
        };
    }

    boolean opening(long now) {
        return now < opened + ms(PouchMotion.READY);
    }

    /** How many dice of the pouch lie in the row, not counting one still in the hand. */
    int taken(long now) {
        int count = (int) pouch.row().stream().filter(i -> i >= 0).count();
        return exchange == null || now - exchange.start() >= exchange.drop(true) ? count : count + (exchange.taking() ? -1 : 1);
    }

    /** The pouch is at the belt again and the dice are where they belong. */
    boolean done(long now) {
        return closed >= 0 && now >= closed + away() && (gather == null || gather.elapsed(now) >= gather.duration);
    }

    /** The dice are in the cup or in the pouch, and nobody needs to look down any more. */
    boolean loaded(long now) {
        return pouch.end() == Pouch.End.CANCEL ? now >= closed + away() - 900
                : gather != null && gather.elapsed(now) >= gather.withdraw;
    }

    /** The dice as they lie in the cup afterwards. */
    PackedDie[] packed() {
        return packed;
    }

    /** Shows what the owner has done since. Of several things the next one waits until this one has been seen. */
    void follow(Pouch next, long now) {
        if (next.held() >= 0 && next.held() == pouch.held()) pouch = pouch.turn(next.yaw(), next.pitch());
        if (busy(now) || next.equals(pouch)) return;
        if (pouch.held() >= 0) {
            if (next.held() != pouch.held()) putBack(now);
            return;
        }
        for (int slot = 0; slot < Pouch.ROW; slot++) {
            int before = pouch.row().get(slot), after = next.row().get(slot);
            if (before == after) continue;
            if (before >= 0 || pouch.slot(after) < 0) swap(before >= 0 ? before : after, slot, now);
            return;
        }
        if (next.held() >= 0) lift(next.held(), now);
        else if (next.end() != Pouch.End.OPEN) close(next.end(), now);
    }

    /** Exchanges a die of the pouch for the ordinary one in the first free place, or takes that back. */
    boolean swap(int die, long now) {
        int slot = pouch.slot(die);
        return swap(die, slot < 0 ? pouch.slot(-1) : slot, now);
    }

    private boolean swap(int die, int slot, long now) {
        if (slot < 0 || die < 0) return false;
        boolean taking = pouch.slot(die) < 0;
        var row = new ArrayList<>(pouch.row());
        row.set(slot, taking ? die : -1);
        pouch = new Pouch(pouch.dice(), List.copyOf(row), -1, 0, 0, pouch.end(), pouch.opened());
        exchange = new PouchMotion.Exchange(die, count() + slot, slot, now, taking, outside ? PouchMotion.Exchange.CALM : 1);
        moving = -1;
        for (boolean personal : new boolean[]{true, false}) {
            int pickup = exchange.pickup(personal), drop = exchange.drop(personal);
            audio.touch(now + pickup, side.at(exchange.position(personal, now + pickup)), taking);
            audio.placed(now + drop, side.at(exchange.position(personal, now + drop)), personal ? 1 : 2);
        }
        return true;
    }

    void lift(int die, long now) {
        pouch = pouch.lift(die);
        returning = false;
        yaw = pitch = 0;
        Vector3f start = rest(die);
        carry(die, start, new Vector3f(outside ? HELD : OWN_VIEW), start, now);
        audio.touch(now + contact, side.at(start), true);
    }

    void turn(float yaw, float pitch) {
        pouch = pouch.turn(yaw, pitch);
    }

    void putBack(long now) {
        int die = pouch.held();
        pouch = pouch.putBack();
        returning = true;
        Vector3f back = rest(die);
        carry(die, to, back, back, now);
        audio.placed(now + landing, side.at(to), 1);
    }

    // Another person is not in a hurry.
    private void carry(int die, Vector3f a, Vector3f b, Vector3f place, long now) {
        moving = die;
        moveStart = now;
        from = a;
        to = b;
        int reach = Math.round(210 * PickingHands.home(false).distance(place));
        float calm = outside ? Tempo.time(1.35f) : 1;
        contact = returning ? 0 : Math.round(calm * (280 + reach));
        landing = contact + Math.round(calm * (420 + 240 * OWN_VIEW.distance(place)));
        finish = landing + (returning ? Math.round(calm * (300 + reach)) : 0);
        hover = -1;
    }

    /** Ties the pouch up again. With STOW the row goes into the cup next; with THROW that belongs to the match. */
    void close(Pouch.End end, long now) {
        if (closed >= 0) return;
        pouch = pouch.putBack().close(end);
        exchange = null;
        moving = hover = -1;
        undone = time(now);
        closed = now;
        Vec3 place = side.at(PouchMotion.PLACE);
        if (undone >= PouchMotion.READY) {
            var rests = new Vector3f[count() + Pouch.ROW];
            for (int i = 0; i < rests.length; i++) if (packs(i)) rests[i] = rest(i);
            back = outside ? PouchReturn.toSeat(rests) : new PouchReturn(rests);
            for (int i = 0; i < back.sweeps(); i++) audio.gather(shown(back.stroke(i) + 90), place, 2);
            for (int i = 0; i < rests.length; i++) if (rests[i] != null) audio.placed(shown(back.falls(i)), place,
                    count() + Pouch.ROW);
            audio.pouch(shown(back.drawn()), place, .19f);
        }
        audio.pouch(closed + away() - 330, side.at(PouchMotion.bag(PouchMotion.GRAB).at()), .19f);
        if (end != Pouch.End.STOW) return;
        Vector3f[] row = new Vector3f[Pouch.ROW];
        for (int i = 0; i < row.length; i++) row[i] = PouchMotion.row(i);
        gather = new DiceGather(closed + away(), row, true, outside ? DiceGather.CALM : DiceGather.OWN);
        packed = gather.packed(pouch::kind, pouch::face, slot -> 0);
        audio.gather(gather, side::at);
    }

    // --- the hands ---

    @Override
    public DiceGather gathering(long now) {
        return gather != null && gather.active(gather.elapsed(now)) ? gather : null;
    }

    @Override
    public Matrix4f cup(long now) {
        return gathering(now) == null ? null : gather.cup(gather.elapsed(now), outside);
    }

    @Override
    public void sit(Sitting way) {
        ready[0] = way.ready(true);
        ready[1] = way.ready(false);
        if (outside) home = PouchMotion.Home.seat(way.spot());
    }

    @Override
    public float rise(long now) {
        return !outside ? 0 : back != null ? back.rise(since(now)) : PouchMotion.rise(time(now));
    }

    @Override
    public Vector3f gaze(long now) {
        return PouchMotion.PLACE;
    }

    @Override
    public Vector3f hand(boolean left, long now) {
        Vector3f rest = !outside ? PickingHands.home(left)
                : new Vector3f(ready[left ? 0 : 1]).lerp(PlayerReach.support(left), rise(now));
        if (exchange != null && exchange.active(now)) return exchange.wrist(exchange.left(true) == left, now, rest);
        var arms = outside ? Grip.Arms.OTHERS : Grip.Arms.OWN;
        float t = time(now);
        if (left) {
            return (back != null ? back.left(since(now), rest, arms, home) : PouchMotion.left(t, rest, arms, home)).add(aside(now));
        }
        Vector3f hand = back != null ? back.right(since(now), rest, arms) : PouchMotion.right(t, rest, arms);
        // The whole arm of another person is to be seen, and it lies on the board.
        if (outside && back != null) hand.y = Math.max(hand.y, PALM);
        if (moving < 0) return hand;
        float age = now - moveStart;
        if (returning && age >= finish) return hand;
        float hold = (returning ? 1 : Ease.smooth(age / contact))
                * (finish == landing ? 1 : 1 - Ease.smooth((age - landing) / (finish - landing)));
        float up = raised(now);
        return hand.lerp(carried(now).add(.103f, .135f - .181f * up, .035f - .052f * up), hold)
                .add(0, .47f * hold * (1 - hold), 0);
    }

    /**
     * The arm of the viewer's own hand.
     *
     * @param up how far they look up from the board, 0..1
     */
    Matrix4f arm(boolean left, long now, float up) {
        if (gathering(now) != null) return gather.arm(left, gather.elapsed(now));
        Vector3f at = hand(left, now);
        Matrix4f arm = CupThrow.reach(at, Grip.Arms.OWN.way(at, left), left);
        // The fist stays, the sleeve extends past the near edge of the overhead view.
        float extra = .56f * Ease.smooth((.33f - at.z) / .79f) + 1.1f * up;
        return arm.translate(0, .75f, 0).scale(1, 1 + extra, 1).translate(0, -.75f, 0);
    }

    private Vector3f carried(long now) {
        float u = Ease.smooth((now - moveStart - contact) / (float) (landing - contact));
        return new Vector3f(from).lerp(to, u).add(0, .56f * u * (1 - u), 0);
    }

    /** How far the moving die has been lifted out of its place, 0..1. */
    private float raised(long now) {
        float u = Ease.smooth((now - moveStart - contact) / (float) (landing - contact));
        return returning ? 1 - u : u;
    }

    // --- the dice ---

    /** Whether this die lies with those of the pouch. Those with a number past the pouch are the six ordinary ones. */
    private boolean apart(int i) {
        return i < count() ? pouch.slot(i) < 0 : pouch.row().get(i - count()) >= 0;
    }

    /** Everything comes out of the pouch; the row goes back into it only when the choice is dropped. */
    private boolean packs(int i) {
        return apart(i) || closed < 0 || pouch.end() == Pouch.End.CANCEL;
    }

    /** The place of the pouch, or the size of the pouch plus the place in the row. */
    private int place(int i) {
        if (i < count()) return pouch.slot(i) < 0 ? i : count() + pouch.slot(i);
        int guest = pouch.row().get(i - count());
        return guest < 0 ? i : guest;
    }

    private Vector3f rest(int i) {
        int place = place(i);
        return place < count() ? PouchMotion.spot(place) : PouchMotion.row(place - count());
    }

    private DieKind kind(int i) {
        return i < count() ? pouch.dice().get(i) : DieKind.ORDINARY;
    }

    /** All of it once more, after its owner has turned away. */
    void render(float scale, PoseStack pose, SubmitNodeCollector buffers, int light) {
        render(Util.getMillis(), scale, null, null, pose, buffers, light);
    }

    /**
     * @param scale  how large it all is drawn, 0..1
     * @param toClip projects the dice for the mouse of their owner, or null
     */
    void render(long now, float scale, Matrix4f toClip, ScreenSpot @Nullable [] hits, PoseStack pose, SubmitNodeCollector buffers,
            int light) {
        float ease = 1 - (float) Math.exp(-Math.max(0, now - lastFrame) / 62f);
        lastFrame = now;
        if (returning && now >= moveStart + finish) {
            moving = -1;
            returning = false;
        }
        yaw += (pouch.yaw() - yaw) * (outside ? ease : 1);
        pitch += (pouch.pitch() - pitch) * (outside ? ease : 1);
        if (exchange != null && !exchange.active(now)) exchange = null;
        float t = time(now);
        var bag = bag(now);
        boolean gone = closed >= 0 && now >= closed + away();
        if (outside ? out(now) : !gone && (back != null || t > PouchMotion.GRAB - 40)) leather(bag, scale, pose, buffers, light);
        for (int i = 0; i < count() + Pouch.ROW; i++) {
            if (hits != null) hits[i].hide();
            boolean packs = packs(i);
            if (packs && (gone || !PouchMotion.visible(bag))) continue;
            if (!packs && gather != null && now >= gather.start) continue;
            Vector3f p = rest(i);
            float size = Board.DIE * scale;
            var turn = new Quaternionf().rotateY(apart(i) && i < count() ? .3f * Mth.sin(i * 7) : 0);
            if (packs && back != null) {
                var way = back.die(i, since(now));
                turn = back.turned(i, since(now), turn);
                p = new Vector3f(way.x, way.y, way.z);
                size *= way.w;
            } else if (packs && t < PouchMotion.READY) {
                var way = motion.die(place(i), t, p);
                turn = motion.turned(place(i), t, p, turn);
                p = new Vector3f(way.x, way.y, way.z);
                size *= motion.size(t, place(i));
            } else if (exchange != null && (i == exchange.special() || i == exchange.ordinary())) {
                boolean personal = i < count();
                p = exchange.position(personal, now);
                turn.slerp(new Quaternionf(), personal ? exchange.amount(true, now) : 0);
            } else if (i == moving) {
                p = carried(now);
                turn.slerp(new Quaternionf().rotateY(yaw).rotateX(pitch), raised(now));
            }
            lifts[i] += ((hover == i ? .018f : 0) - lifts[i]) * ease;
            p.y += lifts[i];
            Vec3 at = side.at(p);
            // In the pouch it lies in the shadow of that.
            boolean within = packs && (back != null ? back.inside(i, since(now)) > .5f : t < motion.left(place(i)));
            if (!within) Props.shadow(pose, buffers, at, size, light, side.surface());
            if (hits != null) hits[i].project(toClip, pose, at);
            Quaternionf lies = new Quaternionf(side.turn()).mul(turn).mul(Board.FACE_UP[i < count() ? i % 6 : i - count()]);
            Props.die(kind(i), at, lies, size, pose, buffers, light);
        }
        loading(now, scale, pose, buffers, light);
    }

    private void leather(PouchMotion.Bag bag, float scale, PoseStack pose, SubmitNodeCollector buffers, int light) {
        Vec3 at = side.at(bag.at());
        Vector3f belly = bag.point(new Vector3f(0, .1f, 0));
        if (Math.max(Math.abs(belly.x), Math.abs(belly.z)) < .8f) {
            Props.shadow(pose, buffers, side.at(belly.add(0, .02f, 0)), .27f * scale, light, side.surface());
        }
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.scale(1, bag.flat(), 1);
        pose.last().rotate(side.turn());
        pose.last().rotate(bag.turn());
        Vector3f shape = bag.shape().mul(scale);
        pose.scale(shape.x, shape.y, shape.z);
        Props.pouch(make, bag.loose(), pose, buffers, light);
        pose.popPose();
    }

    // The row on its way into the cup.
    private void loading(long now, float scale, PoseStack pose, SubmitNodeCollector buffers, int light) {
        if (gathering(now) == null) return;
        int ms = gather.elapsed(now);
        for (int slot = 0; slot < Pouch.ROW; slot++) {
            if (!gather.visible(slot, ms)) continue;
            Vec3 at = side.at(gather.position(slot, ms));
            if (!gather.released(slot, ms)) Props.shadow(pose, buffers, at, Board.DIE * scale, light, side.surface());
            Quaternionf turn = new Quaternionf(side.turn()).rotateY(gather.yaw(slot, ms, 0))
                    .mul(Board.FACE_UP[pouch.face(slot) - 1]);
            Props.die(pouch.kind(slot), at, turn, Board.DIE * scale, pose, buffers, light);
        }
        int inside = 0;
        while (inside < packed.length && ms >= gather.landing(inside)) inside++;
        Props.cup(make, side, gather.cup(ms, outside).scale(scale), packed, inside, pose, buffers, light);
    }
}
