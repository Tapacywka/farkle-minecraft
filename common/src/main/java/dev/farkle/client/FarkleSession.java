package dev.farkle.client;

import org.joml.Matrix4f;
import dev.farkle.game.FarkleGame;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Random;

/** Client-side state of one table: the rules object plus what is needed to animate it and drive the bot. */
public final class FarkleSession {

    static final float DIE = 0.106f; // edge length in blocks
    // Inside the 28-unit board, each rail takes 1.5 model units.
    static final double FIELD_EDGE = (14 - 1.5) / 16.0;
    static final double KEPT_ROW = FIELD_EDGE - 0.07;
    private static final long ROLL_MS = 900;
    static final float FIRST_BOUNCE = 0.48f;
    static final float SECOND_BOUNCE = 0.80f;
    /** Picked dice hop to their row in this time when a new throw is asked for. */
    private static final long SET_ASIDE_MS = 500;
    static final int LEAN_MS = 580;
    static final float PICK_PITCH = 70;
    static final Vector3f PICK_EYE = new Vector3f(0, 1.48f, 0.69f);
    /** Rotation that puts face n (index n-1) on top of a die model whose faces are +Y=1, +Z=2, +X=3, -X=4, -Z=5, -Y=6. */
    private static final Quaternionf[] FACE_UP = {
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
        float spin;
        Vector3f axis = new Vector3f(0, 1, 0);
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
    final Die[] dice = new Die[6];
    int hovered = -1;

    private final Random random = new Random();
    private final Vec3 center = new Vec3(1.0, 1.0, 1.0); // top centre of the 2x2 table, relative to its origin block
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
    private long withdrawAt = Long.MIN_VALUE / 2;

    FarkleSession(BlockPos table) {
        this.table = table;
        for (int i = 0; i < 6; i++) {
            dice[i] = new Die();
        }
        newGame();
    }

    void newGame() {
        game = new FarkleGame(random);
        wait = 15; // let the camera settle before the first throw
        throwStart = -1;
        setAsideUntil = 0;
        audio.clear();
        hands = new PickingHands();
        withdrawAt = leanStart = Long.MIN_VALUE / 2;
        leaning = false;
        leanFrom = 0;
        botPicked = false;
        clearTable();
    }

    // --- camera ---

    void show() {
        showing = true;
        frameTime = shownAt = Util.getMillis();
        Vec3 toTable = Vec3.atLowerCornerOf(table).add(center).subtract(Minecraft.getInstance().player.position());
        forward = Vec3.atLowerCornerOf(Direction.getNearest(toTable.x, 0, toTable.z).getNormal());
        right = new Vec3(-forward.z, 0, forward.x);
    }

    void hide() {
        audio.clear();
        showing = false;
        hiddenAt = Util.getMillis();
        FarkleClient.KEYS.leaving(hiddenAt);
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
        long now = Util.getMillis();
        if (throwStart >= 0) {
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
            game.botChoose(); // show the pick for a moment before acting on it
            for (int i = 0; i < dice.length; i++) {
                if (game.selected[i]) audio.touch(now + i * 19, dice[i].rest, false);
            }
            botPicked = true;
            wait = 22;
            return;
        }
        botPicked = false;
        if (game.botWantsToBank()) {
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
        return game.current == FarkleGame.HUMAN && throwStart < 0 && wait == 0;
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
        if (game.setAside()) {
            // Clear the table at once: picks hop to the row, the rest goes back into the cup.
            setAsideOnTable(now);
            delay += PickingHands.GATHER;
        }
        throwStart = now + delay;
        released = false;
        audio.throwCup(throwStart, Integer.bitCount(game.freeMask()), this::fromTable);
    }

    void humanBank() {
        if (canHumanBank()) {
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

    /** Turns table space (x right, +z towards the player) into the world. */
    Quaternionf tableRotation() {
        return new Quaternionf().rotationY(Mth.PI - (float) Mth.atan2(-forward.x, forward.z));
    }

    private void clearTable() {
        for (Die d : dice) {
            d.onTable = false;
            d.slot = -1;
        }
        nextSlot = 0;
    }

    // After game.setAside(): newly kept dice start their hop to the row, all others leave the table.
    private void setAsideOnTable(long now) {
        boolean human = game.current == FarkleGame.HUMAN;
        setAsideUntil = now + (human ? PickingHands.GATHER : SET_ASIDE_MS);
        int first = nextSlot;
        boolean anyKept = false;
        for (int i = 0; i < 6; i++) {
            Die d = dice[i];
            if (!game.kept[i]) {
                d.onTable = false; // back into the cup (all six of them on hot dice)
                d.slot = -1;
                continue;
            }
            anyKept = true;
            if (d.slot < 0) {
                d.slot = nextSlot++;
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
            audio.gather(now, center, 6);
            nextSlot = 0;
        }
    }

    /**
     * Rolls the free dice. From the cup they come out from under it as it is lifted and settle in a heap around
     * where it stood, as in the reference; the bot's dice come from its edge of the table.
     */
    private void roll(boolean fromCup) {
        game.roll();
        long now = Util.getMillis();
        int count = Integer.bitCount(game.freeMask());
        Vector3f[] spots = landingSpots(random, game.freeMask(), fromCup);
        if (!fromCup && count > 0) audio.tumble(now, (int) ROLL_MS, center, count);
        Vec3 underCup = fromTable(new Vector3f(CupThrow.SPILL.x, DIE / 2 + 0.02f, CupThrow.SPILL.z));
        for (int i = 0; i < 6; i++) {
            if (game.kept[i]) {
                continue;
            }
            Die d = dice[i];
            long delay = fromCup ? random.nextInt(35) : random.nextInt(120);
            d.fromCup = fromCup;
            d.duration = fromCup ? 235 + random.nextInt(195) : (int) ROLL_MS;

            d.onTable = true;
            d.slot = -1;
            d.rest = fromTable(spots[i]);
            d.from = fromCup ? underCup.lerp(d.rest, 0.64)
                    : center.add(forward.scale(1.15)).add(right.scale((random.nextDouble() - 0.5) * 0.15)).add(0, 0.45, 0);
            d.shown = d.from;
            d.slide = d.slideFrom = d.slideTo = 0;
            d.contactAt = 0;
            d.rollStart = (fromCup ? throwStart + Math.round(CupThrow.SPILL_START * 1000) : now) + delay;
            audio.land(d.rollStart, d.duration, d.from, d.rest, fromCup, count);
            d.yaw = random.nextFloat() * Mth.TWO_PI;
            d.axis = new Vector3f(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f).normalize();
            // tumbling out from under the cup is gentler than flying in
            d.spin = (fromCup ? 0.30f + random.nextFloat() * 0.54f : 4 + random.nextFloat() * 4) * Mth.PI;
        }
        wait = game.phase == FarkleGame.Phase.FARKLE ? (fromCup ? 35 : 60) : (fromCup ? 7 : 30);
    }

    // Plan the entire roll before moving any die. All positions are in table coordinates.
    static Vector3f[] landingSpots(Random random, int freeMask, boolean fromCup) {
        Vector3f[] spots = new Vector3f[6];
        for (int i = 0; i < spots.length; i++) {
            if ((freeMask & (1 << i)) == 0) {
                continue;
            }
            for (int attempt = 0; attempt < 80; attempt++) {
                Vector3f spot;
                if (fromCup) {
                    double a = random.nextDouble() * Mth.TWO_PI;
                    double r = Math.sqrt(random.nextDouble()) * 0.235;
                    spot = new Vector3f(CupThrow.SPILL.x + (float) (Math.sin(a) * r), DIE / 2,
                            CupThrow.SPILL.z + (float) (Math.cos(a) * r));
                    if (spot.z < DIE / 2 || spot.z > KEPT_ROW - 1.3 * DIE) {
                        continue;
                    }
                } else {
                    spot = new Vector3f((random.nextFloat() - 0.5f) * 1.3f, DIE / 2, random.nextFloat() - 0.5f);
                }
                boolean clear = spot.distance(CupThrow.REST) >= 0.3f;
                for (int j = 0; j < i; j++) {
                    if (spots[j] != null && spots[j].distance(spot) < DIE * 1.5f) {
                        clear = false;
                        break;
                    }
                }
                if (clear) {
                    spots[i] = spot;
                    break;
                }
            }
            if (spots[i] == null) {
                // A crowded random layout can leave no space. Place one die inside a loose pentagon.
                double angle = random.nextDouble() * Mth.TWO_PI;
                for (int j = 0; j < spots.length; j++) {
                    if ((freeMask & (1 << j)) != 0) {
                        double a = angle + j * Mth.TWO_PI / 5 + random.nextDouble() * 0.08;
                        float r = j == 5 ? 0.006f : 0.170f + random.nextFloat() * 0.025f;
                        spots[j] = new Vector3f((float) Math.cos(a) * r, DIE / 2, (float) Math.sin(a) * r);
                        if (fromCup) {
                            spots[j].add(CupThrow.SPILL.x, 0, CupThrow.SPILL.z);
                        }
                    }
                }
                break;
            }
        }
        return spots;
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
        float presence = PickingHands.smooth((leanAmount(now) - 0.28f) / 0.72f);
        if (game.current != FarkleGame.HUMAN || (game.phase != FarkleGame.Phase.CHOOSING && throwStart < 0)) {
            presence *= 1 - PickingHands.smooth((now - withdrawAt) / 310f);
        }
        if (presence <= 0) return null;
        Vector3f hover = hovered >= 0 && humanChoosing() && pickable(hovered) ? local(dice[hovered].shown) : null;
        return hands.pose(left, hover, presence, now);
    }

    boolean showProps(long now) {
        return showThrowProps(showing, game.current == FarkleGame.HUMAN, game.phase, throwTime(now));
    }

    static boolean showThrowProps(boolean showing, boolean human, FarkleGame.Phase phase, float t) {
        return showing && human && phase != FarkleGame.Phase.OVER && t >= 0 && t < CupThrow.DURATION;
    }

    boolean isVisible(int die, long now) {
        Die d = dice[die];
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
        if (d.slot >= 0) {
            // Set aside: a short hop from where it lay to its place in the row.
            float t = gatherProgress(d, now);
            double rise = game.current == FarkleGame.HUMAN ? 0.052 : 0.12;
            d.shown = d.moveFrom.lerp(keptSlot(d.slot), t).add(0, rise * Mth.sin(t * Mth.PI), 0);
            d.lastFrame = now;
            return d.shown;
        }
        float t = (now - d.rollStart) / (float) d.duration;
        if (t < 1) {
            t = Math.max(t, 0);
            double e = rollProgress(t);
            double y = d.rest.y + (d.from.y - d.rest.y) * (1 - t) * (1 - t) * Math.abs(Math.cos(1.5 * Math.PI * t));
            // The rotated corners touch the board at each impact. Three successively
            // shorter ballistic arcs lose height with every bounce.
            Vector3f up = rotation(die, now).transformInverse(new Vector3f(0, 1, 0)).absolute();
            float contact = DIE * (0.5f * (up.x + up.y + up.z)
                    - TableMeshes.CUT * up.get(up.minComponent()));
            if (d.fromCup) {
                if (now < d.rollStart) {
                    // Fan out from inside the rising rim before the first hop.
                    long reveal = throwStart + Math.round(CupThrow.REVEAL * 1000);
                    // Keep the corners inside the narrow mouth until the rim
                    // is above the die's centre, then let the pile expand.
                    long opening = reveal + 36;
                    float u = (now - opening) / (float)(d.rollStart - opening);
                    Vec3 origin = fromTable(CupThrow.SPILL);
                    Vec3 p = origin.lerp(d.from, PickingHands.smooth(u));
                    d.lastFrame = now;
                    return d.shown = new Vec3(p.x, center.y + contact, p.z);
                }
                double u = t < FIRST_BOUNCE ? t / FIRST_BOUNCE : t < SECOND_BOUNCE
                        ? (t - FIRST_BOUNCE) / (SECOND_BOUNCE - FIRST_BOUNCE)
                        : (t - SECOND_BOUNCE) / (1 - SECOND_BOUNCE);
                double height = t < FIRST_BOUNCE ? 0.031 : t < SECOND_BOUNCE ? 0.011 : 0.003;
                y = center.y + contact + 4 * height * u * (1 - u);
            } else {
                y += contact - DIE / 2;
            }
            d.shown = new Vec3(Mth.lerp(e, d.from.x, d.rest.x), y, Mth.lerp(e, d.from.z, d.rest.z));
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

    static double rollProgress(float t) {
        return 1 - Math.pow(1 - t, 3);
    }

    Quaternionf rotation(int die, long now) {
        Die d = dice[die];
        float yaw = d.yaw;
        boolean rolling = now - d.rollStart < d.duration;
        if (d.slot >= 0) {
            // straighten up along the table edge while hopping
            float aligned = Math.round(d.yawFrom / Mth.HALF_PI) * Mth.HALF_PI;
            yaw = Mth.lerp(gatherProgress(d, now), d.yawFrom, aligned);
            rolling = false;
        }
        Quaternionf q = new Quaternionf().rotationY(yaw);
        if (rolling) {
            float t = Mth.clamp((now - d.rollStart) / (float) d.duration, 0, 1);
            q.rotateAxis(d.spin * (1 - t) * (1 - t), d.axis);
        }
        return q.mul(FACE_UP[game.dice[die] - 1]);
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
