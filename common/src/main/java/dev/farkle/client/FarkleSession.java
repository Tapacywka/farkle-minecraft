package dev.farkle.client;

import org.joml.Matrix4f;
import dev.farkle.game.DieKind;
import dev.farkle.game.FarkleGame;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.MatchState;
import dev.farkle.game.TurnStep;
import dev.farkle.table.TableNet;
import dev.farkle.table.TableNet.Request;
import dev.farkle.table.TableNet.Rival;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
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
public final class FarkleSession {

    static final float DIE = 0.106f; // edge length in blocks
    // Inside the 28-unit board, each rail takes 1.5 model units.
    static final double FIELD_EDGE = (14 - 1.5) / 16.0;
    static final double KEPT_ROW = FIELD_EDGE - 0.07;
    /** Picked dice hop to their row in this time when a new throw is asked for. */
    private static final long SET_ASIDE_MS = 500;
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
        Vec3 from = Vec3.ZERO;  // where it leaves the cup or the bot's hand
        Vec3 shown = Vec3.ZERO; // drawn position, eased towards its target
        long rollStart = Long.MIN_VALUE / 2;
        long lastFrame;
        int duration;
        boolean fromCup;
        float yaw;
        DiceMotion.Track track;
        DiceMotion.Recoil recoil;
        long recoilStart;
        // Set aside: a fixed place in its player's row, reached with a short hop.
        int slot = -1;
        long moveStart;
        Vec3 moveFrom = Vec3.ZERO;
        float yawFrom;
        float slide, slideFrom, slideTo;
        long contactAt;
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

    void beginKit(MatchSettings settings, PouchSelection draft) {
        selection = null;
        rival = null;
        reset(new FarkleGame(new Random(), settings, draft.kit()));
        TableNet.toServer.accept(Request.start(table, settings, draft.kit(), false));
        long now = Util.getMillis();
        leaning = true;
        leanStart = now - LEAN_MS;
        leanFrom = 1;
        Vector3f[] sources = new Vector3f[6];
        for (int i = 0; i < 6; i++) {
            sources[i] = PouchSelection.row(i);
            game.dice[i] = draft.face(i);
            dice[i].duration = 0;
            dice[i].rollStart = now;
            dice[i].yaw = 0;
            dice[i].rest = fromTable(sources[i]);
        }
        gather = new DiceGather(now, sources);
        setAsideUntil = now + gather.withdraw;
        throwStart = now + gather.duration;
        released = confirmed = false;
        load = new CupLoad(6, true);
        audio.gather(now + gather.contact(gather.first()), fromTable(sources[gather.first()]), 6);
        audio.load(gather, this::fromTable);
        confirmThrow(now);
    }
    final Die[] dice = new Die[6];
    int hovered = -1;

    /** Received from the server but not shown yet. */
    private final Queue<TurnStep> steps = new ArrayDeque<>();
    private int move;
    /** The other person at the table; null against the bot. */
    Rival rival;
    private boolean confirmed; // the result of the coming throw has arrived
    private final Vec3 center;                           // middle of the playing field, relative to the origin block
    private Vec3 forward = new Vec3(0, 0, 1);            // from the player's side towards the far edge
    private Vec3 right = new Vec3(-1, 0, 0);
    private int wait;
    final TableAudio audio = new TableAudio();
    private boolean botPicked;
    private boolean showing;
    // Sample once when Minecraft sets up the camera. The board and its audio
    // must use the same pose even when drawing the world takes a long frame.
    private long frameTime;
    private long shownAt;
    private long hiddenAt = Long.MIN_VALUE / 2;
    private long throwStart = -1; // human cup throw (may lie in the future while dice are set aside)
    private boolean released;
    private long setAsideUntil;   // stay leaned in until the picked dice reach their row
    private int nextSlot;
    private boolean leaning;
    private long leanStart = Long.MIN_VALUE / 2;
    private float leanFrom;
    private PickingHands hands;
    private DiceGather gather;
    private CupLoad load;
    private long withdrawAt = Long.MIN_VALUE / 2;

    FarkleSession(BlockPos table, double surface) {
        this.table = table;
        center = new Vec3(1, surface, 1);
        for (int i = 0; i < 6; i++) {
            dice[i] = new Die();
        }
        game = new FarkleGame(new Random());
        hands = new PickingHands();
    }

    void newGame(MatchSettings settings) {
        rival = null;
        reset(new FarkleGame(new Random(), settings));
        TableNet.toServer.accept(Request.start(table, settings, java.util.List.of(), false));
    }

    /** Offers a match to whoever sits down opposite, or accepts such an offer. The server's answer moves things on. */
    void playPerson(MatchSettings settings, java.util.List<DieKind> kit) {
        selection = null;
        TableNet.toServer.accept(Request.start(table, settings, kit, true));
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

    boolean invited() {
        return hasNotice() && rival.phase() == Rival.Phase.INVITED;
    }

    /** The opponent is a person, who does not wait while the help is read. */
    boolean playsPerson() {
        return !configuring && rival != null;
    }

    private void reset(FarkleGame next) {
        game = next;
        configuring = false;
        wait = 15; // let the camera settle before the first throw
        throwStart = -1;
        setAsideUntil = 0;
        audio.clear();
        hands = new PickingHands();
        withdrawAt = leanStart = Long.MIN_VALUE / 2;
        leaning = false;
        leanFrom = 0;
        botPicked = false;
        steps.clear();
        move = 0;
        clearTable();
    }

    // --- server ---

    void receive(TableNet.Steps update) {
        if (configuring || update.move() != move + 1) return; // answers a match that was given up
        move = update.move();
        steps.addAll(update.steps());
    }

    /** Sitting down again keeps the table as it was left, unless the server knows better. */
    void open(TableNet.State update) {
        MatchState state = update.match().orElse(null);
        boolean keep = !configuring && (state == null
                ? update.rival().isEmpty() && (game.phase == FarkleGame.Phase.OVER || !steps.isEmpty())
                : state.move() == move && state.duel() == playsPerson());
        if (!keep) restore(update);
    }

    /** Shows the server's state at once, without animating how it came about. */
    void restore(TableNet.State update) {
        MatchState state = update.match().orElse(null);
        Rival other = update.rival().orElse(null);
        if (other != null && other.phase() == Rival.Phase.GONE) {
            if (!playsPerson()) return;
            rival = other;
            steps.clear();
            game.end(FarkleGame.HUMAN);
            throwStart = -1;
            wait = 0;
            clearTable();
            return;
        }
        rival = other;
        if (rival != null) sit();
        selection = null;
        reset(state == null ? new FarkleGame(new Random(), game.settings) : FarkleGame.resume(new Random(), state));
        configuring = state == null;
        if (state == null) return;
        move = state.move();
        if (move == 0) return; // the opening throw follows
        for (int i = 0; i < 6; i++) {
            if (!game.kept[i]) continue;
            Die d = dice[i];
            d.onTable = true;
            d.slot = nextSlot++;
            d.recoil = null;
            d.moveStart = Long.MIN_VALUE / 2;
            d.moveFrom = d.shown = keptSlot(d.slot);
            d.yawFrom = d.yaw = 0;
        }
        scatter(state.seed(), game.current == FarkleGame.HUMAN, Util.getMillis() - 60_000);
    }

    private boolean throwArrived() {
        return !steps.isEmpty() && steps.peek().isThrow();
    }

    // Cup and hands wait in place until the server has answered.
    private void confirmThrow(long now) {
        if (throwArrived()) {
            confirmed = true;
            audio.throwCup(throwStart, Integer.bitCount(game.freeMask()), this::fromTable);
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
            forward = Vec3.atLowerCornerOf(Direction.from2DDataValue(rival.facing()).getNormal());
            right = new Vec3(-forward.z, 0, forward.x);
            return;
        }
        if (rival != null) return;
        Vec3 toTable = Vec3.atLowerCornerOf(table).add(center).subtract(Minecraft.getInstance().player.position());
        forward = Vec3.atLowerCornerOf(Direction.getNearest(toTable.x, 0, toTable.z).getNormal());
        right = new Vec3(-forward.z, 0, forward.x);
    }

    void hide() {
        selection = null;
        audio.clear();
        showing = false;
        hiddenAt = Util.getMillis();
        FarkleClient.KEYS.leaving(hiddenAt);
        if (Minecraft.getInstance().getConnection() != null) { // the screen also closes when the connection is lost
            TableNet.toServer.accept(Request.of(table, Request.Kind.LEAVE, move, 0));
        }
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
        float amount = leanAmount(now);
        boolean target = leanTarget(now);
        if (target != leaning) {
            leanFrom = amount;
            leanStart = now;
            leaning = target;
        }
        // Move the eye and change the pitch together, keeping the dice in view.
        float lean = CupThrow.lean(throwTime(now));
        Vector3f seat = new Vector3f(CupThrow.SEAT).add(0.018f * lean, -0.024f * lean, -0.07f * lean);
        Vec3 pos = Vec3.atLowerCornerOf(table).add(fromTable(seat.lerp(PICK_EYE, amount)));
        float pitch = Mth.lerp(amount, CupThrow.SEAT_PITCH + 1.65f * lean, PICK_PITCH);
        float yaw = (float) (Mth.atan2(-forward.x, forward.z) * Mth.RAD_TO_DEG);
        return new View(camPos.lerp(pos, open), camYaw + Mth.wrapDegrees(yaw - camYaw) * open, Mth.lerp(open, camPitch, pitch));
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
        if (selection != null) return true;
        if (now < setAsideUntil) {
            return leaning;
        }
        boolean choosing = game.phase == FarkleGame.Phase.CHOOSING || game.phase == FarkleGame.Phase.FARKLE;
        if (!choosing || throwStart >= 0) {
            return false;
        }
        for (Die d : dice) {
            if (d.onTable && d.slot < 0 && now - d.rollStart < d.duration + 150) {
                return false;
            }
        }
        return true;
    }

    // --- turn flow, called 20 times a second by the screen ---

    void tick() {
        if (configuring) return;
        long now = Util.getMillis();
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
                roll(true);
            }
            // Let the player see the uncovered dice before the overhead cut.
            if (t >= CupThrow.DURATION + 0.75f) {
                throwStart = -1;
            }
            return;
        }
        if (wait > 0) {
            wait--;
            return;
        }
        switch (game.phase) {
            case FARKLE -> {
                game.pass();
                clearTable();
                botPicked = false;
                wait = 15;
            }
            case START -> {
                // As in the reference there is no roll button: every turn opens with a throw.
                if (!throwArrived()) return;
                if (game.current == FarkleGame.BOT) {
                    roll(false);
                } else {
                    humanRoll();
                }
            }
            case CHOOSING -> {
                if (game.current == FarkleGame.BOT) {
                    botStep(now);
                }
            }
            default -> {
            }
        }
    }

    private void botStep(long now) {
        if (!botPicked) {
            if (steps.isEmpty()) return;
            game.select(steps.peek().mask()); // show the pick for a moment before acting on it
            for (int i = 0; i < dice.length; i++) {
                if (game.selected[i]) audio.touch(now + i * 19, dice[i].rest, false);
            }
            botPicked = true;
            wait = 22;
            return;
        }
        botPicked = false;
        if (steps.remove().bank()) {
            audio.gather(now, center.add(forward.scale(0.52)), 3);
            game.bank();
            clearTable();
            wait = 25;
        } else {
            game.setAside(); // the bot's picks hop to its row, then the view goes back to the seat for its throw
            setAsideOnTable(now);
            wait = (int) ((SET_ASIDE_MS + LEAN_MS) / 50) + 2;
        }
    }

    private boolean humanCanAct() {
        return !configuring && game.current == FarkleGame.HUMAN && throwStart < 0 && wait == 0;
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

    void giveUp() {
        if (move == 0) return; // the server has not begun this match yet
        TableNet.toServer.accept(Request.of(table, Request.Kind.GIVE_UP, move, 0));
        steps.clear();
        game.giveUp();
        throwStart = -1;
        wait = 0;
        clearTable();
    }

    /** A throw is being prepared or played: the status line stays quiet. */
    boolean isThrowing() {
        return throwStart >= 0;
    }

    void humanRoll() {
        if (!canHumanRoll()) {
            return;
        }
        long now = Util.getMillis();
        long delay = leaning ? LEAN_MS : 0; // back to the seat first
        int mask = game.selectedMask();
        if (game.setAside()) {
            TableNet.toServer.accept(Request.of(table, Request.Kind.ROLL, move, mask));
            setAsideOnTable(now);
            delay = gather.start + gather.duration - now;
        }
        throwStart = now + delay;
        released = confirmed = false;
        load = new CupLoad(Integer.bitCount(game.freeMask()), gather != null);
        confirmThrow(now);
    }

    void humanBank() {
        if (canHumanBank()) {
            TableNet.toServer.accept(Request.of(table, Request.Kind.BANK, move, game.selectedMask()));
            withdrawAt = Util.getMillis();
            audio.gather(withdrawAt, center.subtract(forward.scale(0.45)), 3);
            game.bank();
            clearTable();
            wait = 20;
        }
    }

    void humanToggle(int die) {
        if (humanChoosing() && pickable(die)) {
            long now = Util.getMillis();
            Die d = dice[die];
            game.toggle(die);
            d.slideFrom = d.slide;
            d.slideTo = game.selected[die] ? slideLimit(die) : 0;
            d.contactAt = now + PickingHands.CONTACT;
            audio.touch(d.contactAt, d.shown, game.selected[die]);
            hands.touch(local(d.shown), d.slideTo - d.slide, now);
        }
    }

    /** Seconds into the player's cup throw, or -1 when no throw is under way (the cup then stands in its corner). */
    float throwTime(long now) {
        return throwStart < 0 || now < throwStart ? -1 : (now - throwStart) / 1000f;
    }

    /** A point in CupThrow's table space, relative to the origin block. */
    Vec3 fromTable(Vector3f p) {
        Vector3f w = tableRotation().transform(new Vector3f(p));
        return center.add(w.x, w.y, w.z);
    }

    float surface() {
        return (float) center.y;
    }

    /** Turns table space (x right, +z towards the player) into the world. */
    Quaternionf tableRotation() {
        return new Quaternionf().rotationY(Mth.PI - (float) Mth.atan2(-forward.x, forward.z));
    }

    private void clearTable() {
        gather = null;
        load = null;
        for (Die d : dice) {
            d.onTable = false;
            d.slot = -1;
        }
        nextSlot = 0;
    }

    // The row settles before the hand collects the remaining dice.
    private void setAsideOnTable(long now) {
        boolean human = game.current == FarkleGame.HUMAN;
        Vector3f[] sources = new Vector3f[dice.length];
        setAsideUntil = now + (human ? PickingHands.GATHER : SET_ASIDE_MS);
        int first = nextSlot;
        boolean anyKept = false;
        for (int i = 0; i < 6; i++) {
            Die d = dice[i];
            if (!game.kept[i]) {
                if (human) {
                    sources[i] = local(d.shown);
                    if (d.slot >= 0) d.yaw = Math.round(d.yawFrom / Mth.HALF_PI) * Mth.HALF_PI;
                }
                d.onTable = human;
                d.slot = -1;
                continue;
            }
            anyKept = true;
            if (d.slot < 0) {
                d.slot = nextSlot++;
                d.recoil = null;
                d.moveStart = now;
                d.moveFrom = d.shown;
                d.yawFrom = d.yaw;
            }
        }
        if (human && nextSlot > first) {
            // Order the new row left to right so the two wrists don't cross.
            Die[] batch = java.util.Arrays.stream(dice).filter(d -> d.slot >= first)
                    .sorted(java.util.Comparator.comparingDouble(d -> local(d.moveFrom).x)).toArray(Die[]::new);
            for (int i = 0; i < batch.length; i++) batch[i].slot = first + i;
            for (int i = 0; i < batch.length; i++) {
                if (i != 0 && i != batch.length - 1) continue;
                Die d = batch[i];
                Vector3f from = local(d.moveFrom);
                hands.gather(from, local(keptSlot(d.slot)), batch.length == 1 ? from.x < 0 : i == 0, now);
            }
        }
        int count = nextSlot - first;
        long landing = now + (human ? PickingHands.GATHER - 160 : SET_ASIDE_MS);
        if (count > 0) {
            audio.gather(now + (human ? PickingHands.CONTACT : 0), keptSlot(first), count);
            for (Die d : dice) {
                if (d.slot < first) continue;
                int stagger = (d.slot - first) * 14;
                d.moveStart += stagger;
                audio.placed(landing + stagger, keptSlot(d.slot), count);
            }
        }
        if (!anyKept) {
            if (!human) audio.gather(now, center, 6);
            nextSlot = 0;
        }
        if (human) {
            gather = new DiceGather(now + (anyKept ? PickingHands.GATHER : 450), sources);
            setAsideUntil = gather.start + gather.withdraw;
            int free = Integer.bitCount(game.freeMask());
            audio.gather(gather.start + gather.contact(gather.first()), fromTable(sources[gather.first()]), free);
            audio.load(gather, this::fromTable);
        }
    }

    /**
     * Rolls the free dice. From the cup they come out from under it as it is lifted and settle in a heap around
     * where it stood, as in the reference; the bot's dice come from its edge of the table.
     */
    private void roll(boolean fromCup) {
        gather = null;
        load = null;
        TurnStep step = steps.remove();
        game.roll(step.faces());
        long now = Util.getMillis();
        long start = fromCup ? throwStart + Math.round(CupThrow.SPILL_START * 1000) : now;
        DiceMotion motion = scatter(step.seed(), fromCup, start);
        audio.impacts(start, motion, Integer.bitCount(game.freeMask()), this::fromTable);
        wait = game.phase == FarkleGame.Phase.FARKLE ? (fromCup ? 35 : 60) : (fromCup ? 7 : 30);
    }

    /** Lays out the free dice with the tumble of this seed, beginning at the given time. */
    private DiceMotion scatter(long seed, boolean fromCup, long start) {
        int mask = game.freeMask();
        var obstacles = new java.util.ArrayList<Vector3f>();
        for (Die d : dice) if (d.slot >= 0) obstacles.add(local(keptSlot(d.slot)));
        DiceMotion motion = new DiceMotion(new Random(seed), mask, fromCup, obstacles);
        int held = 0;
        for (Die d : dice) if (d.slot >= 0) {
            d.recoil = motion.row[held++];
            d.recoilStart = start;
        }
        for (int i = 0; i < dice.length; i++) {
            if (motion.tracks[i] == null) continue;
            Die d = dice[i];
            d.track = motion.tracks[i];
            d.recoil = null;
            d.fromCup = fromCup;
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
        return Math.max(0, shift);
    }

    Matrix4f pickingArm(boolean left, long now) {
        if (!showing || throwTime(now) >= 0) return null;
        if (gather != null && gather.active(gatherTime(now))) return gather.arm(left, gatherTime(now));
        float presence = PickingHands.smooth((leanAmount(now) - 0.28f) / 0.72f);
        if (game.current != FarkleGame.HUMAN || (game.phase != FarkleGame.Phase.CHOOSING && throwStart < 0)) {
            presence *= 1 - PickingHands.smooth((now - withdrawAt) / 310f);
        }
        if (presence <= 0) return null;
        Vector3f hover = hovered >= 0 && humanChoosing() && pickable(hovered) ? local(dice[hovered].shown) : null;
        return hands.pose(left, hover, presence, now);
    }

    Matrix4f cup(long now) {
        if (showing && gather != null && gather.active(gatherTime(now))) return gather.cup(gatherTime(now));
        float t = throwTime(now);
        if (!showThrowProps(showing, game.current == FarkleGame.HUMAN, game.phase, t)) return null;
        return gather == null ? CupThrow.cup(t) : CupThrow.reloaded(t);
    }

    // The result is generated only after the mouth has turned away.
    Matrix4f insideCup(int index, long now) {
        if (load == null || now - throwStart >= CupLoad.HIDDEN_MS) return null;
        if (gather != null && (index >= gather.count || gatherTime(now) < gather.landing(index))) return null;
        Matrix4f pose = new Matrix4f().translate(load.position(index, (int)Math.max(0, now - throwStart)));
        if (gather == null) return pose.rotate(FACE_UP[index]);
        int die = gather.die(index);
        return pose.rotateY(gather.yaw(die, gatherTime(now), dice[die].yaw)).rotate(FACE_UP[game.dice[die]-1]);
    }

    static boolean showThrowProps(boolean showing, boolean human, FarkleGame.Phase phase, float t) {
        return showing && human && phase != FarkleGame.Phase.OVER && t >= 0 && t < CupThrow.DURATION;
    }

    boolean isVisible(int die, long now) {
        Die d = dice[die];
        if (gather != null && d.slot < 0) return gather.visible(die, gatherTime(now));
        return d.onTable && (now >= d.rollStart || d.fromCup && throwStart >= 0
                && now >= throwStart + Math.round(CupThrow.REVEAL * 1000));
    }

    private float gatherProgress(Die d, long now) {
        if (game.current == FarkleGame.HUMAN) {
            return PickingHands.smooth((now - d.moveStart - PickingHands.CONTACT)
                    / (float)(PickingHands.GATHER - 160 - PickingHands.CONTACT));
        }
        return PickingHands.smooth((now - d.moveStart) / (float)SET_ASIDE_MS);
    }

    Vec3 position(int die, long now) {
        Die d = dice[die];
        if (gather != null && d.slot < 0) return fromTable(gather.position(die, gatherTime(now)));
        if (d.slot >= 0) {
            // Set aside: a short hop from where it lay to its place in the row.
            float t = gatherProgress(d, now);
            double rise = game.current == FarkleGame.HUMAN ? 0.052 : 0.12;
            d.shown = d.moveFrom.lerp(keptSlot(d.slot), t).add(0, rise * Mth.sin(t * Mth.PI), 0);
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
        float slideTime = PickingHands.smooth((now - d.contactAt) / (float)PickingHands.SLIDE);
        d.slide = Mth.lerp(slideTime, d.slideFrom, d.slideTo);
        double lift = game.current == FarkleGame.BOT && game.selected[die] ? 0.032
                : hovered == die && humanChoosing() ? 0.009 : 0;
        double height = d.lastFrame < d.rollStart + d.duration ? d.rest.y
                : Mth.lerp(1 - Math.exp(-(now - d.lastFrame) / 65.0), d.shown.y, d.rest.y + lift);
        d.shown = d.rest.subtract(forward.scale(d.slide)).add(0, height - d.rest.y, 0);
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
        int side = game.current == FarkleGame.HUMAN ? -1 : 1;
        // at most five are ever kept (six means hot dice)
        return center.add(forward.scale(side * KEPT_ROW)).add(right.scale((slot - 2) * 0.17 - 0.25)).add(0, DIE / 2, 0);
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
