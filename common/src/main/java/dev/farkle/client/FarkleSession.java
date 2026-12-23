package dev.farkle.client;

import org.joml.Matrix4f;
import dev.farkle.game.DieKind;
import dev.farkle.game.FarkleGame;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.MatchState;
import dev.farkle.game.TurnStep;
import dev.farkle.table.Pouch;
import dev.farkle.table.TableNet;
import dev.farkle.table.TableNet.Request;
import dev.farkle.table.TableNet.Rival;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.Random;

/**
 * What the player sees of a match. The server throws the dice and plays the bot; this copy of the rules follows
 * its steps at the pace of the animations.
 */
public final class FarkleSession implements Handwork {

    static final float DIE = 0.106f; // edge length in blocks
    // Inside the 28-unit board, each rail takes 1.5 model units.
    static final double FIELD_EDGE = (14 - 1.5) / 16.0;
    static final double KEPT_ROW = FIELD_EDGE - 0.07;
    private static final int NUDGE_MS = 140;
    static final int LEAN_MS = 580;
    static final float PICK_PITCH = 70;
    static final Vector3f PICK_EYE = new Vector3f(0, 1.48f, 0.69f);
    /** Rotation that puts face n (index n-1) on top of a die model whose faces are +Y=1, +Z=2, +X=3, -X=4, -Z=5, -Y=6. */
    static final Quaternionf[] FACE_UP = {
            new Quaternionf(),
            new Quaternionf().rotationX(-Mth.HALF_PI),
            new Quaternionf().rotationZ(Mth.HALF_PI),
            new Quaternionf().rotationZ(-Mth.HALF_PI),
            new Quaternionf().rotationX(Mth.HALF_PI),
            new Quaternionf().rotationX(Mth.PI),
    };

    /** Camera override: position and angles. */
    public record View(Vec3 pos, float yaw, float pitch) {
    }

    static final class Die {
        boolean onTable;        // drawn at all; dice going back into the cup are taken off the table
        Vec3 rest = Vec3.ZERO;  // where it lies after the roll, relative to the block origin
        Vec3 from = Vec3.ZERO;  // where it leaves the cup
        Vec3 shown = Vec3.ZERO; // drawn position, eased towards its target
        long rollStart = Long.MIN_VALUE / 2;
        long lastFrame;
        int duration;
        float yaw;
        DiceMotion.Track track;
        DiceMotion.Recoil recoil;
        long recoilStart;
        // Set aside: a fixed place in its player's row, reached with a short hop.
        int slot = -1;
        long moveStart;
        Vec3 moveFrom = Vec3.ZERO;
        float yawFrom;
        boolean over;           // carried over other dice on the way to the row
        Vector3f nudge;         // from its new place back to the one where it was in the way of the row
        long nudgeStart;
        float slide, slideFrom, slideTo;
        long contactAt;
        int slideTime = 1;
        // Projected by the renderer each frame, used for mouse picking (GUI-scaled pixels).
        float screenX;
        float screenY;
        float screenR;
        float restX, restY;
    }

    final BlockPos table;
    FarkleGame game;
    boolean configuring = true;
    PouchSelection selection;

    int loadedIndex(int slot) {
        return gather == null ? slot : gather.die(slot);
    }

    DieKind loadedKind(int slot) {
        return packed[actor] == null ? game.kind(loadedIndex(slot)) : packed[actor][slot].kind();
    }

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
        armsFrom = now;
        // They look down at the row again, as they do at any dice they gather.
        leanFrom = leanAmount(now);
        leanStart = now;
        leaning = true;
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
        audio.gather(gather.at(gather.contact(gather.first())), fromTable(sources[gather.first()]), 6);
        audio.load(gather, this::fromTable);
        audio.pickup(gather.at(gather.leave), fromTable(CupThrow.REST));
        confirmThrow(now);
    }
    final Die[] dice = new Die[6];
    int hovered = -1;

    /** Received from the server but not shown yet. */
    private final Queue<TurnStep> steps = new ArrayDeque<>();
    private int move;
    /** The other person at the table; null against the stranger. */
    Rival rival;
    /** What the server has said last about the match and the other person. */
    private TableNet.State told;
    /** An onlooker's copy: both sides are played by others, and the first of them is the "human" here. */
    private TableNet.Shown watched;
    /** Whose throw is on the table. Their side is the near one in table space. */
    private int actor = FarkleGame.HUMAN;
    private int pickMove = -1, pickMask, pickHover = -1; // what the person on turn has picked so far and points at
    private int toldHover = -1;
    private int touched = -1;  // the die that was picked last
    private long toldAt;
    private boolean confirmed; // the result of the coming throw has arrived
    private final Vec3 center;                           // middle of the playing field, relative to the origin block
    private Vec3 forward = new Vec3(0, 0, 1);            // from the player's side towards the far edge
    private int wait;
    final TableAudio audio = new TableAudio();
    private boolean readyToAct; // the one across has picked their dice
    private boolean showing;
    // Sample once when Minecraft sets up the camera. The board and its audio
    // must use the same pose even when drawing the world takes a long frame.
    private long frameTime;
    private long shownAt;
    private long hiddenAt = Long.MIN_VALUE / 2;
    private long throwStart = -1; // cup throw (may lie in the future while dice are set aside)
    private boolean released;
    private long setAsideUntil;   // stay leaned in until the picked dice reach their row
    private int nextSlot;
    private boolean leaning;
    private long leanStart = Long.MIN_VALUE / 2;
    private float leanFrom;
    private PickingHands hands = new PickingHands();
    private final QuietHands[] others = {new QuietHands(), new QuietHands()};
    private float handPace = 1;
    private DiceGather gather;
    record PackedDie(DieKind kind, Quaternionf rotation) {}
    private final PackedDie[][] packed = new PackedDie[2][];
    /** The viewer's own dice that wait in the cup for an opponent, or null. */
    private PackedDie[] stowed;
    /** They go back into the pouch, since nobody has come. */
    private CupUnload unload;
    /** An onlooker still sees these dice being laid out for the opening throw. */
    private PouchSpread row;
    /** The side that wins as soon as what is under way has been seen, or -1 while the match goes on. */
    private int endsFor = -1;
    /** The decision that is awaited from a person, since when, and the last one the server was told is overdue. */
    private int awaited = -1, overdue = -1;
    private long awaitedFrom;
    /** Since when the opponent is not at the table, or -1. */
    private long awayFrom = -1;
    /** The turn has ended because its time was up. */
    boolean late;
    Stranger stranger;
    /** The arms of the viewer come into the picture from here on, to sweep up the row they have chosen. */
    private long armsFrom = Long.MIN_VALUE / 2;
    /** The other side is played by somebody of this world. What they decide is known at once, so it is only acted out. */
    private boolean byGuest;
    private java.util.UUID partner;
    /** The die such a one thinks about before taking the first one, or -1, and whether they have thought already. */
    private int considered = -1;
    private boolean decided;
    /** The server has yet to say whether the one the viewer has asked will come. */
    boolean asking;
    /** The viewer has got up from a match that was over. There is no need to show its end again. */
    private boolean resultSeen;

    /** A die that nobody is there to take away. It becomes smaller until it is gone. */
    record Ghost(Vec3 at, Quaternionf turn, DieKind kind, DiceTableRenderer.Make make) {}
    private static final int FADE_MS = 340;
    final java.util.List<Ghost> ghosts = new java.util.ArrayList<>();
    private long fadeStart = Long.MIN_VALUE / 2, cupsSeen = Long.MIN_VALUE / 2;

    static PackedDie[] fresh(java.util.List<DieKind> kit) {
        PackedDie[] dice = new PackedDie[kit.size()];
        for (int i = 0; i < dice.length; i++) dice[i] = new PackedDie(kit.get(i), FACE_UP[i]);
        return dice;
    }

    // Every match starts with full cups, in which the dice lie as they were put there.
    private PackedDie[] readyCup(int side) {
        var kit = kit(side);
        PackedDie[] ready = side == FarkleGame.HUMAN && watched == null ? stowed : FarkleClient.cup(table, playerOf(side), kit);
        return TableSetup.kinds(ready, kit) ? ready.clone() : fresh(kit);
    }

    PackedDie[] parkedLoad(boolean opposite) {
        return packed[opposite ? 1-actor : actor];
    }

    private boolean stowing() {
        return gather != null && gather.stowing;
    }

    DieKind visibleKind(int i) {
        if (stowing()) {
            for (int slot=0; slot<gather.count; slot++)
                if (gather.die(slot)==i) return packed[actor][slot].kind();
        }
        return game.kind(i);
    }
    private CupLoad load;
    private long withdrawAt = Long.MIN_VALUE / 2;

    FarkleSession(BlockPos table, double surface) {
        this.table = table;
        center = new Vec3(1, surface, 1);
        for (int i = 0; i < 6; i++) {
            dice[i] = new Die();
        }
        game = new FarkleGame(new Random());
        stranger = new Stranger(table);
        stranger.follow(this::strangerPlays, this::strangerSeat);
    }

    void newGame(MatchSettings settings) {
        rival = null;
        byGuest = false;
        reset(new FarkleGame(new Random(), settings));
        wait = 60; // somebody is just coming out of the smoke
        TableNet.toServer.accept(Request.start(table, settings, java.util.List.of(), false));
    }

    /** Offers a match to whoever sits down opposite, or accepts such an offer. The server's answer moves things on. */
    void playPerson(MatchSettings settings, java.util.List<DieKind> kit) {
        stowed = selection == null ? null : selection.spread.packed();
        selection = null;
        TableNet.toServer.accept(Request.start(table, settings, kit, true));
    }

    /** Asks somebody nearby. They come to the table first; the dice wait in the cup until then. */
    void playNeighbour(MatchSettings settings, java.util.List<DieKind> kit, java.util.UUID neighbour) {
        stowed = selection == null ? null : selection.spread.packed();
        selection = null;
        asking = true;
        TableNet.toServer.accept(Request.ask(table, settings, kit, neighbour));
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
    net.minecraft.network.chat.Component company() {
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
        return byGuest && !configuring && watched == null && awayFrom >= 0 && game.phase != FarkleGame.Phase.OVER;
    }

    /** The one of this world the viewer has played with last at this table, or null. */
    java.util.UUID partner() {
        return partner;
    }

    /** Nothing has been thrown yet in this match. */
    boolean fresh() {
        return move == 0;
    }

    private void reset(FarkleGame next) {
        game = next;
        for (int side = 0; side < 2; side++) packed[side] = readyCup(side);
        actor = next.current;
        pickMove = -1;
        touched = -1;
        configuring = false;
        wait = 15; // let the camera settle before the first throw
        throwStart = -1;
        setAsideUntil = 0;
        audio.clear();
        hands = new PickingHands();
        for (int side = 0; side < 2; side++) others[side] = new QuietHands();
        withdrawAt = leanStart = Long.MIN_VALUE / 2;
        leaning = false;
        leanFrom = 0;
        readyToAct = false;
        steps.clear();
        move = 0;
        endsFor = awaited = overdue = -1;
        awayFrom = -1;
        considered = -1;
        decided = false;
        late = resultSeen = false;
        clearTable();
    }

    // --- server ---

    /** Shows a match of other people to an onlooker. */
    void watch(TableNet.Shown shown) {
        watched = shown;
        face(Direction.from2DDataValue(shown.facing()));
        restore(new TableNet.State(table, false, java.util.Optional.of(shown.match()), java.util.Optional.empty()));
        row = move == 0 ? FarkleClient.row(table, shown.host()) : null;
        Stranger coming = FarkleClient.coming(table);
        if (coming == null) return;
        stranger = coming; // they have seen them come already
        stranger.follow(this::strangerPlays, this::strangerSeat);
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
        int hover = humanChoosing() && hovered >= 0 && pickable(hovered) ? hovered : -1;
        if (hover == toldHover || now - toldAt < 100 || !humanChoosing()) return;
        tellPick(hover, now);
    }

    private void tellPick(int hover, long now) {
        toldHover = hover;
        toldAt = now;
        TableNet.toServer.accept(Request.pick(table, move, game.selectedMask(), hover));
    }

    /** The die the hands of the one on turn are drawn to, in their table space, or null. */
    private Vector3f pointedAt() {
        int die = !remote(actor) ? hovered : foreseen(actor) ? considered : pickHover;
        boolean chooses = remote(actor) ? (foreseen(actor) || pickMove == move && steps.isEmpty()) && throwStart < 0
                && game.current == actor && game.phase == FarkleGame.Phase.CHOOSING && dice[Math.max(0, die)].slot < 0
                : humanChoosing() && die >= 0 && pickable(die);
        return die >= 0 && chooses ? local(dice[die].shown) : null;
    }

    @Override
    public Vector3f gaze(long now) {
        if (configuring || game.phase != FarkleGame.Phase.CHOOSING || game.current != actor || throwStart >= 0) return null;
        Vector3f die = pointedAt();
        return die != null ? die : touched >= 0 && now < dice[touched].contactAt + 900 ? local(dice[touched].shown) : new Vector3f(.1f, 0, .4f);
    }

    @Override
    public Vector3f hand(boolean left, long now) {
        return others[actor].point(left, pointedAt(), now);
    }

    /** The bot plays this side: a hooded stranger who belongs to nobody's world. */
    private boolean strange(int side) {
        return side == FarkleGame.BOT && !configuring && (watched != null ? watched.guest().isEmpty() : rival == null);
    }

    /** Whether the stranger is to be seen now. They come with a match and do not stay at a table their opponent has left. */
    private boolean strangerPlays() {
        if (selection != null) return selection.spread.hiding(Util.getMillis());
        return strange(FarkleGame.BOT) && (watched == null ? showing : !over() || FarkleClient.attends(table, watched.host()));
    }

    /** What the one of this side decides has been known since the last throw of their opponent. */
    private boolean foreseen(int side) {
        return side == FarkleGame.BOT && (byGuest || strange(side));
    }

    /** Whether the server tells what this side does. */
    private boolean remote(int side) {
        return side != FarkleGame.HUMAN || watched != null;
    }

    /** The other person who plays this side, or null. */
    private java.util.UUID playerOf(int side) {
        if (watched != null) return side == FarkleGame.HUMAN ? watched.host() : watched.guest().orElse(null);
        return side == FarkleGame.HUMAN || rival == null ? null : rival.id().orElse(null);
    }

    /** Whether the hands over the table are not the viewer's own, and their owner is there. */
    boolean otherHands() {
        return !configuring && remote(actor) && canAct(actor);
    }

    /** The other person of this side if they are around, or null. */
    private LivingEntity person(int side) {
        java.util.UUID id = playerOf(side);
        // Those who live here do nothing at the table unless they sit at it.
        if (id == null || byGuest && side == FarkleGame.BOT && !FarkleClient.attends(table, id)) return null;
        LivingEntity body = FarkleClient.body(id);
        return body != null && body.isAlive() && body.distanceToSqr(Vec3.atLowerCornerOf(table).add(center)) < 81 ? body : null;
    }

    /** Whether somebody is there whose hands can do what this side does. Dice and cup never move by themselves. */
    private boolean canAct(int side) {
        if (strange(side)) return watched != null || showing;
        return remote(side) ? person(side) != null : showing;
    }

    /** Whether they also look at the table, ready to begin something new. */
    private boolean ready(int side) {
        return canAct(side) && (!remote(side) || strange(side) || FarkleClient.attends(table, playerOf(side)));
    }

    // --- while somebody is away ---

    private java.util.List<DieKind> kit(int side) {
        return java.util.stream.IntStream.range(0, 6).mapToObj(i -> game.kind(side, i)).toList();
    }

    /** Whoever was about to throw is gone: the dice wait in the cup until they are back. */
    private void holdThrow() {
        if (gather != null || packed[actor] == null) {
            packed[actor] = fresh(java.util.stream.IntStream.range(0, 6).filter(i -> (game.freeMask() >> i & 1) != 0)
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
        scatter(step.seed(), now - 60_000);
        wait = 30;
    }

    /** What they did before they went is simply done, without hands. */
    private void catchUp(long now) {
        TurnStep step = steps.remove();
        readyToAct = decided = false;
        considered = -1;
        game.select(step.mask());
        if (step.bank() || step.late()) {
            packed[actor] = fresh(kit(actor));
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

    private void placeInRow(Die d) {
        d.onTable = true;
        d.slot = nextSlot++;
        d.recoil = null;
        d.moveStart = Long.MIN_VALUE / 2;
        d.moveFrom = d.shown = keptSlot(d.slot);
        d.yawFrom = d.yaw = 0;
    }

    /** The arm of the one who plays, in table space, or null. */
    Matrix4f arm(boolean left, long now) {
        if (remote(actor)) return null;
        float t = cycleTime(now);
        if (t < 0 && (gather != null || t <= -CupCycle.PICKUP_MS/1000f)) return pickingArm(left, now);
        Matrix4f cup = cup(now);
        if (cup == null) return pickingArm(left, now);
        if (t < 0) {
            float take = left ? CupCycle.ease(t,-.38f,0) : CupCycle.ease(t,-CupCycle.PICKUP_MS/1000f,-CupCycle.LIFT_MS/1000f);
            if (take == 0) return null;
            Matrix4f arm = left ? CupThrow.supportingArm(cup,0) : CupThrow.holdingArm(cup,0);
            return arm.translateLocal(0,.14f*take*(1-take),1-take);
        }
        if (!left) return CupThrow.holdingArm(t > CupThrow.RELEASE ? CupThrow.cup(t) : cup, t);
        return t < CupThrow.SHAKE_UP ? CupThrow.supportingArm(cup, t) : CupThrow.leftArm(t);
    }

    /**
     * How this other person sits at the table in this frame, or null when they have nothing to do with it.
     *
     * @param present whether they still look at the table; one who has turned away only finishes the move under way
     */
    PlayerReach.Seat seat(LivingEntity player, boolean present) {
        int side = sideOf(player.getUUID());
        if (side < 0) return null;
        sample();
        boolean hands = side == actor && otherHands() && person(actor) == player;
        if (!present && !(hands && (isThrowing() || !steps.isEmpty() || endsFor >= 0))) return null;
        return seat(player, side, hands);
    }

    private PlayerReach.Seat seat(LivingEntity body, int side, boolean hands) {
        Quaternionf turn = side == FarkleGame.HUMAN ? seatRotation() : seatRotation().rotateY(Mth.PI);
        boolean active = hands && (stowing() || game.phase != FarkleGame.Phase.OVER);
        return new PlayerReach.Seat(body, active ? this : null, Vec3.atLowerCornerOf(table).add(center), turn);
    }

    /** The seat of the stranger, who is drawn here a little longer than they play. */
    private PlayerReach.Seat strangerSeat(LivingEntity body) {
        return seat(body, FarkleGame.BOT, strange(FarkleGame.BOT) && actor == FarkleGame.BOT && otherHands());
    }

    /** An onlooker has seen everything and those who played have left the table. */
    boolean deserted(java.util.function.Predicate<java.util.UUID> present) {
        long now = Util.getMillis();
        return watched != null && over() && fade(now) <= 0 && cups(now) <= 0 && stranger.gone(now)
                && !present.test(watched.host()) && watched.guest().filter(present).isEmpty();
    }

    /** Whether this person plays a match here that is not over. */
    boolean plays(java.util.UUID id) {
        return sideOf(id) >= 0 && game.phase != FarkleGame.Phase.OVER;
    }

    private int sideOf(java.util.UUID id) {
        if (configuring) return -1;
        if (watched == null) return rival != null && rival.id().filter(id::equals).isPresent() ? FarkleGame.BOT : -1;
        if (watched.host().equals(id)) return FarkleGame.HUMAN;
        return watched.guest().filter(id::equals).isPresent() ? FarkleGame.BOT : -1;
    }

    /**
     * The table camera leaves the player's own head free: others see it look at the opponent, and at the dice
     * while choosing.
     */
    void look(LocalPlayer player) {
        float yaw = (float) (Mth.atan2(-forward.x, forward.z) * Mth.RAD_TO_DEG);
        float pitch = !configuring && game.current == FarkleGame.HUMAN && game.phase == FarkleGame.Phase.CHOOSING ? 28 : 5;
        player.setYRot(Mth.rotLerp(0.25f, player.getYRot(), yaw));
        player.setXRot(Mth.lerp(0.25f, player.getXRot(), pitch));
    }

    private boolean handsVisible() {
        return remote(actor) ? otherHands() : showing;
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
        updateLean(frameTime);
    }

    void receive(TableNet.Steps update) {
        if (configuring || update.move() != move + 1) return; // answers a match that was given up
        move = update.move();
        steps.addAll(update.steps());
    }

    /**
     * Sitting down again keeps the table as it was left, unless the server knows better.
     *
     * @return whether the screen has to be opened for it
     */
    boolean open(TableNet.State update) {
        // The table was clicked more than once: this answer is older than anything done on the screen since.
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
            endEarly(FarkleGame.HUMAN);
            return;
        }
        if (state == null && !configuring) {
            // Whoever was asked cannot come: the viewer's own dice are still in the cup.
            if (byGuest && move == 0 && !dev.farkle.DicePouch.atTable(Minecraft.getInstance().player).isEmpty()) stowed = packed[FarkleGame.HUMAN];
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
                unload = new CupUnload(stowed, ownSide(), false, audio, Util.getMillis());
            }
            stowed = null;
        }
        if (state == null) return;
        move = state.move();
        if (move == 0) return; // the opening throw follows
        packed[actor] = null;
        for (int i = 0; i < 6; i++) {
            if (game.kept[i]) placeInRow(dice[i]);
        }
        scatter(state.seed(), Util.getMillis() - 60_000);
    }

    // The table has changed while the viewer was choosing dice.
    private void dropChoice() {
        if (selection != null && !selection.spread.closing()) {
            TableNet.toServer.accept(TableNet.Handle.of(table, TableNet.Handle.Act.CANCEL, -1));
        }
        selection = null;
    }

    /** The viewer's own place, for their dice pouch. */
    PouchSpread.Side ownSide() {
        return new PouchSpread.Side(center, seatRotation());
    }

    /** The viewer's own cup and pouch before a match. */
    void renderChoice(Matrix4f toClip, com.mojang.blaze3d.vertex.PoseStack pose,
                      net.minecraft.client.renderer.MultiBufferSource buffers, int light) {
        if (!showing) return;
        if (unloading()) {
            unload.render(frameTime, pose, buffers, light);
            return;
        }
        if (selection != null) selection.render(frameTime, toClip, pose, buffers, light);
        if (selection != null && selection.spread.gathering(frameTime) != null) return;
        PackedDie[] dice = selection != null ? selection.spread.done(frameTime) ? selection.spread.packed() : null
                : stowed != null ? stowed
                : dev.farkle.DicePouch.atTable(Minecraft.getInstance().player).isEmpty() ? fresh(FarkleGame.ORDINARY) : null;
        DiceTableRenderer.cup(ownSide(), CupCycle.parked(), dice, dice == null ? 0 : dice.length, pose, buffers, light);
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
            audio.throwCup(throwStart, Integer.bitCount(game.freeMask()), this::fromTable, remote(actor), gather != null);
            float calm = remote(actor) ? DiceGather.CALM : 1;
            if (gather == null) audio.pickup(throwStart - Math.round(CupCycle.LIFT_MS * calm), fromTable(CupThrow.REST));
        } else {
            throwStart = Math.max(throwStart, now + 100);
        }
    }

    private int gatherTime(long now) {
        int elapsed = gather.elapsed(now);
        return throwStart > now ? Math.min(elapsed, gather.duration - 1) : elapsed;
    }

    // --- camera ---

    void show() {
        showing = true;
        frameTime = shownAt = Util.getMillis();
        sit();
    }

    /** Two people face each other, one alone sits where they stand. */
    private void sit() {
        if (rival != null && rival.facing() >= 0) {
            face(Direction.from2DDataValue(rival.facing()));
            return;
        }
        if (rival != null) return;
        Vec3 toTable = Vec3.atLowerCornerOf(table).add(center).subtract(Minecraft.getInstance().player.position());
        face(Direction.getNearest(toTable.x, 0, toTable.z));
    }

    private void face(Direction direction) {
        forward = Vec3.atLowerCornerOf(direction.getNormal());
    }

    void hide() {
        resultSeen = game.phase == FarkleGame.Phase.OVER;
        selection = null;
        unload = null;
        audio.clear();
        showing = false;
        // The hands are gone too, and with their opponent the stranger.
        if (!configuring && throwStart >= 0 && !released && (!remote(actor) || strange(actor))) holdThrow();
        hiddenAt = Util.getMillis();
        if (stowing() && (!remote(actor) || strange(actor))) fadeOut(hiddenAt);
        FarkleClient.KEYS.leaving(hiddenAt);
        FarkleClient.leave(table);
    }

    /** 0 = the player's own view, 1 = the table camera. Eases in on open and out on close. */
    private float openBlend(long now) {
        float t = showing ? (now - shownAt) / 600f : 1 - (now - hiddenAt) / (float) TableKeys.EXIT_MS;
        return PickingHands.smooth(t);
    }

    long frameTime() {
        return frameTime;
    }

    /** Table camera blended with the vanilla one, or null when the table is not in use. */
    View view(Vec3 camPos, float camYaw, float camPitch) {
        long now = frameTime = Util.getMillis();
        float open = openBlend(now);
        if (open <= 0) {
            return null;
        }
        float amount = updateLean(now);
        // Move the eye and change the pitch together, keeping the dice in view.
        float lean = remote(actor) ? 0 : CupThrow.lean(throwTime(now));
        Vector3f seat = new Vector3f(CupThrow.SEAT).add(0.018f * lean, -0.024f * lean, -0.07f * lean);
        Vec3 pos = Vec3.atLowerCornerOf(table).add(fromSeat(seat.lerp(PICK_EYE, amount)));
        float pitch = Mth.lerp(amount, CupThrow.SEAT_PITCH + 1.65f * lean, PICK_PITCH);
        float yaw = (float) (Mth.atan2(-forward.x, forward.z) * Mth.RAD_TO_DEG);
        return new View(camPos.lerp(pos, open), camYaw + Mth.wrapDegrees(yaw - camYaw) * open, Mth.lerp(open, camPitch, pitch));
    }

    private float updateLean(long now) {
        float amount = leanAmount(now);
        boolean target = leanTarget(now);
        if (target != leaning) {
            leanFrom = amount;
            leanStart = now;
            leaning = target;
        }
        return amount;
    }

    float leanAmount(long now) {
        float t = Math.clamp((now - leanStart) / (float) LEAN_MS, 0, 1);
        float eased = t * t * t * (10 + t * (6 * t - 15));
        return Mth.lerp(eased, leanFrom, leaning ? 1f : 0f);
    }

    /** A fixed field of view so the table is framed the same whatever the player's FOV setting. */
    double zoom(double fov) {
        return Mth.lerp(openBlend(Util.getMillis()), fov, 70);
    }

    // Lean over the table once the dice have settled and there is something to choose from;
    // stay there while picked dice are being set aside.
    private boolean leanTarget(long now) {
        // The viewer looks up when somebody comes while the pouch goes back to the belt.
        if (selection != null) return !selection.spread.loaded(now) && !selection.spread.lifted(now);
        if (now < setAsideUntil) {
            return leaning;
        }
        boolean choosing = game.phase == FarkleGame.Phase.CHOOSING || game.phase == FarkleGame.Phase.FARKLE;
        if (!choosing || throwStart >= 0) {
            return false;
        }
        return !rolling(now);
    }

    private boolean rolling(long now) {
        for (Die d : dice) {
            if (d.onTable && d.slot < 0 && now - d.rollStart < d.duration + 150) {
                return true;
            }
        }
        return false;
    }

    // --- turn flow, called 20 times a second by the screen ---

    void tick() {
        if (configuring) return;
        long now = Util.getMillis();
        if (rival != null && watched == null) {
            if (FarkleClient.attends(table, playerOf(FarkleGame.BOT))) awayFrom = -1;
            else if (awayFrom < 0) awayFrom = now;
        }
        if (row != null) {
            if (!row.done(now)) return;
            FarkleClient.release(table, playerOf(FarkleGame.HUMAN));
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
            float t = (now - throwStart) / 1000f;
            // Prepare the outcome one client tick before the rim rises. The
            // render clock, not the next 20 Hz tick, controls the reveal.
            if (!released && t >= CupThrow.REVEAL - 0.05f) {
                released = true;
                roll();
            }
            // Let the player see the uncovered dice before the overhead cut.
            if (t >= CupThrow.DURATION + 0.75f) {
                throwStart = -1;
            }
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
                collectTurn(now);
                game.pass();
                late = false;
                readyToAct = false;
                wait = stowing() ? 3 : 15;
            }
            case START -> {
                // As in the reference there is no roll button: every turn opens with a throw.
                if (!throwArrived()) return;
                if (!ready(game.current)) {
                    // Only when more has happened since is there no point in waiting for them.
                    if (steps.size() > 1) layOut(now);
                    return;
                }
                throwCup(now, false);
            }
            case CHOOSING -> {
                if (!remote(game.current)) {
                    if (!steps.isEmpty() && steps.peek().late()) timeUp();
                    else if (playsPerson()) hurry(now);
                } else personStep(now);
            }
            default -> {
            }
        }
    }

    /** The one across picks dice and acts, as fast as their hands can follow. */
    private void personStep(long now) {
        if (!canAct(actor)) {
            awaited = -1; // they get all the time again when they are back
            if (!steps.isEmpty()) catchUp(now);
            return;
        }
        if (steps.isEmpty()) {
            if (awayFrom >= 0) awaited = -1;
            else if (playsPerson()) await(now);
            if (pickMove == move) pickTowards(pickMask, now);
            return;
        }
        if (steps.peek().late()) {
            timeUp();
            return;
        }
        if (foreseen(actor) && !decided) {
            // They look the dice over, with a hand above the one they like.
            int wanted = steps.peek().mask() & game.freeMask();
            boolean first = considered < 0;
            considered = wanted == 0 ? 0 : Integer.numberOfTrailingZeros(wanted);
            decided = !first;
            wait = first ? 8 + java.util.concurrent.ThreadLocalRandom.current().nextInt(16) : 0;
            if (first) return;
        }
        if (pickTowards(steps.peek().mask(), now)) return;
        if (!readyToAct) {
            readyToAct = true;
            wait = 6;
            return;
        }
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

    private void await(long now) {
        if (awaited == move) return;
        awaited = move;
        awaitedFrom = now;
    }

    /** The viewer has to decide. Their time begins when they see the dice, so only their client can say when it is over. */
    private void hurry(long now) {
        await(now);
        if (timeLeft(now) > 0 || overdue == move) return;
        overdue = move;
        TableNet.toServer.accept(Request.of(table, Request.Kind.EXPIRE, move, 0));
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
        boolean waits = awaited == move && playsPerson() && watched == null && endsFor < 0
                && game.phase == FarkleGame.Phase.CHOOSING && throwStart < 0;
        return !waits ? -1 : Math.max(0, awaitedFrom + 1000L * dev.farkle.game.TableMatch.DECISION_SECONDS - now);
    }

    /** Milliseconds the opponent has left to come back, or -1 while they are here. */
    long awayLeft(long now) {
        return awayFrom < 0 || !playsPerson() || endsFor >= 0 || game.phase == FarkleGame.Phase.OVER ? -1
                : Math.max(0, awayFrom + 1000L * dev.farkle.game.TableMatch.RETURN_SECONDS - now);
    }

    // --- a match that ends early ---

    /** Nothing new happens any more, but a throw that is in the air still lands. */
    private void endEarly(int winner) {
        if (game.phase == FarkleGame.Phase.OVER) return;
        TurnStep landing = throwStart >= 0 && !released && throwArrived() ? steps.peek() : null;
        steps.clear();
        if (landing != null) steps.add(landing);
        else if (throwStart >= 0 && !released) holdThrow();
        if (row != null) FarkleClient.release(table, playerOf(FarkleGame.HUMAN));
        row = null;
        endsFor = winner;
    }

    // Whoever had the dice takes them back into the cup, as after any turn.
    private void finish(long now) {
        withdrawAt = now;
        if (java.util.Arrays.stream(dice).allMatch(d -> d.onTable)) {
            collectTurn(now);
        } else {
            packed[actor] = fresh(kit(actor));
            fadeOut(now);
        }
        game.end(endsFor);
        endsFor = -1;
        wait = 0;
    }

    /** The match is over and nobody has anything left to do with the dice. */
    boolean over() {
        return game.phase == FarkleGame.Phase.OVER && !stowing();
    }

    /** The onlooker is not shown this match any more. */
    void unwatch() {
        endEarly(FarkleGame.HUMAN);
    }

    private void fadeOut(long now) {
        var left = new java.util.ArrayList<Ghost>();
        for (int i = 0; i < 6; i++) if (isVisible(i, now)) left.add(new Ghost(position(i, now), rotation(i, now), visibleKind(i), make(false)));
        clearTable();
        if (left.isEmpty()) return;
        ghosts.clear();
        ghosts.addAll(left);
        fadeStart = now;
    }

    /** The size of the dice that nobody takes away, 1..0. */
    float fade(long now) {
        return 1 - PickingHands.smooth((now - fadeStart) / (float) FADE_MS);
    }

    private boolean humanCanAct() {
        return !configuring && watched == null && endsFor < 0 && overdue != move && !guestAway()
                && game.current == FarkleGame.HUMAN && throwStart < 0 && wait == 0;
    }

    boolean canHumanRoll() {
        return humanCanAct() && game.canRoll();
    }

    boolean canHumanBank() {
        return humanCanAct() && game.canBank();
    }

    /** The player is picking dice and may act on them. */
    boolean humanChoosing() {
        return humanCanAct() && game.phase == FarkleGame.Phase.CHOOSING;
    }

    /** @return whether there is something left to be seen at the table */
    boolean giveUp() {
        if (move == 0) return false; // the server has not begun this match yet
        TableNet.toServer.accept(Request.of(table, Request.Kind.GIVE_UP, move, 0));
        endEarly(FarkleGame.BOT);
        return true;
    }

    /** A throw is being prepared or played: the status line stays quiet. */
    boolean isThrowing() {
        return throwStart >= 0 || stowing();
    }

    void humanRoll() {
        if (!humanChoosing() || !canHumanRoll()) {
            return;
        }
        TableNet.toServer.accept(Request.of(table, Request.Kind.ROLL, move, game.selectedMask()));
        throwCup(Util.getMillis(), true);
    }

    /** The player on turn sets the picked dice aside, if any, and throws the rest from the cup. */
    private void throwCup(long now, boolean picked) {
        actor = game.current;
        long delay = Math.round(CupCycle.PICKUP_MS * (remote(actor) ? DiceGather.CALM : 1)); // back to the seat first
        if (picked && game.setAside()) {
            setAsideOnTable(now);
            delay = gather.at(gather.duration) - now;
        }
        throwStart = now + delay;
        released = confirmed = false;
        load = new CupLoad(Integer.bitCount(game.freeMask()), gather != null);
        confirmThrow(now);
    }

    void humanBank() {
        if (canHumanBank()) {
            TableNet.toServer.accept(Request.of(table, Request.Kind.BANK, move, game.selectedMask()));
            bankDice(Util.getMillis());
        }
    }

    private void bankDice(long now) {
        withdrawAt = now;
        collectTurn(now);
        game.bank();
        wait = stowing() ? 3 : 20;
    }

    // Keep the outgoing kit, orientation and row in actor space even after game.current changes.
    private void collectTurn(long now) {
        if (!canAct(actor)) {
            packed[actor] = fresh(kit(actor));
            fadeOut(now);
            return;
        }
        Vector3f[] sources = new Vector3f[dice.length];
        for (int i=0; i<dice.length; i++) {
            Die d = dice[i];
            sources[i] = local(d.shown);
            if (d.slot >= 0) d.yaw = Math.round(d.yawFrom/Mth.HALF_PI)*Mth.HALF_PI;
            d.slot = -1;
        }
        gather = new DiceGather(now,sources,true,calm());
        PackedDie[] kit = packed[actor] = new PackedDie[gather.count];
        for (int slot=0; slot<kit.length; slot++) {
            int i = gather.die(slot);
            float yaw = gather.yaw(i,gather.withdraw,dice[i].yaw);
            kit[slot] = new PackedDie(game.kind(i),new Quaternionf().rotationY(yaw).mul(FACE_UP[game.dice[i]-1]));
        }
        setAsideUntil = gather.at(gather.withdraw);
        Vec3 rest = fromTable(CupThrow.REST);
        audio.pickup(gather.at(gather.leave),rest);
        audio.gather(gather.at(gather.contact(gather.first())),fromTable(sources[gather.first()]),kit.length);
        audio.load(gather,this::fromTable);
        audio.putAway(gather.at(gather.down),rest);
    }

    /** Another person takes more time than one's own hands, unless they are a turn ahead of what is shown. */
    private float calm() {
        // One who gives up wants to be gone.
        return !remote(actor) ? endsFor >= 0 ? .85f : DiceGather.OWN : behind() ? 1.1f : DiceGather.CALM;
    }

    private boolean behind() {
        return !foreseen(actor) && steps.stream().filter(step -> !step.isThrow()).count() > (game.phase == FarkleGame.Phase.CHOOSING ? 1 : 0);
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

    void humanToggle(int die) {
        if (humanChoosing() && pickable(die)) {
            long now = Util.getMillis();
            pick(die, now);
            tellPick(die, now);
        }
    }

    private void pick(int die, long now) {
        Die d = dice[die];
        game.toggle(die);
        d.slideFrom = d.slide;
        d.slideTo = game.selected[die] ? slideLimit(die) : 0;
        // Others are shown a little faster once they have made up their mind.
        float pace = !remote(actor) ? PickingHands.PACE : steps.isEmpty() || foreseen(actor) ? 1 : behind() ? .62f : .8f;
        int reach = remote(actor) ? others[actor].touch(local(d.shown), d.slideTo - d.slide, pace, now)
                : hands.touch(local(d.shown), d.slideTo - d.slide, now);
        d.slideTime = Math.round(QuietHands.DRAW * pace);
        touched = die;
        d.contactAt = now + reach;
        audio.touch(d.contactAt, d.shown, game.selected[die]);
    }

    /** Seconds into the player's cup throw, or -1 when no throw is under way (the cup then stands in its corner). */
    float throwTime(long now) {
        return throwStart < 0 || now < throwStart ? -1 : (now - throwStart) / 1000f;
    }

    /** A point seen from the viewer's own seat, relative to the origin block. */
    private Vec3 fromSeat(Vector3f p) {
        Vector3f w = seatRotation().transform(new Vector3f(p));
        return center.add(w.x, w.y, w.z);
    }

    /** A point in CupThrow's table space, relative to the origin block. */
    Vec3 fromTable(Vector3f p) {
        Vector3f w = tableRotation().transform(new Vector3f(p));
        return center.add(w.x, w.y, w.z);
    }

    float surface() {
        return (float) center.y;
    }

    /** Turns table space (x right, +z towards the one who throws) into the world. */
    Quaternionf tableRotation() {
        return actor == FarkleGame.HUMAN ? seatRotation() : seatRotation().rotateY(Mth.PI);
    }

    private Quaternionf seatRotation() {
        return new Quaternionf().rotationY(Mth.PI - (float) Mth.atan2(-forward.x, forward.z));
    }

    private void clearTable() {
        gather = null;
        load = null;
        for (Die d : dice) {
            d.onTable = false;
            d.slot = -1;
            d.nudge = null;
        }
        nextSlot = 0;
    }

    // The row settles before the hand collects the remaining dice.
    private void setAsideOnTable(long now) {
        Vector3f[] sources = new Vector3f[dice.length];
        handPace = !remote(actor) ? PickingHands.PACE : behind() ? .72f : 1;
        setAsideUntil = now + takeMs() + carryMs() + leaveMs();
        int first = nextSlot;
        boolean anyKept = false;
        for (int i = 0; i < 6; i++) {
            Die d = dice[i];
            if (!game.kept[i]) {
                sources[i] = local(d.shown);
                if (d.slot >= 0) d.yaw = Math.round(d.yawFrom / Mth.HALF_PI) * Mth.HALF_PI;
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
        if (nextSlot > first) {
            // Order the new row left to right so the two wrists don't cross.
            Die[] batch = java.util.Arrays.stream(dice).filter(d -> d.slot >= first)
                    .sorted(java.util.Comparator.comparingDouble(d -> local(d.moveFrom).x)).toArray(Die[]::new);
            for (int i = 0; i < batch.length; i++) batch[i].slot = first + i;
            var row = new java.util.ArrayList<Vector3f>();
            for (int slot = 0; slot < nextSlot; slot++) row.add(local(keptSlot(slot)));
            var lying = new java.util.ArrayList<>(row.subList(0, first));
            for (Vector3f free : sources) if (free != null) lying.add(free);
            for (int i = 0; i < batch.length; i++) {
                Die d = batch[i];
                Vector3f from = local(d.moveFrom), to = row.get(d.slot);
                d.over = RowMove.blocked(from, to, lying);
                if (i != 0 && i != batch.length - 1) continue;
                boolean useLeft = batch.length == 1 ? from.x < 0 : i == 0;
                if (remote(actor)) others[actor].carry(from, to, d.over, useLeft, handPace, now);
                else hands.carry(from, to, d.over, useLeft, now);
            }
            // The row pushes aside what lies on its places; these dice go back into the cup next anyway.
            for (int i = 0; i < sources.length; i++) {
                if (sources[i] == null) continue;
                Vector3f here = sources[i];
                Vector3f room = RowMove.makeRoom(here, row, lying.stream().filter(p -> p != here).toList());
                if (room == null) continue;
                lying.set(lying.indexOf(here), room);
                sources[i] = room;
                dice[i].nudge = new Vector3f(here).sub(room);
                dice[i].nudgeStart = now + takeMs() + carryMs() - NUDGE_MS;
            }
        }
        int count = nextSlot - first;
        long landing = now + takeMs() + carryMs();
        if (count > 0) {
            audio.gather(now + takeMs(), keptSlot(first), count);
            for (Die d : dice) {
                if (d.slot < first) continue;
                int stagger = (d.slot - first) * 14;
                d.moveStart += stagger;
                audio.placed(landing + stagger, keptSlot(d.slot), count);
            }
        }
        if (!anyKept) nextSlot = 0;
        gather = new DiceGather(now + (anyKept ? takeMs() + carryMs() + leaveMs() : 450), sources, false, calm());
        setAsideUntil = gather.at(gather.withdraw);
        int free = Integer.bitCount(game.freeMask());
        audio.gather(gather.at(gather.contact(gather.first())), fromTable(sources[gather.first()]), free);
        audio.load(gather, this::fromTable);
        audio.pickup(gather.at(gather.leave), fromTable(CupThrow.REST));
    }

    /**
     * Rolls the free dice. They come out from under the cup as it is lifted and settle in a heap around where it stood,
     * as in the reference.
     */
    private void roll() {
        packed[actor] = null;
        gather = null;
        load = null;
        TurnStep step = steps.remove();
        game.roll(step.faces());
        long start = throwStart + Math.round(CupThrow.SPILL_START * 1000);
        DiceMotion motion = scatter(step.seed(), start);
        audio.impacts(start, motion, Integer.bitCount(game.freeMask()), this::fromTable);
        wait = game.phase == FarkleGame.Phase.FARKLE ? 35 : 7;
    }

    /** Lays out the free dice with the tumble of this seed, beginning at the given time. */
    private DiceMotion scatter(long seed, long start) {
        int mask = game.freeMask();
        // In the order of their places: which die took which place may differ for one who joined later.
        Die[] row = java.util.Arrays.stream(dice).filter(d -> d.slot >= 0)
                .sorted(java.util.Comparator.comparingInt(d -> d.slot)).toArray(Die[]::new);
        DiceMotion motion = new DiceMotion(new Random(seed), mask,
                java.util.Arrays.stream(row).map(d -> local(keptSlot(d.slot))).toList());
        for (int i = 0; i < row.length; i++) {
            row[i].recoil = motion.row[i];
            row[i].recoilStart = start;
        }
        for (int i = 0; i < dice.length; i++) {
            if (motion.tracks[i] == null) continue;
            Die d = dice[i];
            d.track = motion.tracks[i];
            d.recoil = null;
            d.duration = motion.duration;
            d.rollStart = start;
            d.onTable = true;
            d.slot = -1;
            d.rest = fromTable(d.track.position(d.duration).add(0, DIE / 2, 0));
            d.from = fromTable(d.track.position(0));
            d.shown = d.from;
            d.slide = d.slideFrom = d.slideTo = 0;
            d.contactAt = 0;
            d.yaw = d.track.yaw;
        }
        return motion;
    }

    private Vector3f local(Vec3 p) {
        Vec3 v = p.subtract(center);
        return tableRotation().transformInverse(new Vector3f((float)v.x, (float)v.y, (float)v.z));
    }

    // Leave room for a neighbour even when its square face is rotated 45 degrees.
    private float slideLimit(int die) {
        Vector3f p = local(dice[die].rest);
        float radius = 1.42f * DIE;
        float shift = Math.min(0.055f, (float) KEPT_ROW - radius - p.z);
        for (Die other : dice) {
            if (!other.onTable || other.slot >= 0 || other == dice[die]) continue;
            Vector3f q = local(other.rest);
            float dx = q.x - p.x;
            if (q.z > p.z && Math.abs(dx) < radius) {
                shift = Math.min(shift, q.z - p.z - (float)Math.sqrt(radius * radius - dx * dx));
            }
        }
        float beside = CupThrow.REST.x - p.x, room = DiceMotion.CUP_ROOM;
        if (Math.abs(beside) < room && p.z < CupThrow.REST.z) {
            shift = Math.min(shift, CupThrow.REST.z - p.z - (float)Math.sqrt(room * room - beside * beside));
        }
        return Math.max(0, shift);
    }

    Matrix4f pickingArm(boolean left, long now) {
        if (!handsVisible() || throwTime(now) >= 0) return null;
        if (gather != null && gather.active(gatherTime(now))) {
            float coming = 1 - PickingHands.smooth((now - armsFrom) / 320f);
            return gather.arm(left, gatherTime(now)).translateLocal(hands.away(left, now)).translateLocal(0, -.1f * coming, .8f * coming);
        }
        float presence = PickingHands.smooth((leanAmount(now) - 0.28f) / 0.72f);
        if (game.current != actor || (game.phase != FarkleGame.Phase.CHOOSING && throwStart < 0)) {
            presence *= 1 - PickingHands.smooth((now - withdrawAt) / 310f);
        }
        if (presence <= 0) return null;
        return hands.pose(left, pointedAt(), presence, now);
    }

    @Override
    public float cycleTime(long now) {
        if (throwStart < 0) return -1;
        float t = (now-throwStart)/1000f;
        return t < 0 && remote(actor) ? t/DiceGather.CALM : t; // takes the cup calmly; the throw itself is the same for all
    }

    @Override
    public DiceGather gathering(long now) {
        return gather != null && gather.active(gatherTime(now)) ? gather : null;
    }

    /** How much of the cups on the board is left, 1..0. They stay as long as somebody looks at the result. */
    float cups(long now) {
        java.util.UUID host = watched == null ? null : watched.host(), other = playerOf(FarkleGame.BOT);
        if (!over() || showing || looksOn(host) || looksOn(other)) cupsSeen = now;
        return 1 - PickingHands.smooth((now - cupsSeen) / (float) FADE_MS);
    }

    private boolean looksOn(java.util.UUID player) {
        return FarkleClient.attends(table, player) && !FarkleClient.setsUp(table, player);
    }

    boolean parkedCup(boolean opposite) {
        if (configuring || cupSize() <= 0 || make(opposite).shown() <= 0) return false;
        int side = opposite ? 1-actor : actor;
        // Somebody who sets up another match already has their cup in front of them.
        return !FarkleClient.setsUp(table, playerOf(side));
    }

    /** The size of a cup that stands on the board. */
    float cupSize() {
        return cups(frameTime);
    }

    /** What the dice and the cup of this side are made of. Those of the stranger come and go with them. */
    DiceTableRenderer.Make make(boolean opposite) {
        return strange(opposite ? 1-actor : actor) ? new DiceTableRenderer.Make(true, stranger.presence(frameTime)) : DiceTableRenderer.Make.SOLID;
    }

    @Override
    public Matrix4f cup(long now) {
        if (configuring || !stowing() && (!handsVisible() || game.phase == FarkleGame.Phase.OVER)) return null;
        if (gathering(now) != null) return gather.cup(gatherTime(now), remote(actor));
        float t = cycleTime(now);
        if (t < 0 && (gather != null || t < -CupCycle.PICKUP_MS/1000f)) return null;
        if (t >= CupThrow.DURATION) return null;
        return CupCycle.throwPose(t,gather != null,remote(actor));
    }

    // The result is generated only after the mouth has turned away.
    Matrix4f insideCup(int index, long now) {
        if (stowing()) {
            if (index >= gather.count || gatherTime(now) < gather.landing(index)) return null;
            return new Matrix4f().translate(CupLoad.rest(index,gather.count)).rotate(packed[actor][index].rotation());
        }
        if (load == null || now - throwStart >= CupLoad.HIDDEN_MS) return null;
        if (gather == null && packed[actor] != null && index >= packed[actor].length) return null;
        if (gather != null && (index >= gather.count || gatherTime(now) < gather.landing(index))) return null;
        Matrix4f pose = new Matrix4f().translate(load.position(index, (int)Math.max(0, now - throwStart)));
        if (gather == null) return pose.rotate(packed[actor] == null ? FACE_UP[index] : packed[actor][index].rotation());
        int die = gather.die(index);
        return pose.rotateY(gather.yaw(die, gatherTime(now), dice[die].yaw)).rotate(FACE_UP[game.dice[die]-1]);
    }

    static boolean showThrowProps(boolean showing, boolean human, FarkleGame.Phase phase, float t) {
        return showing && human && phase != FarkleGame.Phase.OVER && t >= 0 && t < CupThrow.DURATION;
    }

    boolean isVisible(int die, long now) {
        Die d = dice[die];
        if (gather != null && d.slot < 0) return gather.visible(die, gatherTime(now));
        return d.onTable && (now >= d.rollStart || throwStart >= 0
                && now >= throwStart + Math.round(CupThrow.REVEAL * 1000));
    }

    /** The hand has let this die go into the cup, whose walls keep its shadow in. */
    boolean inCup(int die, long now) {
        return gather != null && dice[die].slot < 0 && gather.released(die, gatherTime(now));
    }

    private float gatherProgress(Die d, long now) {
        return PouchMotion.ease((now - d.moveStart - takeMs()) / (float) carryMs(), 0, 1);
    }

    Vec3 position(int die, long now) {
        Die d = dice[die];
        if (gather != null && d.slot < 0) {
            Vector3f p = gather.position(die, gatherTime(now));
            if (d.nudge != null) p.fma(1 - PickingHands.smooth((now - d.nudgeStart) / (float) NUDGE_MS), d.nudge);
            return fromTable(p);
        }
        if (d.slot >= 0) {
            // Set aside: a short hop from where it lay to its place in the row.
            float t = gatherProgress(d, now);
            double rise = RowMove.height(t, d.over);
            d.shown = d.moveFrom.lerp(keptSlot(d.slot), t).add(0, rise, 0);
            if (d.recoil != null && now >= d.recoilStart) {
                Vector3f delta = tableRotation().transform(d.recoil.offset(now - d.recoilStart));
                d.shown = d.shown.add(delta.x, 0, delta.z);
            }
            d.lastFrame = now;
            return d.shown;
        }
        if (now < d.rollStart + d.duration) {
            Vector3f up = rotation(die, now).transformInverse(new Vector3f(0, 1, 0)).absolute();
            float contact = DieHull.extent(up.x, up.y, up.z);
            if (now < d.rollStart) {
                // Begin expanding only once the lifted rim clears the corners.
                long opening = throwStart + Math.round(CupThrow.REVEAL * 1000) + 36;
                float u = (now - opening) / (float)(d.rollStart - opening);
                Vec3 p = fromTable(CupThrow.SPILL).lerp(d.from, PickingHands.smooth(u));
                d.shown = new Vec3(p.x, center.y + contact, p.z);
            } else {
                d.shown = fromTable(d.track.position(now - d.rollStart).add(0, contact, 0));
            }
            d.lastFrame = now;
            return d.shown;
        }
        float drawn = (now - d.contactAt) / (float) d.slideTime;
        d.slide = Mth.lerp(PouchMotion.ease(drawn, 0, 1), d.slideFrom, d.slideTo);
        double lift = hovered == die && humanChoosing() ? 0.009 : 0;
        double height = d.lastFrame < d.rollStart + d.duration ? d.rest.y
                : Mth.lerp(1 - Math.exp(-(now - d.lastFrame) / 65.0), d.shown.y, d.rest.y + lift);
        Vector3f slide = tableRotation().transform(new Vector3f(0, 0, d.slide));
        d.shown = d.rest.add(slide.x, height - d.rest.y, slide.z);
        d.lastFrame = now;
        return d.shown;
    }

    Quaternionf rotation(int die, long now) {
        Die d = dice[die];
        float yaw = d.yaw;
        if (gather != null && d.slot < 0) yaw = gather.yaw(die, gatherTime(now), yaw);
        boolean rolling = now - d.rollStart < d.duration;
        if (d.slot >= 0) {
            // straighten up along the table edge while hopping
            float aligned = Math.round(d.yawFrom / Mth.HALF_PI) * Mth.HALF_PI;
            yaw = Mth.lerp(gatherProgress(d, now), d.yawFrom, aligned);
            rolling = false;
        }
        Quaternionf local = rolling ? d.track.rotation(now - d.rollStart) : new Quaternionf().rotationY(yaw);
        return tableRotation().mul(local).mul(FACE_UP[game.dice[die] - 1]);
    }

    // Dice set aside this turn line up along the current player's edge of the table, left of the cup.
    private Vec3 keptSlot(int slot) {
        // at most five are ever kept (six means hot dice)
        return fromTable(new Vector3f((slot - 2) * 0.17f - 0.25f, DIE / 2, (float) KEPT_ROW));
    }

    // Keep using the actual projection throughout the camera movement.
    boolean pickable(int die) {
        return leaning && dice[die].onTable && dice[die].slot < 0 && dice[die].screenR > 0;
    }

    int dieAt(double mouseX, double mouseY) {
        int best = -1;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < 6; i++) {
            double distance = Math.hypot(mouseX - dice[i].screenX, mouseY - dice[i].screenY);
            // A second click at the original position can undo the selection after a nudge.
            if (game.selected[i] && distance > dice[i].screenR) {
                distance = Math.hypot(mouseX - dice[i].restX, mouseY - dice[i].restY);
            }
            if (pickable(i) && distance <= dice[i].screenR && distance < bestDistance) {
                best = i;
                bestDistance = distance;
            }
        }
        return best;
    }
}
