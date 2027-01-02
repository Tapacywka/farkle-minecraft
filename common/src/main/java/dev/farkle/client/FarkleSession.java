package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.DicePouch;
import dev.farkle.FarkleConfig;
import dev.farkle.block.DiceTableBlockEntity;
import dev.farkle.game.DieKind;
import dev.farkle.game.FarkleGame;
import dev.farkle.game.FarkleRules;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.MatchState;
import dev.farkle.game.PouchKind;
import dev.farkle.game.Stake;
import dev.farkle.game.TurnStep;
import dev.farkle.table.Pouch;
import dev.farkle.table.TableNet;
import dev.farkle.table.TableNet.Request;
import dev.farkle.table.TableNet.Rival;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import java.util.stream.IntStream;

/**
 * What the player sees of a match. It follows the steps of the server at the pace of the animations.
 */
public final class FarkleSession implements Handwork {
    /** Something that is still drawn for a moment, at this part of its size. */
    private interface Remnant {
        void render(float size, PoseStack pose, SubmitNodeCollector buffers, int light);
    }

    /** How long what the bot has picked takes to its row. */
    private static final int HOP_MS = 500;
    private static final int NUDGE_MS = 140;
    final BlockPos table;
    /** The middle of the playing field, relative to the block of the table. */
    private final Vec3 center;
    /** From the near side towards the far edge. */
    private Vec3 forward = new Vec3(0, 0, 1);
    final TableAudio audio = new TableAudio();
    final TableCamera camera = new TableCamera();

    // The match, as far as it has been shown.
    FarkleGame game;
    private int move;
    /** Received from the server but not shown yet. */
    private final Queue<TurnStep> steps = new ArrayDeque<>();
    /** What the server has said last about the match and the other person. */
    private TableNet.@Nullable State told;
    /** The other person at the table; null against the bot. */
    @Nullable Rival rival;
    /** An onlooker's copy: both sides are played by others, and the near one is that of the host. */
    private TableNet.@Nullable Shown watched;
    /** The side that wins as soon as what is under way has been seen, or -1 while the match goes on. */
    private int endsFor = -1;
    /** What the two play for. */
    Stakes stakes = new Stakes(Stake.NOTHING, false, 0);
    /** The make of the cups of this match. */
    private List<PouchKind> cups = PouchKind.BOTH_PLAIN;
    /** Ticks to wait for somebody who is about to sit down and lay out theirs. */
    private int patience;
    /** A die that the loser adds to it, or null. */
    @Nullable DieKind gift;
    private final DecisionClock clock = new DecisionClock();
    /** The turn has ended because its time was up. */
    boolean late;
    /** The other side is played by somebody of this world, whose choices are known in advance. */
    private boolean byGuest;
    private @Nullable UUID partner;

    // Before a match and after it.
    boolean configuring = true;
    /** The viewer chooses from their own pouch. */
    @Nullable PouchSelection selection;
    /** The viewer's own dice that wait in the cup for an opponent. */
    private PackedDie @Nullable [] stowed;
    /** They go back into the pouch. */
    private @Nullable CupUnload unload;
    /** What the viewer had before them when they turned away from the table. It becomes smaller until it is gone. */
    private @Nullable Remnant remnant;
    private long remnantFrom;
    /** An onlooker still sees these dice being laid out for the opening throw. */
    private @Nullable PouchSpread row;
    /** The server has yet to say whether the one the viewer has asked will come. */
    boolean asking;
    /** The screen of the table is open. */
    private boolean showing;
    /** The viewer has got up from a match that was over. */
    private boolean resultSeen;

    // What is under way: ticks to wait until the next step, and the moment that is drawn, taken once a frame.
    private int wait;
    private long frameTime;
    /** Whose throw is on the table. Their side is the near one in table space. */
    private int actor = FarkleGame.HOST;
    /** The start of the throw with the cup, which may lie in the future while dice are set aside, or -1. */
    private long throwStart = -1;
    /** The result of the coming throw has arrived; it lies on the board. */
    private boolean confirmed, released;
    /** The viewer stays leaned in until the picked dice reach their row. */
    private long setAsideUntil;
    /** The hands have let go of the dice of the last turn. */
    private long withdrawAt = Long.MIN_VALUE / 2;

    // The dice, on the board and in the cups.
    final TableDie[] dice = new TableDie[6];
    final FadingDice fading = new FadingDice();
    private int nextSlot;
    private @Nullable DiceGather gather;
    private @Nullable CupLoad load;
    private final PackedDie[][] packed = new PackedDie[2][];
    private long cupsSeen = Long.MIN_VALUE / 2;

    // The hands, and what draws them.
    private PickingHands hands = new PickingHands();
    private final QuietHands[] others = {new QuietHands(), new QuietHands()};
    private float handPace = 1;
    private final OwnArms arms = new OwnArms();
    int hovered = -1;
    /** The die that was picked last. */
    private int touched = -1;
    /** What the others have been told about the viewer's hand. */
    private int toldHover = -1;
    private long toldAt;
    /** What the person on turn has picked so far and points at. */
    private int pickMove = -1, pickMask, pickHover = -1;
    /** The one across has picked their dice. */
    private boolean readyToAct;
    /** The die a guest thinks about before taking the first one, or -1, and whether they have thought already. */
    private int considered = -1;
    private boolean decided;

    // What the two feel about all that.
    /** Ticks for which somebody is left alone with a lost fortune, and with a throw they can hardly believe. */
    private static final int GRIEF = 10, JOY = 24;
    private Feelings feelings = new Feelings();
    /** They have rubbed their hands before this throw. */
    private boolean rubbed;
    /** The viewer rubs theirs and throws after that. */
    private boolean rubbing;
    /** How much longer the cup is shaken this time. */
    private float longer;
    /** How much longer it stays on the dice because they decide the match, and what is missing to win it. */
    private float held;
    private int missing;
    /** What the viewer's own hands show, since when, and until when it has been heard. */
    private @Nullable OwnGesture gesture;
    private long gestureFrom, gestureHeard;
    /** The stakes are on their way to whoever has won them, and the viewer's own hands have begun with that. */
    private boolean drawn, paid;
    /** Somebody has left or given up: only the one who has won by that has something to show. */
    private boolean early;
    /** The match has been put away, and nobody has won it. */
    private boolean rests;
    private boolean ended;

    FarkleSession(BlockPos table, double surface) {
        this.table = table;
        center = new Vec3(1, surface, 1);
        for (int i = 0; i < 6; i++) dice[i] = new TableDie();
        game = new FarkleGame(new Random(), FarkleConfig.get().remember ? FarkleConfig.get().last : MatchSettings.DEFAULT);
    }

    // --- a match begins ---

    /** Against the bot, with the dice chosen from a pouch. */
    void beginKit(MatchSettings settings, Pouch draft) {
        selection = null;
        rival = null;
        byGuest = false;
        reset(new FarkleGame(new Random(), settings, draft.kit()));
        TableNet.toServer.accept(Request.start(table, settings, draft.kit(), false));
        throwRow(draft, Util.getMillis());
    }

    // The dice chosen from a pouch go from their row into the cup and are thrown at once.
    private void throwRow(Pouch draft, long now) {
        packed[actor] = null;
        camera.lean(true, now); // they look down at the row, as they do at any dice they gather
        Vector3f[] sources = new Vector3f[6];
        for (int i = 0; i < 6; i++) {
            sources[i] = PouchMotion.row(i);
            game.dice[i] = draft.face(i);
            dice[i].duration = 0;
            dice[i].rollStart = now;
            dice[i].yaw = 0;
            dice[i].rest = fromTable(sources[i]);
        }
        gather = new DiceGather(now, sources, false, calm());
        setAsideUntil = gather.at(gather.withdraw);
        throwStart = gather.at(gather.duration);
        released = confirmed = false;
        wait = 0;
        load = new CupLoad(6, true);
        audio.gather(gather, this::fromTable);
        confirmThrow(now);
    }

    // Every match starts with full cups, in which the dice lie as they were put there.
    private PackedDie[] readyCup(int side) {
        var kit = kit(side);
        PackedDie[] ready = side == FarkleGame.HOST && watched == null ? stowed : FarkleClient.cup(table, playerOf(side), kit);
        return PackedDie.same(ready, kit) ? ready.clone() : PackedDie.fresh(kit);
    }

    /** Against the bot, with ordinary dice. */
    void newGame(MatchSettings settings) {
        rival = null;
        byGuest = false;
        reset(new FarkleGame(new Random(), settings));
        wait = 10;
        TableNet.toServer.accept(Request.start(table, settings, List.of(), false));
    }

    /** Offers a match to whoever sits down opposite, or accepts such an offer. The server's answer moves things on. */
    void playPerson(MatchSettings settings, List<DieKind> kit, Stake stake) {
        stowed = selection == null ? null : selection.spread.packed();
        selection = null;
        TableNet.toServer.accept(Request.start(table, settings, kit, true).playingFor(stake));
    }

    /** Asks somebody nearby. They come to the table first; the dice wait in the cup until then. */
    void playNeighbour(MatchSettings settings, List<DieKind> kit, UUID neighbour, Stake stake) {
        stowed = selection == null ? null : selection.spread.packed();
        selection = null;
        asking = true;
        TableNet.toServer.accept(Request.ask(table, settings, kit, neighbour).playingFor(stake));
    }

    /** Asks for a new match, or takes back an offer. */
    void toMenu() {
        boolean waiting = rival != null && rival.phase() == Rival.Phase.WAITING;
        TableNet.toServer.accept(Request.of(table, waiting ? Request.Kind.GIVE_UP : Request.Kind.OPEN, move, 0));
    }

    /** The menu is replaced by a word about the other person at the table. */
    boolean hasNotice() {
        return configuring && rival != null;
    }

    /** The name of the one who has sat down opposite the waiting viewer and gets ready to play, or null. */
    @Nullable Component company() {
        if (!hasNotice() || rival.phase() != Rival.Phase.WAITING) return null;
        return FarkleClient.company(table);
    }

    boolean invited() {
        return hasNotice() && rival.phase() == Rival.Phase.INVITED;
    }

    /** The opponent is a person, who does not wait while the help is read. */
    boolean playsPerson() {
        return !configuring && rival != null && !byGuest;
    }

    /** The one the viewer plays with has not sat down yet or has got up again. The match waits. */
    boolean guestAway() {
        return byGuest && !configuring && watched == null && clock.away() && game.phase != FarkleGame.Phase.OVER;
    }

    /** The one of this world the viewer has played with last at this table, or null. */
    @Nullable UUID partner() {
        return partner;
    }

    /** Nothing has been thrown yet in this match. */
    boolean fresh() {
        return move == 0;
    }

    private void reset(FarkleGame next) {
        game = next;
        for (int side = 0; side < 2; side++) packed[side] = hasHands(side) ? readyCup(side) : null;
        actor = next.current;
        pickMove = -1;
        touched = -1;
        configuring = false;
        wait = 15; // the camera settles before the first throw
        throwStart = -1;
        setAsideUntil = 0;
        audio.clear();
        hands = new PickingHands();
        for (int side = 0; side < 2; side++) others[side] = new QuietHands();
        withdrawAt = Long.MIN_VALUE / 2;
        camera.lean(false, Util.getMillis());
        clock.reset();
        readyToAct = false;
        steps.clear();
        move = 0;
        endsFor = considered = -1;
        decided = false;
        late = resultSeen = false;
        feelings = new Feelings();
        rubbed = rubbing = early = rests = ended = false;
        longer = held = 0;
        gesture = null;
        drawn = paid = false;
        stakes = new Stakes(Stake.NOTHING, false, 0);
        gift = null;
        patience = 30;
        clearTable();
    }

    // --- server ---

    /** Shows a match of other people to an onlooker. */
    void watch(TableNet.Shown shown) {
        watched = shown;
        face(Direction.from2DDataValue(shown.facing()));
        restore(new TableNet.State(table, false, Optional.of(shown.match()), Optional.empty()));
        row = move == 0 ? FarkleClient.row(table, shown.host()) : null;
    }

    boolean watching() {
        return watched != null;
    }

    void receive(TableNet.Pick pick) {
        pickMove = pick.move();
        pickMask = pick.mask();
        pickHover = pick.hover();
    }

    /** The others see where this player's hand is drawn to, a few times a second. */
    private void tellHover(long now) {
        int hover = choosing() && hovered >= 0 && pickable(hovered) ? hovered : -1;
        if (hover == toldHover || now - toldAt < 100 || !choosing()) return;
        tellPick(hover, now);
    }

    private void tellPick(int hover, long now) {
        toldHover = hover;
        toldAt = now;
        TableNet.toServer.accept(Request.pick(table, move, game.selectedMask(), hover));
    }

    /** The die the hands of the one on turn are drawn to, in their table space, or null. */
    private @Nullable Vector3f pointedAt() {
        int die = !remote(actor) ? hovered : foreseen(actor) ? considered : pickHover;
        boolean chooses = remote(actor) ? (foreseen(actor) || pickMove == move && steps.isEmpty()) && throwStart < 0
                && game.current == actor && game.phase == FarkleGame.Phase.CHOOSING && dice[Math.max(0, die)].slot < 0
                : choosing() && die >= 0 && pickable(die);
        return die >= 0 && chooses ? local(dice[die].shown) : null;
    }

    @Override
    public Vector3f gaze(long now) {
        if (configuring || game.phase != FarkleGame.Phase.CHOOSING || game.current != actor || throwStart >= 0) return null;
        Vector3f die = pointedAt();
        return die != null ? die : touched >= 0 && now < dice[touched].contactAt + 900 ? local(dice[touched].shown)
                : new Vector3f(.1f, 0, .4f);
    }

    @Override
    public Vector3f hand(boolean left, long now) {
        return others[actor].point(left, pointedAt(), now);
    }

    /** Whether somebody with hands and a cup plays this side, not the bot. */
    private boolean hasHands(int side) {
        return side == FarkleGame.HOST || (watched != null ? watched.guest().isPresent() : rival != null);
    }

    /** What the one of this side decides has been known since the last throw of their opponent. */
    private boolean foreseen(int side) {
        return side == FarkleGame.RIVAL && byGuest;
    }

    /** Whether the server tells what this side does. */
    private boolean remote(int side) {
        return side != FarkleGame.HOST || watched != null;
    }

    /** The other person who plays this side, or null. */
    private @Nullable UUID playerOf(int side) {
        if (watched != null) return side == FarkleGame.HOST ? watched.host() : watched.guest().orElse(null);
        return side == FarkleGame.HOST || rival == null ? null : rival.id().orElse(null);
    }

    /** Whether the hands over the table are not the viewer's own, and their owner is there. */
    boolean otherHands() {
        return !configuring && remote(actor) && hasHands(actor) && canAct(actor);
    }

    /** The other person of this side if they are around, or null. */
    private @Nullable LivingEntity person(int side) {
        UUID id = playerOf(side);
        // Those who live here do nothing at the table unless they sit at it.
        if (id == null || byGuest && side == FarkleGame.RIVAL && !FarkleClient.attends(table, id)) return null;
        LivingEntity body = FarkleClient.body(id);
        return body != null && body.isAlive() && body.distanceToSqr(Vec3.atLowerCornerOf(table).add(center)) < 81 ? body : null;
    }

    /** Whether what this side does can be shown: only the dice of the bot move without hands. */
    private boolean canAct(int side) {
        return !hasHands(side) || (remote(side) ? person(side) != null : showing);
    }

    /** Whether somebody else is still sitting down there. */
    private boolean comes(int side) {
        return remote(side) && PlayerReach.comes(person(side));
    }

    /** Whether they also look at the table, ready to begin something new. */
    private boolean ready(int side) {
        return canAct(side) && (!hasHands(side) || !remote(side) || FarkleClient.attends(table, playerOf(side)));
    }

    // --- while somebody is away ---

    private List<DieKind> kit(int side) {
        return IntStream.range(0, 6).mapToObj(i -> game.kind(side, i)).toList();
    }

    /** Whoever was about to throw is gone: the dice wait in the cup until they are back. */
    private void holdThrow() {
        if (gather != null || packed[actor] == null) {
            packed[actor] = PackedDie.fresh(IntStream.range(0, 6).filter(i -> (game.freeMask() >> i & 1) != 0)
                    .mapToObj(game::kind).toList());
        }
        for (int i = 0; i < 6; i++) if (dice[i].slot < 0) dice[i].onTable = false;
        gather = null;
        load = null;
        throwStart = -1;
        released = confirmed = false;
        audio.clear();
    }

    /** The match has gone on without them: their throw lies on the board already. */
    private void layOut(long now) {
        actor = game.current;
        packed[actor] = null;
        gather = null;
        load = null;
        TurnStep step = steps.remove();
        game.roll(step.faces());
        scatter(step.seed(), hasHands(actor), now - 60_000);
        wait = 30;
    }

    /** What they did before they went is simply done, without hands. */
    private void catchUp(long now) {
        TurnStep step = steps.remove();
        readyToAct = decided = false;
        considered = -1;
        game.select(step.mask());
        if (step.bank() || step.late()) {
            packed[actor] = PackedDie.fresh(kit(actor));
            fadeOut(now);
            if (step.late()) game.expire();
            else game.bank();
            game.pass();
            wait = 20;
            return;
        }
        game.setAside();
        boolean anyKept = false;
        for (int i = 0; i < 6; i++) {
            anyKept |= game.kept[i];
            if (game.kept[i] && dice[i].slot < 0) placeInRow(dice[i]);
            else if (!game.kept[i]) dice[i].slot = -1;
        }
        if (!anyKept) nextSlot = 0;
        packed[actor] = null;
        holdThrow();
    }

    private void placeInRow(TableDie d) {
        d.onTable = true;
        d.slot = nextSlot++;
        d.recoil = null;
        d.moveStart = Long.MIN_VALUE / 2;
        d.moveFrom = d.shown = keptSlot(d.slot);
        d.yawFrom = d.yaw = 0;
    }

    /** The arm of the one who plays, in table space, or null. */
    @Nullable Matrix4f arm(boolean left, long now) {
        if (remote(actor)) return null;
        float t = cycleTime(now);
        if (t < 0 && (gather != null || t <= -CupCycle.PICKUP_MS / 1000f)) return pickingArm(left, now);
        Matrix4f cup = cup(now);
        if (cup == null) return pickingArm(left, now);
        if (t < 0) {
            float take = left ? Ease.smooth(t, -.38f, 0)
                    : Ease.smooth(t, -CupCycle.PICKUP_MS / 1000f, -CupCycle.LIFT_MS / 1000f);
            if (take == 0) return null;
            Matrix4f arm = left ? CupThrow.supportingArm(cup, 0) : CupThrow.holdingArm(cup, 0);
            return arm.translateLocal(0, .14f * take * (1 - take), 1 - take);
        }
        if (!left) return CupThrow.holdingArm(t > CupThrow.RELEASE ? CupThrow.cup(t) : cup, t);
        return t < CupThrow.SHAKE_UP ? CupThrow.supportingArm(cup, t) : CupThrow.leftArm(t);
    }

    /**
     * How this other person sits at the table in this frame, or null when they have nothing to do with it. One who has turned
     * away only finishes the move under way.
     */
    PlayerReach.@Nullable Seat seat(LivingEntity player, DiceTableBlockEntity at) {
        int side = sideOf(player.getUUID());
        if (side < 0) return null;
        sample();
        boolean hands = side == actor && otherHands() && person(actor) == player;
        if (!at.isAttended(player.getUUID()) && !(hands && (isThrowing() || !steps.isEmpty() || endsFor >= 0))) return null;
        boolean active = hands && (stowing() || game.phase != FarkleGame.Phase.OVER);
        long now = Util.getMillis();
        Handwork paying = stakes.work(side, now);
        Vec3 middle = Vec3.atLowerCornerOf(table).add(center);
        Sitting way = PlayerReach.way(player, middle, place(side).turn());
        stakes.sit(side, way);
        others[side].sit(way);
        feelings.sit(side, way);
        if (paying != null || hands && handsNeeded(now)) feelings.stop(side, now);
        Feeling feels = feelings.of(side, now);
        // Whatever they feel begins where the hands are, on the cup or above it, and not where they would rest.
        boolean works = gather != null || throwStart >= 0 && cycleTime(now) < CupThrow.DURATION;
        boolean plays = active && (works || !feelings.takes(side, now));
        return new PlayerReach.Seat(player, paying != null ? paying : plays ? this : null, feels, middle, place(side).turn(),
                at.pouch(player.getUUID()), at.stay(player.getUUID()));
    }

    /** Whether the one who throws holds the cup or a die, or is about to take it. */
    private boolean handsNeeded(long now) {
        return gather != null && !(gather.stowing && gather.elapsed(now) >= gather.down)
                || throwStart >= 0 && cycleTime(now) < CupThrow.SET_DOWN || others[actor].busy(true, now)
                || others[actor].busy(false, now);
    }

    // --- what they feel ---

    /** Whether it can be seen what this side feels, and there is time for that. */
    private boolean feels(int side) {
        return FarkleConfig.get().feelings && hasHands(side) && remote(side) && !behind() && person(side) != null;
    }

    private long feel(int side, @Nullable Act act, long when, long now) {
        if (act == null || !feels(side)) return -1;
        // The head is first, and the hand lets go of the cup just when it has to.
        if (side == actor && throwStart >= 0) when = Math.max(now, when - Tempo.ms(1000 * act.sets()));
        return feelings.feel(side, act, when, now);
    }

    /** The same for the viewer's own hands. */
    private boolean show(@Nullable OwnGesture wanted, long when, long now) {
        if (wanted == null || !FarkleConfig.get().feelings || !showing || watched != null) return false;
        gesture = wanted;
        gestureFrom = when;
        gestureHeard = now;
        return true;
    }

    /** What the viewer's own hands show right now, or null. */
    private @Nullable OwnGesture gesture(long now) {
        // Whoever still has to hand over a stake or to take one leaves the hands on the table until then.
        boolean pays = stakes.moves(now);
        if (drawn && pays) paid = true;
        boolean waits = game.phase == FarkleGame.Phase.OVER && !stakes.isEmpty() && (pays || !paid && !stakes.gone(now));
        if (gesture != null && !waits && shown(now)) gesture = null;
        return gesture != null && now >= gestureFrom ? gesture : null;
    }

    /** Whether the viewer's hands have nothing left to show. */
    private boolean shown(long now) {
        return gesture == null || now >= gestureFrom + 1000 * gesture.length;
    }

    /** Everybody feels more when something is at stake, and some people of this world show more of it than others. */
    private float temper(int side) {
        float temper = stakes.isEmpty() ? 1 : 1.25f;
        return !foreseen(side) ? temper : temper * switch (game.settings.style()) {
            case CAUTIOUS -> .7f;
            case BALANCED -> 1;
            case BOLD -> 1.4f;
        };
    }

    /**
     * The throw lies on the table.
     *
     * @param lost what the one who has thrown had set aside before
     * @param seed the same for everybody who sees it
     */
    private void feelThrow(int lost, long seed, long when, long now) {
        int across = 1 - actor, target = game.settings.target();
        if (game.phase == FarkleGame.Phase.FARKLE) {
            int size = held > 0 ? Feelings.ALL : Feelings.size(lost, target, temper(actor));
            Act act = switch (size) {
                case Feelings.ALL -> Acts.DESPAIR;
                case Feelings.MUCH -> Acts.BROW;
                default -> Idle.chance(seed, 1) < .6f ? Acts.WINCE : null;
            };
            boolean shown = remote(actor) ? feel(actor, act, when, now) >= 0 : show(switch (size) {
                case Feelings.ALL -> OwnGesture.DESPAIR;
                case Feelings.MUCH -> OwnGesture.THUMP;
                default -> Idle.chance(seed, 1) < .6f ? OwnGesture.WELL : null;
            }, when, now);
            if (shown && size == Feelings.ALL && remote(actor)) wait += GRIEF;
            boolean smiles = held > 0 || Feelings.size(lost, target, temper(across)) > Feelings.LITTLE;
            feel(across, smiles ? Acts.SMILE : Idle.chance(seed, 2) < .35f ? Acts.EASE : null, when + 180, now);
            return;
        }
        int[] free = FarkleRules.pick(game.dice, game.freeMask());
        int points = FarkleRules.score(FarkleRules.pick(free, FarkleRules.bestSelection(free)));
        int size = held > 0 && points >= missing ? Feelings.ALL : Feelings.size(points, target, temper(actor));
        if (size == Feelings.LITTLE) return;
        boolean all = size == Feelings.ALL;
        if (!remote(actor)) show(all ? OwnGesture.YES : Idle.chance(seed, 3) < .7f ? OwnGesture.KNOCK : null, when, now);
        long begun = feel(actor, all ? Acts.YES : Idle.chance(seed, 3) < .7f ? Acts.NOD : null, when, now);
        // A person takes their dice whenever they like; one of this world is glad first.
        if (begun >= 0 && all && foreseen(actor)) wait += JOY;
        feel(across, all ? Acts.PUZZLED : Idle.chance(seed, 4) < .5f ? Acts.PEEK : null, when + 260, now);
    }

    /** All six may be thrown again: whoever is glad about that rubs their hands first. */
    private boolean rubsHands(int mask, long now) {
        if (rubbed || mask != game.freeMask() || feel(actor, Acts.RUB, now, now) < 0) return false;
        rubbed = true;
        wait = Tempo.ms(1000 * Acts.RUBBED) / 50;
        return true;
    }

    /** The one across sees the cup being filled with all of them. */
    private void feelHotDice(long now) {
        float pace = Tempo.SPEED / 1000;
        feel(1 - actor, Acts.watch((gather.at(gather.retreat) - now) * pace, (throwStart - now) * pace,
                (shown(CupThrow.REVEAL) - now) * pace), now, now);
    }

    /** Everything hangs on the throw that begins now. */
    private void feelTension(long now) {
        float pace = Tempo.SPEED / 1000, down = (shown(CupThrow.SLAM) - throwStart) * pace,
                lifted = (shown(CupThrow.REVEAL) - throwStart) * pace;
        feel(1 - actor, Acts.breathless(down, lifted), throwStart, now);
        feel(actor, Acts.holdsOn(down, lifted), throwStart, now);
    }

    /** How far the viewer has bent towards the cup because of that, 0..1. */
    private float tension(long now) {
        if (held <= 0 || throwStart < 0) return 0;
        long down = shown(CupThrow.SLAM), lifted = shown(CupThrow.REVEAL);
        return Ease.soft(now, down - 250, down + 650) * (1 - Ease.soft(now, lifted + 900, lifted + 1900));
    }

    /**
     * The match is over.
     *
     * @param own    when the hands of the one who has had the last turn are free
     * @param across the same for the other one
     */
    private void feelEnd(long own, long across, long now) {
        ended = true;
        if (rests) return;
        // One who gives up has nothing to show, but the other one has won all the same.
        if (watched == null && (!early || game.winner == FarkleGame.HOST)) {
            show(game.winner == FarkleGame.HOST ? OwnGesture.WIN : OwnGesture.LOSE, actor == FarkleGame.HOST ? own : across, now);
        }
        for (int side = 0; side < 2; side++) {
            if (early && side != game.winner) continue;
            Sitting way = feelings.way(side);
            if (way != null) feel(side, side == game.winner ? Acts.wins(way) : Acts.loses(way),
                    side == actor ? own : across, now);
        }
    }

    /** What their hands do is heard as well. */
    private void listen(long now) {
        feelings.listen(now + 100, (side, sound, time) -> audio.gesture(time, sound.name(),
                place(side).at(new Vector3f(.1f, .1f, .9f)), sound.volume()));
        if (gesture == null) return;
        for (Act.Sound sound : gesture.sounds) {
            long time = gestureFrom + Math.round(1000 * sound.time());
            if (time <= gestureHeard || time > now + 100) continue;
            audio.gesture(time, sound.name(), ownSide().at(new Vector3f(.4f, .1f, .85f)), sound.volume());
        }
        gestureHeard = now + 100;
    }

    /** An onlooker has seen everything and those who played have left the table. */
    boolean deserted(Predicate<UUID> present) {
        long now = Util.getMillis();
        return watched != null && settled() && fading.size(now) <= 0 && cups(now) <= 0
                && !present.test(watched.host()) && watched.guest().filter(present).isEmpty();
    }

    /** Whether this person lays out, gives away or draws in a stake. */
    private boolean pays(UUID id) {
        int side = sideOf(id);
        return side >= 0 && stakes.work(side, Util.getMillis()) != null;
    }

    /** Whether this person still shows what they feel about the match. */
    boolean shows(UUID id) {
        int side = sideOf(id);
        return side >= 0 && feelings.of(side, Util.getMillis()) != null;
    }

    /** Whether this person plays a match here that is not over. */
    boolean plays(UUID id) {
        return sideOf(id) >= 0 && game.phase != FarkleGame.Phase.OVER;
    }

    private int sideOf(UUID id) {
        if (configuring) return -1;
        if (watched == null) return rival != null && rival.id().filter(id::equals).isPresent() ? FarkleGame.RIVAL : -1;
        if (watched.host().equals(id)) return FarkleGame.HOST;
        return watched.guest().filter(id::equals).isPresent() ? FarkleGame.RIVAL : -1;
    }

    /**
     * The table camera leaves the player's own head free: others see it look at the opponent, and at the dice
     * while choosing.
     */
    void look(LocalPlayer player) {
        float yaw = seatYaw() * Mth.RAD_TO_DEG;
        float pitch = !configuring && game.current == FarkleGame.HOST && game.phase == FarkleGame.Phase.CHOOSING ? 28 : 5;
        player.setYRot(Mth.rotLerp(.25f, player.getYRot(), yaw));
        player.setXRot(Mth.lerp(.25f, player.getXRot(), pitch));
    }

    private boolean handsVisible() {
        return hasHands(actor) && (remote(actor) ? otherHands() : showing);
    }

    /** Runs a match nobody looks at through the table screen: for onlookers, and while the player has got up from it. */
    void tickAlone() {
        if (showing || watched == null && (configuring || rival == null)) return;
        sample();
        tick();
        audio.playDue(frameTime, table);
    }

    /** Takes the time for a frame drawn without the table camera. */
    void sample() {
        if (showing) return;
        frameTime = Util.getMillis();
        camera.lean(leanTarget(frameTime), frameTime);
    }

    void receive(TableNet.Steps update) {
        if (configuring || update.move() != move + 1) return; // answers a match that was given up
        move = update.move();
        steps.addAll(update.steps());
        update.gift().ifPresent(die -> gift = die);
    }

    /**
     * Sitting down again keeps the table as it was left, unless the server knows better.
     *
     * @return whether the screen has to be opened for it
     */
    boolean open(TableNet.State update) {
        // The answer to an earlier click.
        if (showing && sameNews(update)) return false;
        told = update;
        asking = false;
        MatchState state = update.match().orElse(null);
        boolean keep = !configuring && (state == null
                ? update.rival().isEmpty() && (game.phase == FarkleGame.Phase.OVER && !resultSeen || !steps.isEmpty())
                : state.move() == move && state.duel() == playsPerson());
        if (!keep) restore(update);
        return !showing;
    }

    private boolean sameNews(TableNet.State update) {
        return told != null && told.match().equals(update.match()) && told.rival().equals(update.rival());
    }

    /** Shows the server's state at once, without animating how it came about. */
    void restore(TableNet.State update) {
        told = update;
        asking = false;
        MatchState state = update.match().orElse(null);
        Rival other = update.rival().orElse(null);
        if (other != null && other.phase().ended()) {
            if (!playsPerson()) return;
            rival = other;
            endEarly(FarkleGame.HOST);
            return;
        }
        if (state == null && !configuring) {
            // Whoever was asked cannot come: the viewer's own dice are still in the cup.
            if (byGuest && move == 0 && !ownDice().isEmpty()) stowed = packed[FarkleGame.HOST];
            fadeOut(Util.getMillis());
        }
        rival = other;
        byGuest = state != null && !state.duel() && (watched != null ? watched.guest().isPresent() : rival != null);
        if (byGuest && watched == null) partner = rival.id().orElse(null);
        if (rival != null) sit();
        dropChoice();
        reset(state == null ? new FarkleGame(new Random(), game.settings) : FarkleGame.resume(new Random(), state));
        configuring = state == null;
        if (rival == null || rival.phase() != Rival.Phase.WAITING) { // they are in play or go back into the pouch
            if (stowed != null && state == null && rival == null && showing) {
                unload = new CupUnload(ownMake(), stowed, ownSide(), false, audio, Util.getMillis());
            }
            stowed = null;
        }
        if (state == null) return;
        stakes = new Stakes(state.stakes(), watched == null, table.asLong());
        cups = state.cups();
        move = state.move();
        if (move == 0) return; // the opening throw follows
        for (int side = 0; side < 2; side++) stakes.lie(side, Util.getMillis());
        packed[actor] = null;
        for (int i = 0; i < 6; i++) {
            if (game.kept[i]) placeInRow(dice[i]);
        }
        scatter(state.seed(), hasHands(actor), Util.getMillis() - 60_000);
    }

    // The table has changed while the viewer was choosing dice.
    private void dropChoice() {
        if (selection != null && !selection.spread.closing()) {
            TableNet.toServer.accept(TableNet.Handle.of(table, TableNet.Handle.Act.CANCEL, -1));
        }
        dropSelection();
    }

    /** The viewer's own place, for their dice pouch. */
    TableSide ownSide() {
        return place(FarkleGame.HOST);
    }

    /** The viewer's own cup and pouch before a match. */
    void renderChoice(Matrix4f toClip, PoseStack pose, SubmitNodeCollector buffers, int light) {
        // All of it is there as long as its owner sits at the table.
        float there = camera.opened(frameTime), left = 1 - Ease.smooth((frameTime - remnantFrom) / (float) FadingDice.FADE_MS);
        if (left <= 0) remnant = null;
        if (remnant != null) remnant.render(left, pose, buffers, light);
        if (there <= 0) return;
        if (unloading()) {
            unload.render(frameTime, 1, pose, buffers, light);
            return;
        }
        if (selection != null) selection.spread.render(frameTime, 1, toClip, selection.hits, pose, buffers, light);
        if (selection != null && selection.spread.gathering(frameTime) != null) return;
        PackedDie[] inside = stowed;
        if (selection != null) inside = selection.spread.done(frameTime) ? selection.spread.packed() : null;
        else if (inside == null && (ownDice().isEmpty() || rival != null && rival.phase() == Rival.Phase.WAITING)) {
            inside = PackedDie.fresh(FarkleGame.ORDINARY);
        }
        Props.standingCup(ownMake(), ownSide(), inside, there, pose, buffers, light);
    }

    /** The viewer does not choose any more. */
    void dropSelection() {
        if (selection != null) leaveBehind(selection.spread::render);
        selection = null;
    }

    private void leaveBehind(Remnant left) {
        remnant = left;
        remnantFrom = frameTime;
    }

    /** What the viewer has in their pouch. */
    private static List<DieKind> ownDice() {
        return DicePouch.atTable(Minecraft.getInstance().player);
    }

    /** The make of the viewer's pouch, and of the cup that stands beside it. */
    static PouchKind ownMake() {
        return DicePouch.make(Minecraft.getInstance().player);
    }

    /** The make of the cup of the one whose throw is on the table, or of the one opposite. */
    PouchKind cupMake(boolean opposite) {
        return cups.get(opposite ? 1 - actor : actor);
    }

    /** The dice are on their way from the cup to the pouch. The menu waits for that. */
    boolean unloading() {
        if (unload != null && unload.done(frameTime)) unload = null;
        return unload != null && configuring;
    }

    private boolean throwArrived() {
        return !steps.isEmpty() && steps.peek().isThrow();
    }

    // Cup and hands wait in place until the server has answered.
    private void confirmThrow(long now) {
        if (throwArrived()) {
            confirmed = true;
            audio.throwCup(throwStart, Integer.bitCount(game.freeMask()), this::fromTable, remote(actor), gather != null, longer,
                    held);
            float calm = remote(actor) ? DiceGather.CALM : 1;
            if (gather == null) audio.pickup(throwStart - Math.round(CupCycle.LIFT_MS * calm), fromTable(CupThrow.REST));
        } else {
            throwStart = Math.max(throwStart, now + 100);
        }
    }

    /** When a moment of the throw is shown. */
    private long shown(float moment) {
        return throwStart + Math.round(CupCycle.shown(moment, remote(actor), longer, held) * 1000);
    }

    private int gatherTime(long now) {
        int elapsed = gather.elapsed(now);
        return throwStart > now ? Math.min(elapsed, gather.duration - 1) : elapsed;
    }

    // --- camera ---

    void show() {
        showAt(Util.getMillis());
        sit();
    }

    /** The table comes into the viewer's view from this moment on. */
    void showAt(long now) {
        showing = true;
        frameTime = now;
        camera.open(now);
    }

    /** Two people face each other, one alone sits where they stand. */
    private void sit() {
        if (rival != null && rival.facing() >= 0) {
            face(Direction.from2DDataValue(rival.facing()));
            return;
        }
        if (rival != null) return;
        Vec3 toTable = Vec3.atLowerCornerOf(table).add(center).subtract(Minecraft.getInstance().player.position());
        face(Direction.getApproximateNearest(toTable.x, 0, toTable.z));
    }

    private void face(Direction direction) {
        forward = direction.getUnitVec3();
    }

    void hide() {
        resultSeen = game.phase == FarkleGame.Phase.OVER;
        dropSelection();
        if (unloading()) {
            CupUnload way = unload;
            leaveBehind((size, pose, buffers, light) -> way.render(frameTime, size, pose, buffers, light));
        }
        unload = null;
        audio.clear();
        showing = false;
        gesture = null;
        // The hands are gone too.
        if (!configuring && throwStart >= 0 && !released && !remote(actor)) holdThrow();
        long now = Util.getMillis();
        camera.close(now);
        if (stowing() && !remote(actor)) fadeOut(now);
        FarkleClient.KEYS.leaving(now);
        FarkleClient.leave(table);
    }

    long frameTime() {
        return frameTime;
    }

    /** The view at the table blended with the player's own one, or null when the table is not in use. */
    TableCamera.@Nullable View view(TableCamera.View own) {
        frameTime = Util.getMillis();
        camera.lean(leanTarget(frameTime), frameTime);
        float press = !FarkleConfig.get().sway ? 0
                : (remote(actor) ? 0 : CupThrow.lean(throwTime(frameTime))) + 1.5f * tension(frameTime);
        return camera.view(ownSide(), Vec3.atLowerCornerOf(table), seatYaw() * Mth.RAD_TO_DEG, press, own, frameTime);
    }

    // Lean over the table once the dice have settled and there is something to choose from;
    // stay there while picked dice are being set aside.
    private boolean leanTarget(long now) {
        if (selection != null) return !selection.spread.loaded(now);
        if (now < setAsideUntil) return camera.leaning();
        boolean choosing = game.phase == FarkleGame.Phase.CHOOSING || game.phase == FarkleGame.Phase.FARKLE;
        if (!choosing || throwStart >= 0 || facesRival(now)) return false;
        return !rolling(now);
    }

    // Whoever has nothing to choose right now looks at the one across as long as they show what they feel.
    private boolean facesRival(long now) {
        if (game.phase == FarkleGame.Phase.FARKLE) return feelings.shows(FarkleGame.RIVAL, now);
        return game.current == FarkleGame.RIVAL && feelings.takes(FarkleGame.RIVAL, now);
    }

    private boolean rolling(long now) {
        for (TableDie d : dice) {
            if (d.onTable && d.slot < 0 && now - d.rollStart < d.duration + 150) return true;
        }
        return false;
    }

    // --- turn flow, called 20 times a second by the screen ---

    void tick() {
        if (configuring) return;
        long now = Util.getMillis();
        listen(now);
        if (rival != null && watched == null) {
            clock.opponent(FarkleClient.attends(table, playerOf(FarkleGame.RIVAL)), now);
        }
        if (row != null) {
            if (!row.done(now)) return;
            FarkleClient.release(table, playerOf(FarkleGame.HOST));
            throwRow(row.pouch(), now);
            row = null;
            return;
        }
        // A match begins once the pouches are off the table, also where they are seen with some delay.
        if (game.phase == FarkleGame.Phase.START && FarkleClient.laying(table)) return;
        if (stowing()) {
            boolean done = gather.elapsed(now) >= gather.duration;
            if (!done && canAct(actor)) return;
            if (done) clearTable();
            else fadeOut(now);
        }
        if (throwStart >= 0 && !released && !canAct(actor)) holdThrow();
        if (throwStart >= 0) {
            if (!confirmed) {
                confirmThrow(now);
                return;
            }
            float t = (now - throwStart) / 1000f * (remote(actor) ? Tempo.SPEED : 1) - longer - held;
            // The outcome is prepared one client tick before the rim rises.
            if (!released && now >= shown(CupThrow.REVEAL) - 50) {
                released = true;
                roll(true);
            }
            // The uncovered dice are seen for a moment before the view goes overhead.
            if (t >= CupThrow.DURATION + .75f) throwStart = -1;
            return;
        }
        if (endsFor >= 0) {
            if (!rolling(now)) finish(now); // what has just been thrown lands as well
            return;
        }
        if (wait > 0) {
            wait--;
            return;
        }
        if (watched == null) tellHover(now);
        switch (game.phase) {
            case FARKLE -> {
                if (!feelings.frees(actor, now)) return;
                collectTurn(now);
                game.pass();
                late = false;
                readyToAct = false;
                wait = stowing() ? 3 : 15;
            }
            case START -> {
                if (comes(FarkleGame.HOST)) return;
                if (canAct(FarkleGame.HOST)) stakes.lay(FarkleGame.HOST, audio, place(FarkleGame.HOST), now);
                // Every turn opens with a throw, and a match when everybody is at the table.
                if (!throwArrived() || comes(FarkleGame.RIVAL) || !layStakes(now)) return;
                if (!ready(game.current)) {
                    // Waits for them, unless more has happened since.
                    if (steps.size() > 1) layOut(now);
                    return;
                }
                if (!feelings.frees(game.current, now)) return;
                if (hasHands(game.current)) {
                    throwCup(now, false);
                } else {
                    actor = game.current;
                    roll(false);
                }
            }
            case CHOOSING -> {
                if (!remote(game.current)) {
                    if (rubbing) throwCup(now, true);
                    else if (!steps.isEmpty() && steps.peek().late()) timeUp();
                    else if (playsPerson()) hurry(now);
                } else if (hasHands(game.current)) {
                    personStep(now);
                } else {
                    botStep(now);
                }
            }
            case OVER -> {
                if (!ended) feelEnd(now, now, now);
                // Nobody draws in a stake with their hands in the air: they go from there straight to it.
                if (!drawn && !stakes.isEmpty()) {
                    if (!shown(now) || !feelings.seen(0, now) || !feelings.seen(1, now)) return;
                    if (!feelings.frees(0, now) | !feelings.frees(1, now)) return;
                    drawn = true;
                }
                int loser = 1 - game.winner;
                stakes.take(game.winner, canAct(loser), gift, audio, place(game.winner), now);
            }
        }
    }

    /** Nobody throws before both have laid out what they play for. That of somebody who does not come lies there by itself. */
    private boolean layStakes(long now) {
        for (int side = 0; side < 2; side++) {
            if (canAct(side)) stakes.lay(side, audio, place(side), now);
            else if (patience <= 0) stakes.lie(side, now);
        }
        if (stakes.laid(now)) return true;
        patience--;
        return false;
    }

    // The pick is seen for a moment before the bot acts on it.
    private void botStep(long now) {
        if (steps.isEmpty()) return;
        if (!readyToAct) {
            game.select(steps.peek().mask());
            for (int i = 0; i < dice.length; i++) {
                if (game.selected[i]) audio.touch(now + i * 19, dice[i].rest, false);
            }
            readyToAct = true;
            wait = 22;
            return;
        }
        readyToAct = false;
        if (steps.remove().bank()) {
            collectTurn(now);
            game.bank();
            wait = 25;
        } else {
            game.setAside();
            hopToRow(now);
            wait = (HOP_MS + TableCamera.LEAN_MS) / 50 + 2;
        }
    }

    /** The one across picks dice and acts, as fast as their hands can follow. */
    private void personStep(long now) {
        if (!canAct(actor)) {
            clock.stop(); // they get all the time again when they are back
            if (!steps.isEmpty()) catchUp(now);
            return;
        }
        if (comes(actor)) return;
        if (steps.isEmpty()) {
            if (clock.away()) clock.stop();
            else if (playsPerson()) clock.await(move, now);
            if (pickMove == move && (pickMask == game.selectedMask() || feelings.frees(actor, now))) pickTowards(pickMask, now);
            return;
        }
        if (steps.peek().late()) {
            timeUp();
            return;
        }
        // Hands that are still up come down while their owner looks at the dice. From being rubbed they take them at once.
        // Somebody who is still glad about the throw has thought about it meanwhile.
        if (foreseen(actor) && feelings.takes(actor, now)) decided = true;
        if (!rubbed) feelings.stop(actor, now);
        if (foreseen(actor) && !decided) {
            // They look the dice over, with a hand above the one they like.
            int wanted = steps.peek().mask() & game.freeMask();
            boolean first = considered < 0;
            considered = wanted == 0 ? 0 : Integer.numberOfTrailingZeros(wanted);
            decided = !first;
            wait = first ? 8 + ThreadLocalRandom.current().nextInt(16) : 0;
            if (first) return;
        }
        if (!rubbed && !feelings.frees(actor, now)) return;
        if (pickTowards(steps.peek().mask(), now)) return;
        if (!readyToAct) {
            readyToAct = true;
            wait = 6;
            return;
        }
        if (!steps.peek().bank() && rubsHands(steps.peek().mask(), now)) return;
        readyToAct = decided = false;
        considered = -1;
        if (steps.remove().bank()) bankDice(now);
        else throwCup(now, true);
    }

    /** Moves one die that is not as it should be; false when all are. */
    private boolean pickTowards(int mask, long now) {
        int wrong = (mask ^ game.selectedMask()) & game.freeMask();
        if (wrong == 0) return false;
        int die = Integer.numberOfTrailingZeros(wrong);
        if (foreseen(actor)) considered = die;
        pick(die, now);
        // One after the other: the hand has drawn this one into its place by then.
        wait = (int) (dice[die].contactAt + dice[die].slideTime - now) / 50;
        return true;
    }

    // --- time ---

    /** The viewer has to decide. The server is told when their time is over. */
    private void hurry(long now) {
        clock.await(move, now);
        if (clock.runsOut(move, now)) TableNet.toServer.accept(Request.of(table, Request.Kind.EXPIRE, move, 0));
    }

    private void timeUp() {
        steps.remove();
        game.expire();
        late = true;
        readyToAct = false;
        wait = 32;
    }

    /** Milliseconds the one on turn has left to decide, or -1 when nothing is awaited from a person. */
    long timeLeft(long now) {
        boolean waits = FarkleClient.rules.decision() > 0 && clock.awaits(move) && playsPerson() && watched == null && endsFor < 0
                && game.phase == FarkleGame.Phase.CHOOSING && throwStart < 0;
        return waits ? clock.left(now) : -1;
    }

    /** Milliseconds the opponent has left to come back, or -1 while they are here. */
    long awayLeft(long now) {
        boolean waits = clock.away() && playsPerson() && endsFor < 0 && game.phase != FarkleGame.Phase.OVER;
        return waits ? clock.awayLeft(now) : -1;
    }

    // --- a match that ends early ---

    /** Nothing new happens any more, but a throw that is in the air still lands. */
    private void endEarly(int winner) {
        if (game.phase == FarkleGame.Phase.OVER) return;
        TurnStep landing = throwStart >= 0 && !released && throwArrived() ? steps.peek() : null;
        steps.clear();
        if (landing != null) steps.add(landing);
        else if (throwStart >= 0 && !released) holdThrow();
        if (row != null) FarkleClient.release(table, playerOf(FarkleGame.HOST));
        row = null;
        endsFor = winner;
    }

    // Whoever had the dice takes them back into the cup, as after any turn.
    private void finish(long now) {
        withdrawAt = now;
        if (Arrays.stream(dice).allMatch(d -> d.onTable)) {
            collectTurn(now);
        } else {
            if (hasHands(actor)) packed[actor] = PackedDie.fresh(kit(actor));
            fadeOut(now);
        }
        game.end(endsFor);
        endsFor = -1;
        early = true;
        wait = 0;
        feelLast(now);
    }

    /** The match is over and nobody has anything left to do with the dice. */
    boolean over() {
        return game.phase == FarkleGame.Phase.OVER && !stowing();
    }

    /** Nor are the stakes on their way any more. */
    boolean settled() {
        return over() && stakes.gone(Util.getMillis());
    }

    /** The onlooker is not shown this match any more: it rests, or this side has won. */
    void unwatch(Optional<Integer> winner) {
        if (game.phase == FarkleGame.Phase.OVER) return;
        if (winner.isEmpty()) stakes.leave(Util.getMillis());
        rests = winner.isEmpty();
        endEarly(winner.orElse(FarkleGame.HOST));
    }

    private void fadeOut(long now) {
        List<FadingDice.Left> left = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            if (isVisible(i, now)) left.add(left(i, now));
        }
        clearTable();
        fading.leave(left, drift(), now);
    }

    /** The dice of the bot leave towards its edge of the board, where it throws them from. All others stay where they are. */
    private Vec3 drift() {
        return hasHands(actor) ? Vec3.ZERO : fromTable(new Vector3f(0, .14f, .42f)).subtract(center);
    }

    /** A die as it lies now. */
    private FadingDice.Left left(int i, long now) {
        return new FadingDice.Left(position(i, now), rotation(i, now), visibleKind(i));
    }

    // --- the viewer decides ---

    private boolean mayAct() {
        return !configuring && watched == null && endsFor < 0 && !clock.overdue(move) && !guestAway()
                && game.current == FarkleGame.HOST && throwStart < 0 && wait == 0 && !rubbing;
    }

    boolean canRoll() {
        return mayAct() && game.canRoll();
    }

    boolean canBank() {
        return mayAct() && game.canBank();
    }

    /** The player is picking dice and may act on them. */
    boolean choosing() {
        return mayAct() && game.phase == FarkleGame.Phase.CHOOSING;
    }

    /** @return whether there is something left to be seen at the table */
    boolean giveUp() {
        if (move == 0) return false; // the server has not begun this match yet
        TableNet.toServer.accept(Request.of(table, Request.Kind.GIVE_UP, move, 0));
        // Somebody of this world who is no more does not win anything.
        if (byGuest && FarkleClient.body(playerOf(FarkleGame.RIVAL)) == null) stakes.leave(Util.getMillis());
        endEarly(FarkleGame.RIVAL);
        return true;
    }

    /** A throw is being prepared or played: the status line stays quiet. */
    boolean isThrowing() {
        return throwStart >= 0 || stowing();
    }

    void throwRest() {
        if (!choosing() || !canRoll()) return;
        TableNet.toServer.accept(Request.of(table, Request.Kind.ROLL, move, game.selectedMask()));
        long now = Util.getMillis();
        // All six may be thrown again: the hands are rubbed first.
        if (game.selectedMask() == game.freeMask() && show(OwnGesture.RUB, now, now)) {
            rubbing = true;
            wait = Math.round(20 * (OwnGesture.RUBBED - .25f));
            return;
        }
        throwCup(now, true);
    }

    // --- dice are thrown, picked, set aside and put away ---

    /** The player on turn sets the picked dice aside, if any, and throws the rest from the cup. */
    private void throwCup(long now, boolean picked) {
        actor = game.current;
        long delay = Math.round(CupCycle.PICKUP_MS * (remote(actor) ? DiceGather.CALM : 1)); // back to the seat first
        if (picked && game.setAside()) {
            setAsideOnTable(now);
            delay = gather.at(gather.duration) - now;
        }
        throwStart = now + delay;
        released = confirmed = rubbed = rubbing = false;
        gesture = null;
        longer = picked && game.hotDice && feels(actor) ? CupCycle.LONGER : 0;
        missing = game.settings.target() - game.totals[actor] - game.turnScore;
        boolean decides = picked && FarkleConfig.get().feelings && !(remote(actor) && behind())
                && Feelings.decides(game.turnScore, missing, game.settings.target());
        held = decides ? CupCycle.HELD : 0;
        if (decides) feelTension(now);
        else if (picked && game.hotDice) feelHotDice(now);
        load = new CupLoad(Integer.bitCount(game.freeMask()), gather != null);
        confirmThrow(now);
    }

    void bank() {
        if (canBank()) {
            TableNet.toServer.accept(Request.of(table, Request.Kind.BANK, move, game.selectedMask()));
            bankDice(Util.getMillis());
        }
    }

    private void bankDice(long now) {
        withdrawAt = now;
        collectTurn(now);
        game.bank();
        wait = stowing() ? 3 : 20;
        if (game.phase == FarkleGame.Phase.OVER) feelLast(now);
    }

    /** The last hand that lets go of the cup is raised or falls at once. */
    private void feelLast(long now) {
        if (!stowing()) return;
        long down = gather.at(gather.down) + 30;
        feelEnd(down, down, now);
    }

    // The outgoing kit, orientation and row stay in actor space after game.current changes.
    private void collectTurn(long now) {
        if (!hasHands(actor)) {
            audio.gather(now, fromTable(new Vector3f(0, 0, .52f)), 3);
            fadeOut(now);
            return;
        }
        if (!canAct(actor)) {
            packed[actor] = PackedDie.fresh(kit(actor));
            fadeOut(now);
            return;
        }
        rubbing = false;
        if (!remote(actor)) {
            gesture = null;
            camera.lean(true, now); // they look down at their own dice
        }
        Vector3f[] sources = new Vector3f[dice.length];
        for (int i = 0; i < dice.length; i++) {
            TableDie d = dice[i];
            sources[i] = local(d.shown);
            if (d.slot >= 0) d.yaw = d.aligned();
            d.slot = -1;
        }
        gather = new DiceGather(now, sources, true, calm());
        packed[actor] = gather.packed(game::kind, die -> game.dice[die], die -> dice[die].yaw);
        setAsideUntil = gather.at(gather.withdraw);
        audio.gather(gather, this::fromTable);
    }

    /** Another person takes more time than one's own hands, unless they are a turn ahead of what is shown. */
    private float calm() {
        // Quicker after giving up.
        return !remote(actor) ? endsFor >= 0 ? .85f : DiceGather.OWN : behind() ? DiceGather.QUICK : DiceGather.CALM;
    }

    private boolean behind() {
        return !foreseen(actor) && steps.stream().filter(step -> !step.isThrow())
                .count() > (game.phase == FarkleGame.Phase.CHOOSING ? 1 : 0);
    }

    // How long picked dice are taken up, carried to their row and let go.
    private int takeMs() {
        return Math.round(QuietHands.TAKE * handPace);
    }

    private int carryMs() {
        return Math.round(QuietHands.CARRY * handPace);
    }

    private int leaveMs() {
        return Math.round(QuietHands.LEAVE * handPace);
    }

    void toggle(int die) {
        if (choosing() && pickable(die)) {
            long now = Util.getMillis();
            pick(die, now);
            tellPick(die, now);
        }
    }

    private void pick(int die, long now) {
        if (!remote(actor)) gesture = null; // a click counts at once
        TableDie d = dice[die];
        game.toggle(die);
        d.slideFrom = d.slide;
        d.slideTo = game.selected[die] ? slideLimit(die) : 0;
        // Others are shown a little faster once they have made up their mind.
        float pace = !remote(actor) ? PickingHands.PACE
                : Tempo.time(steps.isEmpty() || foreseen(actor) ? 1.2f : behind() ? .72f : .95f);
        int reach = remote(actor) ? others[actor].touch(local(d.shown), d.slideTo - d.slide, pace, now)
                : hands.touch(local(d.shown), d.slideTo - d.slide, now);
        d.slideTime = Math.round(QuietHands.DRAW * pace);
        touched = die;
        d.contactAt = now + reach;
        audio.touch(d.contactAt, d.shown, game.selected[die]);
    }

    /** Seconds into the player's cup throw, or -1 when no throw is under way (the cup then stands in its corner). */
    float throwTime(long now) {
        return throwStart < 0 || now < throwStart ? -1 : CupCycle.own((now - throwStart) / 1000f, held);
    }

    // --- what lies in the cups ---

    private boolean stowing() {
        return gather != null && gather.stowing;
    }

    /**
     * Whether the hands and the cups of those who play here still belong to this match, and not to the next one. Before the
     * first throw they may have to do with the pouches.
     */
    private boolean goesOn(@Nullable TableSetup setup) {
        return !configuring && !over() && !(game.phase == FarkleGame.Phase.START && setup != null && setup.busy());
    }

    /** Whether this person still has something to do in this match, or with what was played for. */
    boolean needs(UUID id, @Nullable TableSetup setup) {
        return pays(id) || sideOf(id) >= 0 && goesOn(setup);
    }

    /** Whoever stays for another match takes their cup along once this one is over. */
    void handOver(TableSetup next) {
        boolean here = goesOn(next);
        Set<UUID> players = new HashSet<>();
        for (int side = 0; side < 2; side++) {
            UUID player = playerOf(side);
            if (configuring || player == null) continue;
            next.keep(player, packed[side]);
            if (here) players.add(player);
        }
        next.playing(players);
    }

    /** The dice in a cup that stands on the board, or null when it is empty. */
    PackedDie @Nullable [] parkedLoad(boolean opposite) {
        return packed[opposite ? 1 - actor : actor];
    }

    /** What the die is that has been put into the cup in the hand as the how manieth. */
    DieKind loadedKind(int slot) {
        return packed[actor] != null ? packed[actor][slot].kind() : game.kind(gather == null ? slot : gather.die(slot));
    }

    /** What a die on the board is, also when it is still being put away while the match has gone on. */
    DieKind visibleKind(int die) {
        if (stowing()) {
            for (int slot = 0; slot < gather.count; slot++) if (gather.die(slot) == die) return packed[actor][slot].kind();
        }
        return game.kind(die);
    }

    // --- places ---

    float surface() {
        return (float) center.y;
    }

    /** Where the viewer looks from their seat, in radians. */
    private float seatYaw() {
        return (float) Mth.atan2(-forward.x, forward.z);
    }

    private TableSide place(int side) {
        return new TableSide(center, new Quaternionf().rotationY(side == FarkleGame.HOST ? Mth.PI - seatYaw() : -seatYaw()));
    }

    void renderStakes(long now, PoseStack pose, SubmitNodeCollector buffers, int light) {
        stakes.render(place(FarkleGame.HOST), place(FarkleGame.RIVAL), now, pose, buffers, light);
    }

    /** The place of the one whose throw is on the table, or of the one opposite. */
    TableSide side(boolean opposite) {
        return place(opposite ? 1 - actor : actor);
    }

    /** A point in the table space of the one whose throw is on the table, relative to the block. */
    private Vec3 fromTable(Vector3f p) {
        return side(false).at(p);
    }

    private Vector3f local(Vec3 p) {
        return side(false).from(p);
    }

    private void clearTable() {
        gather = null;
        load = null;
        for (TableDie d : dice) d.takeOff();
        nextSlot = 0;
    }

    // The row settles before the hand collects the remaining dice.
    private void setAsideOnTable(long now) {
        Vector3f[] sources = new Vector3f[dice.length];
        handPace = !remote(actor) ? PickingHands.PACE : Tempo.time(behind() ? .85f : 1.3f);
        setAsideUntil = now + takeMs() + carryMs() + leaveMs();
        int first = nextSlot;
        boolean anyKept = false;
        for (int i = 0; i < 6; i++) {
            TableDie d = dice[i];
            if (!game.kept[i]) {
                sources[i] = local(d.shown);
                if (d.slot >= 0) d.yaw = d.aligned();
                d.onTable = true;
                d.slot = -1;
                d.nudge = null;
                continue;
            }
            anyKept = true;
            if (d.slot < 0) {
                d.over = false;
                d.slot = nextSlot++;
                d.recoil = null;
                d.moveStart = now;
                d.moveFrom = d.shown;
                d.yawFrom = d.yaw;
            }
        }
        if (nextSlot > first) carryToRow(first, sources, now);
        if (!anyKept) nextSlot = 0;
        gather = new DiceGather(now + (anyKept ? takeMs() + carryMs() + leaveMs()
                : rubbed || rubbing ? 60 : 450), sources, false, calm());
        setAsideUntil = gather.at(gather.withdraw);
        audio.gather(gather, this::fromTable);
    }

    /** What the bot has picked hops to its row, and the dice it throws next fade off the board. */
    private void hopToRow(long now) {
        setAsideUntil = now + HOP_MS;
        int first = nextSlot;
        boolean anyKept = false;
        List<FadingDice.Left> thrown = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            TableDie d = dice[i];
            if (!game.kept[i]) {
                if (isVisible(i, now)) thrown.add(left(i, now));
                d.takeOff();
                continue;
            }
            anyKept = true;
            if (d.slot >= 0) continue;
            d.slot = nextSlot++;
            d.recoil = null;
            d.moveStart = now + (d.slot - first) * 14;
            d.moveFrom = d.shown;
            d.yawFrom = d.yaw;
        }
        int count = nextSlot - first;
        if (count > 0) audio.gather(now, keptSlot(first), count);
        for (TableDie d : dice) if (d.slot >= first) audio.placed(d.moveStart + HOP_MS, keptSlot(d.slot), count);
        fading.leave(thrown, drift(), now);
        if (anyKept) return;
        audio.gather(now, center, 6);
        nextSlot = 0;
    }

    /**
     * Both hands take the picked dice to the row.
     *
     * @param first the first new place of the row
     * @param free  where the other dice lie; the row pushes aside those that are in its way
     */
    private void carryToRow(int first, Vector3f[] free, long now) {
        // The new row is ordered from left to right.
        TableDie[] batch = Arrays.stream(dice).filter(d -> d.slot >= first)
                .sorted(Comparator.comparingDouble(d -> local(d.moveFrom).x)).toArray(TableDie[]::new);
        for (int i = 0; i < batch.length; i++) batch[i].slot = first + i;
        List<Vector3f> row = new ArrayList<>();
        for (int slot = 0; slot < nextSlot; slot++) row.add(local(keptSlot(slot)));
        List<Vector3f> lying = new ArrayList<>(row.subList(0, first));
        for (Vector3f die : free) if (die != null) lying.add(die);
        long landing = now + takeMs() + carryMs();
        audio.gather(now + takeMs(), keptSlot(first), batch.length);
        for (int i = 0; i < batch.length; i++) {
            TableDie d = batch[i];
            Vector3f from = local(d.moveFrom), to = row.get(d.slot);
            d.over = RowMove.blocked(from, to, lying);
            d.moveStart += i * 14;
            audio.placed(landing + i * 14, keptSlot(d.slot), batch.length);
            if (i != 0 && i != batch.length - 1) continue;
            // The row lies to the left: another person takes a single die there without an arm across the chest.
            boolean useLeft = batch.length > 1 || remote(actor) ? i == 0 : from.x < 0;
            if (remote(actor)) others[actor].carry(from, to, d.over, useLeft, handPace, now);
            else hands.carry(from, to, d.over, useLeft, now);
        }
        // What lies on the places of the row moves aside.
        for (int i = 0; i < free.length; i++) {
            if (free[i] == null) continue;
            Vector3f here = free[i];
            Vector3f room = RowMove.makeRoom(here, row, lying.stream().filter(p -> p != here).toList());
            if (room == null) continue;
            lying.set(lying.indexOf(here), room);
            free[i] = room;
            dice[i].nudge = new Vector3f(here).sub(room);
            dice[i].nudgeStart = landing - NUDGE_MS;
        }
    }

    /**
     * Rolls the free dice. They come out from under the cup as it is lifted and settle in a heap around where it stood.
     * Those of the bot are thrown from its edge of the board.
     */
    private void roll(boolean fromCup) {
        packed[actor] = null;
        gather = null;
        load = null;
        TurnStep step = steps.remove();
        int lost = game.turnScore;
        game.roll(step.faces());
        long now = Util.getMillis(), start = fromCup ? shown(CupThrow.SPILL_START) : now + DiceMotion.TOSS_MS;
        DiceMotion motion = scatter(step.seed(), fromCup, start);
        audio.impacts(start, motion, Integer.bitCount(game.freeMask()), this::fromTable);
        if (game.phase == FarkleGame.Phase.FARKLE) wait = fromCup ? 35 : 66;
        else wait = fromCup ? 7 : 36;
        long lies = start + motion.duration;
        feelThrow(lost, step.seed(), fromCup ? Math.max(lies, shown(CupThrow.RELEASE) + 30) : lies, now);
    }

    /** Lays out the free dice with the tumble of this seed, beginning at the given time. */
    private DiceMotion scatter(long seed, boolean fromCup, long start) {
        int mask = game.freeMask();
        // In the order of their places.
        TableDie[] row = Arrays.stream(dice).filter(d -> d.slot >= 0)
                .sorted(Comparator.comparingInt(d -> d.slot)).toArray(TableDie[]::new);
        DiceMotion motion = new DiceMotion(new Random(seed), mask, fromCup,
                Arrays.stream(row).map(d -> local(keptSlot(d.slot))).toList());
        for (int i = 0; i < row.length; i++) {
            row[i].recoil = motion.row[i];
            row[i].recoilStart = start;
        }
        for (int i = 0; i < dice.length; i++) {
            if (motion.tracks[i] == null) continue;
            TableDie d = dice[i];
            d.track = motion.tracks[i];
            d.recoil = null;
            d.duration = motion.duration;
            d.rollStart = start;
            d.onTable = true;
            d.slot = -1;
            d.rest = fromTable(d.track.position(d.duration).add(0, Board.DIE / 2, 0));
            d.from = fromTable(d.track.position(0));
            d.shown = d.from;
            d.slide = d.slideFrom = d.slideTo = 0;
            d.contactAt = 0;
            d.yaw = d.track.yaw;
        }
        return motion;
    }

    // Room for a neighbour whose square face is rotated by 45 degrees.
    private float slideLimit(int die) {
        Vector3f p = local(dice[die].rest);
        float radius = 1.42f * Board.DIE;
        float shift = Math.min(.055f, (float) Board.KEPT_ROW - radius - p.z);
        for (TableDie other : dice) {
            if (!other.onTable || other.slot >= 0 || other == dice[die]) continue;
            Vector3f q = local(other.rest);
            float dx = q.x - p.x;
            if (q.z > p.z && Math.abs(dx) < radius) {
                shift = Math.min(shift, q.z - p.z - (float) Math.sqrt(radius * radius - dx * dx));
            }
        }
        float room = DiceMotion.CUP_ROOM + CupThrow.CUP_W / 2;
        if (Math.abs(CupThrow.REST.x - p.x) < room && p.z < CupThrow.REST.z) {
            shift = Math.min(shift, CupThrow.REST.z - p.z - room);
        }
        return Math.max(0, shift);
    }

    // --- what is to be seen of all that ---

    /** One of the viewer's own arms as it is seen now, also while it leaves the picture. Asked for once a frame. */
    @Nullable Matrix4f ownArm(boolean left, long now) {
        if (unloading()) return arms.follow(left, unload.arm(left, now), unload, now);
        if (selection != null) return arms.follow(left, selection.arm(left, now), selection.work(now), now);
        if (configuring) return arms.follow(left, null, this, now);
        OwnGesture shows = gesture(now);
        Matrix4f paying = stakes.arm(left, shows != null, now);
        if (paying != null) return arms.follow(left, paying, stakes, now);
        Matrix4f shown = shows == null ? null : shows.arm(left, (now - gestureFrom) / 1000f, camera.eyes(now));
        if (shown != null) return arms.follow(left, shown, shows, now);
        Object work = gathering(now) != null ? gather : cup(now) != null ? this : hands;
        if (handsStay(now)) return arms.follow(left, hands.pose(left, pointedAt(), 1, now), hands, now);
        // Another person reaches with the arms of their own body (see PlayerReach).
        return arms.follow(left, otherHands() ? null : arm(left, now), work, now);
    }

    /** From the moment they let go of the cup until the turn is over the viewer's own hands stay above the table. */
    private boolean handsStay(long now) {
        if (remote(actor) || !handsVisible() || gather != null || game.current != actor) return false;
        if (throwStart >= 0) return cycleTime(now) > CupThrow.RELEASE + .05f;
        return game.phase == FarkleGame.Phase.CHOOSING || game.phase == FarkleGame.Phase.FARKLE;
    }

    private @Nullable Matrix4f pickingArm(boolean left, long now) {
        if (!handsVisible() || throwTime(now) >= 0) return null;
        if (gathering(now) != null) return gather.arm(left, gatherTime(now));
        float presence = Ease.smooth((camera.lean(now) - .28f) / .72f);
        if (game.current != actor || (game.phase != FarkleGame.Phase.CHOOSING && throwStart < 0)) {
            presence *= 1 - Ease.smooth((now - withdrawAt) / 310f);
        }
        if (presence <= 0) return null;
        return hands.pose(left, pointedAt(), presence, now);
    }

    @Override
    public float cycleTime(long now) {
        if (throwStart < 0) return -1;
        float t = (now - throwStart) / 1000f;
        return remote(actor) ? CupCycle.outside(t, longer, held) : CupCycle.own(t, held);
    }

    @Override
    public DiceGather gathering(long now) {
        return gather != null && gather.active(gatherTime(now)) ? gather : null;
    }

    /** How much of the cups on the board is left, 1..0. They stay as long as somebody looks at the result. */
    float cups(long now) {
        UUID host = watched == null ? null : watched.host(), other = playerOf(FarkleGame.RIVAL);
        if (!over() || showing || looksOn(host) || looksOn(other)) cupsSeen = now;
        return 1 - Ease.smooth((now - cupsSeen) / (float) FadingDice.FADE_MS);
    }

    private boolean looksOn(UUID player) {
        return FarkleClient.attends(table, player) && !FarkleClient.setsUp(table, player);
    }

    boolean parkedCup(boolean opposite) {
        if (configuring || cupSize() <= 0) return false;
        int side = opposite ? 1 - actor : actor;
        // After the match somebody who sets up another one already has their cup in front of them.
        return hasHands(side) && (!over() || !FarkleClient.setsUp(table, playerOf(side)));
    }

    /** The size of a cup that stands on the board. */
    float cupSize() {
        return cups(frameTime);
    }

    @Override
    public boolean besideCup() {
        return true;
    }

    @Override
    public Matrix4f cup(long now) {
        if (configuring || !stowing() && (!handsVisible() || game.phase == FarkleGame.Phase.OVER)) return null;
        if (gathering(now) != null) return gather.cup(gatherTime(now), remote(actor));
        float t = cycleTime(now);
        if (t < 0 && (gather != null || t < -CupCycle.PICKUP_MS / 1000f)) return null;
        if (t >= CupThrow.DURATION) return null;
        return CupCycle.throwPose(t, gather != null, remote(actor));
    }

    // The pose of a die inside the cup, or null when it is not to be seen.
    Matrix4f insideCup(int index, long now) {
        if (stowing()) {
            if (index >= gather.count || gatherTime(now) < gather.landing(index)) return null;
            return new Matrix4f().translate(CupLoad.rest(index, gather.count)).rotate(packed[actor][index].rotation());
        }
        int shaken = Math.round(1000 * Math.max(0, longer > 0 ? cycleTime(now)
                : (now - throwStart) / 1000f * (remote(actor) ? Tempo.SPEED : 1)));
        if (load == null || shaken >= CupLoad.HIDDEN_MS) return null;
        if (gather == null && packed[actor] != null && index >= packed[actor].length) return null;
        if (gather != null && (index >= gather.count || gatherTime(now) < gather.landing(index))) return null;
        Matrix4f pose = new Matrix4f().translate(load.position(index, Math.max(0, shaken)));
        if (gather == null) return pose.rotate(packed[actor] == null ? Board.FACE_UP[index] : packed[actor][index].rotation());
        int die = gather.die(index);
        return pose.rotateY(gather.yaw(die, gatherTime(now), dice[die].yaw)).rotate(Board.FACE_UP[game.dice[die] - 1]);
    }

    boolean isVisible(int die, long now) {
        TableDie d = dice[die];
        if (gather != null && d.slot < 0) return gather.visible(die, gatherTime(now));
        long seen = throwStart >= 0 ? shown(CupThrow.REVEAL)
                : hasHands(actor) ? d.rollStart : d.rollStart - DiceMotion.TOSS_MS;
        return d.onTable && now >= Math.min(seen, d.rollStart);
    }

    /** How large this die is drawn: one that the bot throws comes from nowhere. */
    float size(int die, long now) {
        TableDie d = dice[die];
        if (hasHands(actor) || d.slot >= 0) return 1;
        return Ease.smooth(2.4f * (now - d.rollStart + DiceMotion.TOSS_MS) / DiceMotion.TOSS_MS);
    }

    /** The hand has let this die go into the cup. */
    boolean inCup(int die, long now) {
        return gather != null && dice[die].slot < 0 && gather.released(die, gatherTime(now));
    }

    private float gatherProgress(TableDie d, long now) {
        if (!hasHands(actor)) return Ease.smooth((now - d.moveStart) / (float) HOP_MS);
        return Ease.soft((now - d.moveStart - takeMs()) / (float) carryMs(), 0, 1);
    }

    Vec3 position(int die, long now) {
        TableDie d = dice[die];
        if (gather != null && d.slot < 0) {
            Vector3f p = gather.position(die, gatherTime(now));
            if (d.nudge != null) p.fma(1 - Ease.smooth((now - d.nudgeStart) / (float) NUDGE_MS), d.nudge);
            return fromTable(p);
        }
        if (d.slot >= 0) {
            // Set aside: a short hop from where it lay to its place in the row.
            float t = gatherProgress(d, now);
            double rise = hasHands(actor) ? RowMove.height(t, d.over) : .12 * Mth.sin(t * Mth.PI);
            d.shown = d.moveFrom.lerp(keptSlot(d.slot), t).add(0, rise, 0);
            if (d.recoil != null && now >= d.recoilStart) {
                d.shown = d.shown.add(fromTable(d.recoil.offset(now - d.recoilStart)).subtract(center));
            }
            d.lastFrame = now;
            return d.shown;
        }
        if (now < d.rollStart + d.duration) {
            Vector3f up = rotation(die, now).transformInverse(new Vector3f(0, 1, 0)).absolute();
            float contact = DieHull.extent(up.x, up.y, up.z);
            if (now < d.rollStart && hasHands(actor)) {
                // Begin expanding only once the lifted rim clears the corners.
                long opening = shown(CupThrow.REVEAL) + 36;
                float u = (now - opening) / (float) (d.rollStart - opening);
                Vec3 p = fromTable(CupThrow.SPILL).lerp(d.from, Ease.smooth(u));
                d.shown = new Vec3(p.x, center.y + contact, p.z);
            } else {
                d.shown = fromTable(d.track.position(now - d.rollStart).add(0, contact, 0));
            }
            d.lastFrame = now;
            return d.shown;
        }
        float drawn = (now - d.contactAt) / (float) d.slideTime;
        d.slide = Mth.lerp(Ease.soft(drawn, 0, 1), d.slideFrom, d.slideTo);
        double lift = !hasHands(actor) && game.selected[die] ? .032 : hovered == die && choosing() ? .009 : 0;
        double height = d.lastFrame < d.rollStart + d.duration ? d.rest.y
                : Mth.lerp(1 - Math.exp(-(now - d.lastFrame) / 65.0), d.shown.y, d.rest.y + lift);
        Vec3 slide = fromTable(new Vector3f(0, 0, d.slide)).subtract(center);
        d.shown = d.rest.add(slide.x, height - d.rest.y, slide.z);
        d.lastFrame = now;
        return d.shown;
    }

    Quaternionf rotation(int die, long now) {
        TableDie d = dice[die];
        float yaw = d.yaw;
        if (gather != null && d.slot < 0) yaw = gather.yaw(die, gatherTime(now), yaw);
        boolean rolling = now - d.rollStart < d.duration;
        if (d.slot >= 0) {
            // straighten up along the table edge while hopping
            yaw = Mth.lerp(gatherProgress(d, now), d.yawFrom, d.aligned());
            rolling = false;
        }
        Quaternionf local = rolling ? d.track.rotation(now - d.rollStart) : new Quaternionf().rotationY(yaw);
        return side(false).turn().mul(local).mul(Board.FACE_UP[game.dice[die] - 1]);
    }

    // Dice set aside this turn line up along the current player's edge of the table, left of the cup.
    private Vec3 keptSlot(int slot) {
        // at most five are ever kept (six means hot dice)
        return fromTable(new Vector3f((slot - 2) * .17f - .25f, Board.DIE / 2, (float) Board.KEPT_ROW));
    }

    // Dice are picked where they are drawn, also while the camera moves.
    boolean pickable(int die) {
        return camera.leaning() && dice[die].onTable && dice[die].slot < 0 && dice[die].spot.r > 0;
    }

    int dieAt(double mouseX, double mouseY) {
        int best = -1;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < 6; i++) {
            TableDie die = dice[i];
            double distance = die.spot.distance(mouseX, mouseY);
            // A second click at the original position can undo the selection after a nudge.
            if (game.selected[i] && distance > die.spot.r) distance = die.restSpot.distance(mouseX, mouseY);
            if (pickable(i) && distance <= die.spot.r && distance < bestDistance) {
                best = i;
                bestDistance = distance;
            }
        }
        return best;
    }
}
