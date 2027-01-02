package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.FarkleMod;
import dev.farkle.game.DieKind;
import dev.farkle.game.Stake;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * What the two sides play for, as it lies on the table. In the beginning everybody lays theirs out at their left hand.
 * When the match is over the loser pushes theirs to the middle and the winner draws everything in. Each side has a table
 * space of its own; times are in milliseconds.
 */
final class Stakes {
    /** The middle of the emeralds, and where the dice are from there: that of the stake and one that is added to it. */
    static final Vector3f PLACE = new Vector3f(-.615f, 0, .2f);
    private static final Vector3f DIE = new Vector3f(.005f, Board.DIE / 2, .185f), GIFT = new Vector3f(.13f, Board.DIE / 2, .1f);
    /** Where the winner takes over what the loser has pushed there. */
    static final Vector3f MIDDLE = new Vector3f(-.12f, 0, -.03f);
    /** The laps of their owners, below the edge of the table and in the viewer's own case below the picture. */
    private static final Vector3f LAP = new Vector3f(-.3f, -.13f, .98f), OWN_LAP = new Vector3f(-.36f, -.38f, 1.25f);
    /** Where the left hand is while it moves them. */
    static final Vector3f GRIP = new Vector3f(.04f, .135f, .03f);
    private static final Identifier EMERALD = FarkleMod.id("emerald");
    /** How far from the middle the emeralds lie, and how large the picture of one of them is. */
    private static final float WIDE = .062f, LONG = .118f, GEM = .128f;
    /** A stone is cut in steps, and this thick in the middle. */
    static final float THICK = 3.1f / 16 * GEM;
    /** Two stones closer to each other than this lie one upon the other. */
    static final float REACH = .07f;
    private static final int COME = 340, GO = 340;
    /** The viewer is not in such a hurry as with dice, and others take their time. */
    private static final float PACE = .85f;
    static final float CALM = Tempo.time(1.65f);
    private static final long NEVER = Long.MAX_VALUE / 2;

    /** One emerald, relative to the middle of all. */
    record Gem(Vector3f at, Quaternionf turn) {
    }

    /** A stake is moved from one place to another. */
    private record Way(long start, int time, Vector3f from, Vector3f to, boolean over) {
        Vector3f at(long now) {
            float u = Ease.soft((now - start) / (float) time, 0, 1);
            return new Vector3f(from).lerp(to, u).add(0, RowMove.height(u, over), 0);
        }

        long end() {
            return start + time;
        }
    }

    /** One side: its stake and the hands of the one who sits there. */
    private static final class Side implements Handwork {
        final Stake stake;
        final List<Gem> gems;
        /** Empty as long as the stake is still in the pockets of its owner. */
        final List<Way> ways = new ArrayList<>();
        final QuietHands hands;
        final PickingHands own;
        /** Where its owner takes it from and puts it. */
        final Vector3f lap;
        final float pace;
        /** Since when and until when each hand has something to do here, the left one first. */
        private final long[] from = {Long.MIN_VALUE / 2, Long.MIN_VALUE / 2}, until = from.clone();

        Side(Stake stake, boolean viewer, long seed) {
            this.stake = stake;
            gems = heap(stake.emeralds(), seed);
            hands = viewer ? null : new QuietHands();
            own = viewer ? new PickingHands() : null;
            pace = viewer ? PACE : CALM;
            lap = new Vector3f(viewer ? OWN_LAP : LAP);
        }

        int take() {
            return Math.round(QuietHands.TAKE * pace);
        }

        /** The hand goes to something, takes it and carries it; what it carries goes this way. */
        Way carry(Vector3f a, Vector3f b, boolean over, boolean left, long now) {
            Way way = new Way(now + take(), Math.round(QuietHands.CARRY * pace), a, b, over);
            if (hands != null) hands.move(grip(a, left), grip(b, left), over, left, pace, now);
            else own.move(grip(a, left), grip(b, left), over, left, pace, now);
            int i = left ? 0 : 1;
            if (now > until[i] + GO) from[i] = now;
            until[i] = way.end();
            return way;
        }

        // The viewer's own hand stays above the edge of the table.
        private Vector3f grip(Vector3f at, boolean left) {
            return new Vector3f(at.x + (left ? GRIP.x : -GRIP.x), GRIP.y + (hands == null ? 0 : at.y), at.z + GRIP.z);
        }

        @Nullable Vector3f at(long now) {
            Way way = null;
            for (Way next : ways) if (next.start <= now) way = next;
            return way == null ? null : way.at(now);
        }

        boolean still(long now) {
            return ways.isEmpty() || now >= ways.getLast().end();
        }

        boolean busy(long now) {
            return hands != null && (hands.busy(true, now) || hands.busy(false, now));
        }

        @Override
        public void sit(Sitting way) {
            hands.sit(way);
            lap.set(way.lap());
        }

        @Override
        public Vector3f hand(boolean left, long now) {
            return hands.point(left, null, now);
        }

        @Override
        public @Nullable Vector3f gaze(long now) {
            return still(now) ? null : at(now);
        }
    }

    private final Side[] sides = new Side[2];
    private boolean taken;
    private int loser;
    private @Nullable DieKind gift;
    private long giftFrom;
    private long left = NEVER;

    /**
     * @param stakes that of the near side and that of the far side
     * @param viewer whether the near side is played by the viewer
     */
    Stakes(List<Stake> stakes, boolean viewer, long seed) {
        for (int side = 0; side < 2; side++) sides[side] = new Side(stakes.get(side), viewer && side == 0, seed + side);
    }

    /** Each lies on the table or on those below it, leaning away from them. Of many not every one is shown. */
    static List<Gem> heap(int emeralds, long seed) {
        int count = emeralds <= 12 ? emeralds : 12 + Math.round((emeralds - 12) * .16f);
        Random rng = new Random(seed);
        List<Gem> gems = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Vector3f best = null;
            Gem below = null;
            for (int tries = 0; tries < 24; tries++) { // it slides to where it can lie lowest
                float angle = rng.nextFloat() * (float) (2 * Math.PI), out = (float) Math.sqrt(rng.nextFloat()) * (1 - .35f * i / count);
                var at = new Vector3f(WIDE * out * (float) Math.cos(angle), THICK * .5f, LONG * out * (float) Math.sin(angle));
                Gem under = null;
                for (Gem gem : gems) {
                    float near = (float) Math.hypot(at.x - gem.at.x, at.z - gem.at.z) / REACH;
                    float on = near >= 1 ? 0 : gem.at.y + THICK * .75f * (float) Math.sqrt(1 - .8f * near * near);
                    if (on <= at.y) continue;
                    at.y = on;
                    under = gem;
                }
                if (best != null && at.y >= best.y) continue;
                best = at;
                below = under;
            }
            Vector3f up = below == null ? new Vector3f(rng.nextFloat() - .5f, 4, rng.nextFloat() - .5f)
                    : new Vector3f(best.x - below.at.x, REACH * 1.9f, best.z - below.at.z);
            gems.add(new Gem(best, new Quaternionf().rotationTo(new Vector3f(0, 1, 0), up.normalize())
                    .rotateY(rng.nextFloat() * (float) (2 * Math.PI)).rotateX((float) Math.PI / 2)));
        }
        return gems;
    }

    private static Vector3f across(Vector3f p) {
        return new Vector3f(-p.x, p.y, -p.z);
    }

    boolean isEmpty() {
        return sides[0].stake.isEmpty() && sides[1].stake.isEmpty();
    }

    Stake of(int side) {
        return sides[side].stake;
    }

    /** Both together. */
    Stake pot() {
        return sides[0].stake.plus(sides[1].stake);
    }

    /** Where the stake of this side is, in the table space of its owner, or null before it is on the table. */
    @Nullable Vector3f place(int side, long now) {
        return sides[side].at(now);
    }

    /** How the one of this side sits, who is not the viewer. */
    void sit(int side, Sitting way) {
        if (sides[side].hands != null) sides[side].sit(way);
    }

    // --- what happens to them ---

    /** This one has been there for a while. */
    void lie(int side, long now) {
        if (sides[side].ways.isEmpty()) sides[side].ways.add(new Way(now - 60_000, 1, LAP, PLACE, true));
    }

    /** Its owner lays it out, unless that has been done. */
    void lay(int side, TableAudio audio, TableSide place, long now) {
        Side at = sides[side];
        if (at.stake.isEmpty() || !at.ways.isEmpty()) return;
        at.ways.add(at.carry(at.lap, PLACE, true, true, now));
        audio.gems(at.ways.getLast().end() - 60, place.at(PLACE), at.stake.emeralds());
    }

    boolean laid(long now) {
        for (Side side : sides) if (!side.stake.isEmpty() && (side.ways.isEmpty() || !side.still(now))) return false;
        return true;
    }

    /**
     * Everything goes to one side.
     *
     * @param pushes whether the loser is there to move theirs to the middle; without them it goes there by itself
     * @param gift   a die the loser adds, or null
     */
    void take(int winner, boolean pushes, @Nullable DieKind gift, TableAudio audio, TableSide place, long now) {
        if (taken || isEmpty() || left != NEVER) return;
        taken = true;
        this.gift = gift;
        loser = 1 - winner;
        for (int side = 0; side < 2; side++) lie(side, now);
        Side won = sides[1 - winner], back = sides[winner];
        Side pushing = pushes ? won : new Side(Stake.NONE, true, 0); // nobody to wait for
        Way push = pushing.carry(PLACE, MIDDLE, false, true, now);
        won.ways.add(push);
        giftFrom = push.start;
        // The right hand is there when the other one lets go. Seen from across the table right is left.
        long reach = push.end() - back.take();
        Vector3f lap = back.lap;
        Way home = back.carry(across(MIDDLE), new Vector3f(-lap.x, lap.y, lap.z), true, false, reach);
        won.ways.add(new Way(home.start, home.time, across(home.from), across(home.to), true));
        back.ways.add(back.carry(PLACE, lap, true, true, reach));
        audio.gems(push.start, place.at(across(PLACE)), won.stake.emeralds());
        audio.gems(home.start, place.at(across(MIDDLE)), pot().emeralds());
    }

    /** The match is not shown any more. */
    void leave(long now) {
        if (left == NEVER && !taken) left = now;
    }

    /** Nothing of them is left on the table. */
    boolean gone(long now) {
        return isEmpty() || (taken ? sides[0].still(now) && sides[1].still(now) : now >= left + FadingDice.FADE_MS);
    }

    // --- the hands ---

    /** What somebody other than the viewer does with a stake now, or null. */
    @Nullable Handwork work(int side, long now) {
        return sides[side].busy(now) ? sides[side] : null;
    }

    /** Whether the viewer has a hand in this right now. */
    boolean moves(long now) {
        Side viewer = sides[0];
        return viewer.own != null && now >= Math.min(viewer.from[0], viewer.from[1])
                && now < Math.max(viewer.until[0], viewer.until[1]) + GO;
    }

    /**
     * One of the viewer's own arms while it is needed here, or null.
     *
     * @param there it is above the table already
     */
    @Nullable Matrix4f arm(boolean useLeft, boolean there, long now) {
        Side viewer = sides[0];
        int i = useLeft ? 0 : 1;
        if (viewer.own == null || now < viewer.from[i] || now >= viewer.until[i] + GO) return null;
        float presence = (there ? 1 : Ease.smooth((now - viewer.from[i]) / (float) COME))
                * (1 - Ease.smooth((now - viewer.until[i]) / (float) GO));
        return viewer.own.pose(useLeft, null, presence, now);
    }

    // --- drawing ---

    void render(TableSide near, TableSide far, long now, PoseStack pose, SubmitNodeCollector buffers, int light) {
        float size = 1 - Ease.smooth((now - left) / (float) FadingDice.FADE_MS);
        if (isEmpty() || gone(now) || size <= 0) return;
        for (int i = 0; i < 2; i++) {
            Side side = sides[i];
            TableSide place = i == 0 ? near : far;
            Vector3f at = side.stake.isEmpty() && gift == null ? null : side.at(now);
            if (at == null) continue;
            List<Vector3f> dice = new ArrayList<>();
            List<DieKind> kinds = new ArrayList<>(side.stake.dice());
            for (int n = 0; n < kinds.size(); n++) dice.add(DIE);
            float added = gift == null || side != sides[loser] ? 0 : Ease.smooth((now - giftFrom + 160) / 160f);
            if (added > 0) {
                kinds.add(gift);
                dice.add(GIFT);
            }
            // No shadow falls on the table from below it.
            if (at.y > -.01f) {
                if (!side.gems.isEmpty()) for (int half = -1; half <= 1; half += 2) {
                    Props.shadow(pose, buffers, place.at(new Vector3f(at).add(0, .06f, half * .05f)), .13f * size, light,
                            near.surface());
                }
                for (Vector3f die : dice) {
                    Props.shadow(pose, buffers, place.at(new Vector3f(at).add(die)), Board.DIE * size, light, near.surface());
                }
            }
            pose.pushPose();
            place.enter(pose);
            pose.translate(at.x, at.y, at.z);
            pose.scale(size, size, size);
            for (Gem gem : side.gems) gem(gem, pose, buffers, light);
            for (int n = 0; n < kinds.size(); n++) {
                float whole = n < side.stake.dice().size() ? 1 : added;
                Props.die(kinds.get(n), new Vec3(dice.get(n)), new Quaternionf().rotationY(.35f + 1.1f * n), Board.DIE * whole,
                        pose, buffers, light);
            }
            pose.popPose();
        }
    }

    private static void gem(Gem gem, PoseStack pose, SubmitNodeCollector buffers, int light) {
        pose.pushPose();
        pose.translate(gem.at.x, gem.at.y, gem.at.z);
        pose.last().rotate(gem.turn);
        pose.scale(GEM, GEM, GEM);
        pose.translate(-.5f, -.5f, -.5f);
        TableModels.draw(EMERALD, pose, buffers, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
