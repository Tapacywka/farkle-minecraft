package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.game.DieKind;
import dev.farkle.table.Pouch;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static dev.farkle.client.PickingHands.smooth;

/**
 * A dice pouch in use at a table: the leather, the dice and the hands of its owner. The owner's own view and that of
 * the others differ only in the place where the hands rest and in how a die is held up to look at it.
 */
final class PouchSpread implements Handwork {
    /** A place at the table: the middle of the board relative to the block, and the turn of its owner's table space. */
    record Side(Vec3 middle, Quaternionf turn) {
        Vec3 at(Vector3f p) {
            Vector3f w = turn.transform(new Vector3f(p));
            return middle.add(w.x, w.y, w.z);
        }
    }

    private static final Vector3f OWN_VIEW = new Vector3f(0, .92f, .48f), HELD = new Vector3f(.06f, .40f, .80f);
    private final Side side;
    private final boolean outside;
    private final TableAudio audio;
    private final PouchMotion motion;
    private final long opened;
    private Pouch pouch;
    private long closed = -1;
    /** How it is put away. One that is still being opened then goes back the way it came, which is null here. */
    private PouchReturn back;
    private float undone;
    private PouchMotion.Exchange exchange;
    // A die on its way to the eyes of its owner or back.
    private int moving = -1, contact, landing, finish;
    private long moveStart;
    private Vector3f from, to;
    private boolean returning;
    private float yaw, pitch;
    private final float[] lifts;
    private long lastFrame;
    int hover = -1;
    private DiceGather gather;
    private FarkleSession.PackedDie[] packed;

    PouchSpread(Pouch pouch, Side side, boolean outside, TableAudio audio, long opened, long now) {
        this.pouch = pouch;
        this.side = side;
        this.outside = outside;
        this.audio = audio;
        this.opened = opened;
        motion = new PouchMotion(count());
        lifts = new float[count() + Pouch.ROW];
        if (now >= opened + PouchMotion.OPENING) return;
        Vec3 place = side.at(PouchMotion.PLACE);
        audio.pouch(opened + ms(PouchMotion.GRAB), side.at(PouchMotion.bag(PouchMotion.GRAB).at()), .19f);
        audio.touch(opened + ms(PouchMotion.SET), place, true);
        audio.pouch(opened + ms(PouchMotion.NECK + 40), place, .19f);
        audio.pour(opened + ms(PouchMotion.POUR + 90), place, count() + Pouch.ROW);
        audio.pouch(opened + ms(PouchMotion.LAID - 60), place, .12f);
        for (int i = 0; i < count() + Pouch.ROW; i++) audio.placed(opened + ms(motion.landing(i)), side.at(rest(i)), count() + Pouch.ROW);
    }

    Pouch pouch() {
        return pouch;
    }

    int count() {
        return pouch.dice().size();
    }

    // --- what happens ---

    private static int ms(int moment) {
        return Math.round(moment * PouchMotion.PACE);
    }

    /** The moment of the opening that is shown now, unless the pouch is put away. */
    private float time(long now) {
        float t = Math.clamp(((closed < 0 ? now : closed) - opened) / PouchMotion.PACE, 0, PouchMotion.READY);
        return closed < 0 ? t : Math.max(0, t - (now - closed) / PouchMotion.PACE);
    }

    private PouchMotion.Bag bag(long now) {
        return back != null ? back.bag(now - closed) : PouchMotion.bag(time(now));
    }

    /** How long it takes to put it away. */
    private int away() {
        return back != null ? back.duration : Math.round(undone * PouchMotion.PACE);
    }

    /** Whether the last thing its owner did is still being shown. */
    boolean busy(long now) {
        return opening(now) || closed >= 0 || now < moveStart + finish
                || exchange != null && exchange.active(now);
    }

    boolean closing() {
        return closed >= 0;
    }

    /** The dice are chosen and the rest goes back into the pouch. That is when the stranger begins to appear. */
    boolean hiding(long now) {
        return closed >= 0 && pouch.end() == Pouch.End.THROW && now >= closed;
    }

    /** The pouch leaves the board, and its owner looks up at whoever has come. */
    boolean lifted(long now) {
        return hiding(now) && now >= closed + (back == null ? 0 : back.look());
    }

    /** How far the hands have gone with the pouch, 0..1. */
    float leaving(long now) {
        return smooth((now - closed - away() + 420) / 400f);
    }

    boolean opening(long now) {
        return now < opened + PouchMotion.OPENING;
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
    FarkleSession.PackedDie[] packed() {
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
        var row = new java.util.ArrayList<>(pouch.row());
        row.set(slot, taking ? die : -1);
        pouch = new Pouch(pouch.dice(), java.util.List.copyOf(row), -1, 0, 0, pouch.end(), pouch.opened());
        exchange = new PouchMotion.Exchange(die, count() + slot, slot, now, taking);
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

    // It takes the same time from every point of view.
    private void carry(int die, Vector3f a, Vector3f b, Vector3f place, long now) {
        moving = die;
        moveStart = now;
        from = a;
        to = b;
        int reach = Math.round(210 * PickingHands.home(false).distance(place));
        contact = returning ? 0 : 280 + reach;
        landing = contact + 420 + Math.round(240 * OWN_VIEW.distance(place));
        finish = landing + (returning ? 300 + reach : 0);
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
            back = new PouchReturn(rests);
            for (int i = 0; i < back.sweeps(); i++) audio.gather(closed + back.stroke(i) + 90, place, 2);
            for (int i = 0; i < rests.length; i++) if (rests[i] != null) audio.placed(closed + back.falls(i), place, count() + Pouch.ROW);
            audio.pouch(closed + back.drawn(), place, .19f);
        }
        audio.pouch(closed + away() - 330, side.at(PouchMotion.bag(PouchMotion.GRAB).at()), .19f);
        if (end != Pouch.End.STOW) return;
        Vector3f[] row = new Vector3f[Pouch.ROW];
        for (int i = 0; i < row.length; i++) row[i] = PouchMotion.row(i);
        gather = new DiceGather(closed + away(), row, true, outside ? DiceGather.CALM : DiceGather.OWN);
        packed = new FarkleSession.PackedDie[gather.count];
        for (int i = 0; i < packed.length; i++) {
            int slot = gather.die(i);
            packed[i] = new FarkleSession.PackedDie(pouch.kind(slot), new Quaternionf()
                    .rotationY(gather.yaw(slot, gather.withdraw, 0)).mul(FarkleSession.FACE_UP[pouch.face(slot) - 1]));
        }
        Vec3 cup = side.at(CupThrow.REST);
        audio.pickup(gather.at(gather.leave), cup);
        audio.gather(gather.at(gather.contact(gather.first())), side.at(row[gather.first()]), packed.length);
        audio.load(gather, side::at);
        audio.putAway(gather.at(gather.down), cup);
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
    public float rise(long now) {
        return !outside ? 0 : back != null ? back.rise(now - closed) : PouchMotion.rise(time(now));
    }

    @Override
    public Vector3f gaze(long now) {
        return PouchMotion.PLACE;
    }

    @Override
    public Vector3f hand(boolean left, long now) {
        Vector3f rest = !outside ? PickingHands.home(left) : PlayerReach.rest(left).lerp(PlayerReach.support(left), rise(now));
        if (exchange != null && exchange.active(now)) return exchange.wrist(exchange.left(true) == left, now, rest);
        float t = time(now);
        Vector3f hand = back != null ? left ? back.left(now - closed, rest) : back.right(now - closed, rest)
                : left ? PouchMotion.left(t, rest) : PouchMotion.right(t, rest);
        if (left || moving < 0) return hand;
        float age = now - moveStart;
        if (returning && age >= finish) return hand;
        float hold = (returning ? 1 : smooth(age / contact)) * (finish == landing ? 1 : 1 - smooth((age - landing) / (finish - landing)));
        float up = raised(now);
        return hand.lerp(carried(now).add(.103f, .135f - .181f * up, .035f - .052f * up), hold).add(0, .47f * hold * (1 - hold), 0);
    }

    /**
     * The arm of the viewer's own hand.
     *
     * @param up how far they look up from the board, 0..1: then more of the sleeve would be seen
     */
    Matrix4f arm(boolean left, long now, float up) {
        if (gathering(now) != null) return gather.arm(left, gather.elapsed(now));
        Vector3f at = hand(left, now);
        Matrix4f arm = CupThrow.reach(at, new Vector3f(at).sub(left ? -.78f : .78f, .55f, 1.62f).normalize(), left);
        // Keep the fist fixed and extend the sleeve past the near edge of the overhead view.
        float extra = .56f * smooth((.33f - at.z) / .79f) + 1.1f * up;
        return arm.translate(0, .75f, 0).scale(1, 1 + extra, 1).translate(0, -.75f, 0);
    }

    private Vector3f carried(long now) {
        float u = smooth((now - moveStart - contact) / (float) (landing - contact));
        return new Vector3f(from).lerp(to, u).add(0, .56f * u * (1 - u), 0);
    }

    /** How far the moving die has been lifted out of its place, 0..1. */
    private float raised(long now) {
        float u = smooth((now - moveStart - contact) / (float) (landing - contact));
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

    /** @param toClip projects the dice for the mouse of their owner, or null */
    void render(long now, Matrix4f toClip, FarkleSession.Die[] hits, PoseStack pose, MultiBufferSource buffers, int light) {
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
        if (!gone && (back != null || t > PouchMotion.GRAB - 40)) bag(bag, pose, buffers, light);
        for (int i = 0; i < count() + Pouch.ROW; i++) {
            if (hits != null) hits[i].screenR = 0;
            boolean packs = packs(i);
            if (packs && (gone || !PouchMotion.visible(bag))) continue;
            if (!packs && gather != null && now >= gather.start) continue;
            Vector3f p = rest(i);
            float size = FarkleSession.DIE;
            var turn = new Quaternionf().rotateY(apart(i) && i < count() ? .30f * Mth.sin(i * 7) : 0);
            if (packs && back != null) {
                var way = back.die(i, now - closed);
                turn = back.turned(i, now - closed, turn);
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
            boolean within = packs && (back != null ? back.inside(i, now - closed) > .5f : t < motion.left(place(i)));
            if (!within) DiceTableRenderer.shadow(pose, buffers, at, size, light, (float) side.middle().y);
            pose.pushPose();
            pose.translate(at.x, at.y, at.z);
            if (toClip != null) DiceTableRenderer.project(toClip, pose, hits[i]);
            pose.mulPose(side.turn());
            pose.mulPose(turn);
            pose.mulPose(FarkleSession.FACE_UP[i < count() ? i % 6 : i - count()]);
            pose.scale(size, size, size);
            DiceTableRenderer.die(kind(i), pose, buffers, light);
            pose.popPose();
        }
        loading(now, pose, buffers, light);
    }

    private void bag(PouchMotion.Bag bag, PoseStack pose, MultiBufferSource buffers, int light) {
        Vec3 at = side.at(bag.at());
        Vector3f belly = bag.point(new Vector3f(0, .1f, 0));
        if (Math.max(Math.abs(belly.x), Math.abs(belly.z)) < .8f) {
            DiceTableRenderer.shadow(pose, buffers, side.at(belly.add(0, .02f, 0)), .27f, light, (float) side.middle().y);
        }
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.scale(1, bag.flat(), 1);
        pose.mulPose(side.turn());
        pose.mulPose(bag.turn());
        pose.scale(bag.size(), bag.size(), bag.size());
        DiceTableRenderer.bag(Sack.shaped(bag.loose(), bag.empty()), pose, buffers, light, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    // The row on its way into the cup.
    private void loading(long now, PoseStack pose, MultiBufferSource buffers, int light) {
        if (gathering(now) == null) return;
        int ms = gather.elapsed(now);
        for (int slot = 0; slot < Pouch.ROW; slot++) {
            if (!gather.visible(slot, ms)) continue;
            Vec3 at = side.at(gather.position(slot, ms));
            if (!gather.released(slot, ms)) DiceTableRenderer.shadow(pose, buffers, at, FarkleSession.DIE, light, (float) side.middle().y);
            pose.pushPose();
            pose.translate(at.x, at.y, at.z);
            pose.mulPose(side.turn());
            pose.mulPose(new Quaternionf().rotationY(gather.yaw(slot, ms, 0)));
            pose.mulPose(FarkleSession.FACE_UP[pouch.face(slot) - 1]);
            pose.scale(FarkleSession.DIE, FarkleSession.DIE, FarkleSession.DIE);
            DiceTableRenderer.die(pouch.kind(slot), pose, buffers, light);
            pose.popPose();
        }
        Matrix4f cup = gather.cup(ms, outside);
        int inside = 0;
        while (inside < packed.length && ms >= gather.landing(inside)) inside++;
        DiceTableRenderer.cup(side, cup, packed, inside, pose, buffers, light);
    }
}
