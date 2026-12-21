package dev.farkle.client;

import com.mojang.blaze3d.platform.Window;
import dev.farkle.game.FarkleGame;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Random;

/** Client-side state of one table: the rules object plus what is needed to animate it and drive the bot. */
public final class FarkleSession {

    // Temporary switch for the mouse-following hand and cup in the overhead view.
    static final boolean SHOW_PICKING_PROPS = false;
    static final float DIE = 0.106f; // edge length in blocks
    // Inside the 28-unit board, each rail takes 1.5 model units.
    static final double FIELD_EDGE = (14 - 1.5) / 16.0;
    static final double KEPT_ROW = FIELD_EDGE - 0.07;
    private static final long ROLL_MS = 900;
    /** Picked dice hop to their row in this time when a new throw is asked for. */
    private static final long SET_ASIDE_MS = 500;
    // The view switches between seated and top-down through a short fade to black.
    private static final long FADE_OUT_MS = 150;
    private static final long FADE_IN_MS = 200;
    static final float TOP_HEIGHT = 1.5f;          // top-down camera above the table top
    private static final float HAND_HEIGHT = 0.36f; // the hand that follows the mouse hovers this high
    private static final float HAND_X = 0.95f;     // and roams |x| <= this, 0 <= z <= HAND_Z: the near half of the board
    private static final float HAND_Z = 0.95f;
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
        // Projected by the renderer each frame, used for mouse picking (GUI-scaled pixels).
        float screenX;
        float screenY;
        float screenR;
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
    private int clackIn;
    private boolean botPicked;
    private boolean showing;
    private long shownAt;
    private long hiddenAt = Long.MIN_VALUE / 2;
    private long throwStart = -1; // human cup throw (may lie in the future while dice are set aside)
    private boolean released;
    private boolean putDown;
    private boolean slammed;
    private long setAsideUntil;   // the top-down view stays until the picked dice reach their row
    private int nextSlot;
    private boolean topDown;      // false = seated view across the table, true = leaning over it
    private long fadeStart = Long.MIN_VALUE / 2;
    private Vector3f hand;        // the hand following the mouse, in table space
    private long handFrame;
    private long lastMotion;
    private float lastMouseX, lastMouseY;
    private long tapAt = Long.MIN_VALUE / 2;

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
        clackIn = 0;
        hand = null;
        topDown = false;
        fadeStart = Long.MIN_VALUE / 2;
        botPicked = false;
        clearTable();
    }

    // --- camera ---

    void show() {
        showing = true;
        shownAt = Util.getMillis();
        Vec3 toTable = Vec3.atLowerCornerOf(table).add(center).subtract(Minecraft.getInstance().player.position());
        forward = Vec3.atLowerCornerOf(Direction.getNearest(toTable.x, 0, toTable.z).getNormal());
        right = new Vec3(-forward.z, 0, forward.x);
    }

    void hide() {
        showing = false;
        hiddenAt = Util.getMillis();
        FarkleClient.KEYS.leaving(hiddenAt);
    }

    /** 0 = the player's own view, 1 = the table camera. Eases in on open and out on close. */
    private float openBlend(long now) {
        float t = showing ? (now - shownAt) / 600f : 1 - (now - hiddenAt) / (float) TableKeys.EXIT_MS;
        return ease(t);
    }

    /** Table camera blended with the vanilla one, or null when the table is not in use. */
    View view(Vec3 camPos, float camYaw, float camPitch) {
        long now = Util.getMillis();
        float open = openBlend(now);
        if (open <= 0) {
            return null;
        }
        updateViewMode(now);
        // Seated: behind the near edge, looking at the table. Top-down: high enough to frame the whole table.
        float lean = CupThrow.lean(throwTime(now));
        Vector3f seat = new Vector3f(CupThrow.SEAT).add(0.018f * lean, -0.024f * lean, -0.07f * lean);
        Vec3 pos = Vec3.atLowerCornerOf(table).add(topDown ? center.add(0, TOP_HEIGHT, 0) : fromTable(seat));
        float pitch = topDown ? 90 : CupThrow.SEAT_PITCH + 1.65f * lean;
        float yaw = (float) (Mth.atan2(-forward.x, forward.z) * Mth.RAD_TO_DEG);
        return new View(camPos.lerp(pos, open), camYaw + Mth.wrapDegrees(yaw - camYaw) * open, Mth.lerp(open, camPitch, pitch));
    }

    // Starts a fade when the wanted view differs; the camera switches while the screen is black.
    private void updateViewMode(long now) {
        boolean want = leanTarget(now);
        long f = now - fadeStart;
        if (want != topDown && f >= FADE_OUT_MS + FADE_IN_MS) {
            fadeStart = now;
            f = 0;
        }
        if (f >= FADE_OUT_MS && f < FADE_OUT_MS + FADE_IN_MS) {
            topDown = want;
        }
    }

    /** Leaning over the table (top-down camera) rather than seated. */
    boolean isTopDown() {
        return topDown;
    }

    /** Black overlay opacity for the view switch. */
    float fadeAlpha() {
        long f = Util.getMillis() - fadeStart;
        if (f < FADE_OUT_MS) {
            return f / (float) FADE_OUT_MS;
        }
        return f < FADE_OUT_MS + FADE_IN_MS ? 1 - (f - FADE_OUT_MS) / (float) FADE_IN_MS : 0;
    }

    /** A fixed field of view so the table is framed the same whatever the player's FOV setting. */
    double zoom(double fov) {
        return Mth.lerp(openBlend(Util.getMillis()), fov, 70);
    }

    // Lean over the table once the dice have settled and there is something to choose from;
    // stay there while picked dice are being set aside.
    private boolean leanTarget(long now) {
        if (now < setAsideUntil) {
            return topDown;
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
        if (clackIn > 0 && --clackIn == 0) {
            Minecraft.getInstance().level.playLocalSound(table, SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 0.7f, 1.6f, false);
        }
        if (throwStart >= 0) {
            float t = (now - throwStart) / 1000f;
            if (!slammed && t >= CupThrow.SLAM) {
                slammed = true; // the upturned cup knocks on the table
                Minecraft.getInstance().level.playLocalSound(table, SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 1.0f, 0.8f, false);
            }
            if (!released && t >= CupThrow.REVEAL) {
                released = true;
                roll(true);
            }
            if (!putDown && t >= CupThrow.SET_DOWN) {
                putDown = true;
                Minecraft.getInstance().level.playLocalSound(table, SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 0.45f, 1.15f, false);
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
            botPicked = true;
            wait = 22;
            return;
        }
        botPicked = false;
        if (game.botWantsToBank()) {
            game.bank();
            clearTable();
            wait = 25;
        } else {
            game.setAside(); // the bot's picks hop to its row, then the view goes back to the seat for its throw
            setAsideOnTable(now);
            wait = (int) ((SET_ASIDE_MS + FADE_OUT_MS + FADE_IN_MS) / 50) + 2;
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
        long delay = topDown ? FADE_OUT_MS + FADE_IN_MS : 0; // back to the seat first
        if (game.setAside()) {
            // Clear the table at once: picks hop to the row, the rest goes back into the cup.
            setAsideOnTable(now);
            delay += SET_ASIDE_MS;
        }
        throwStart = now + delay;
        released = false;
        slammed = false;
        putDown = false;
    }

    void humanBank() {
        if (canHumanBank()) {
            game.bank();
            clearTable();
            wait = 20;
        }
    }

    void humanToggle(int die) {
        if (humanCanAct()) {
            game.toggle(die);
            tapAt = Util.getMillis();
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
        setAsideUntil = now + SET_ASIDE_MS;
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
        if (!anyKept) {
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
        Vector3f[] spots = landingSpots(random, game.freeMask(), fromCup);
        Vec3 underCup = fromTable(new Vector3f(CupThrow.SPILL.x, DIE / 2 + 0.02f, CupThrow.SPILL.z));
        for (int i = 0; i < 6; i++) {
            if (game.kept[i]) {
                continue;
            }
            Die d = dice[i];
            long delay = fromCup ? random.nextInt(25) : random.nextInt(120);
            d.fromCup = fromCup;
            d.duration = fromCup ? 295 + random.nextInt(115) : (int) ROLL_MS;

            d.onTable = true;
            d.slot = -1;
            d.rest = fromTable(spots[i]);
            d.shown = d.from;
            d.from = fromCup ? underCup.lerp(d.rest, 0.69)
                    : center.add(forward.scale(1.15)).add(right.scale((random.nextDouble() - 0.5) * 0.15)).add(0, 0.45, 0);
            d.rollStart = (fromCup ? throwStart + Math.round(CupThrow.REVEAL * 1000) : now) + delay;
            d.yaw = random.nextFloat() * Mth.TWO_PI;
            d.axis = new Vector3f(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f).normalize();
            // tumbling out from under the cup is gentler than flying in
            d.spin = (fromCup ? 0.30f + random.nextFloat() * 0.54f : 4 + random.nextFloat() * 4) * Mth.PI;
        }
        clackIn = fromCup ? 2 : 6;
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

    // --- the hand that follows the mouse while picking dice (top-down view) ---

    boolean showsHand() {
        return SHOW_PICKING_PROPS && showing && topDown && fadeAlpha() == 0 && humanChoosing();
    }

    /** Hand position in table space: over the point under the mouse, dipping when a die is picked. */
    Vector3f handPos(long now) {
        Minecraft mc = Minecraft.getInstance();
        Window w = mc.getWindow();
        // The top-down camera looks straight down from TOP_HEIGHT with a 70 degree FOV; screen up is the far side (-z).
        float nx = (float) (mc.mouseHandler.xpos() / w.getScreenWidth() * 2 - 1);
        float ny = (float) (1 - mc.mouseHandler.ypos() / w.getScreenHeight() * 2);
        if (hand == null || now - handFrame > 250 || nx != lastMouseX || ny != lastMouseY) {
            lastMotion = now;
            lastMouseX = nx;
            lastMouseY = ny;
        }
        float dip = now - tapAt < 220 ? 0.08f * Mth.sin((now - tapAt) / 220f * Mth.PI) : 0;
        Vector3f target = handTarget(nx, ny, (float) w.getScreenWidth() / w.getScreenHeight(), dip);
        float retreat = idleRetreat(now - Math.max(lastMotion, tapAt));
        target.z = Mth.lerp(retreat, target.z, HAND_Z);
        if (hand == null || now - handFrame > 250) {
            hand = target;
        } else {
            hand.lerp(target, 1 - (float) Math.exp(-(now - handFrame) / 45.0)); // a slight lag, like a real hand
        }
        handFrame = now;
        if (Math.abs(hand.x - CupThrow.REST.x) < 0.22f) {
            hand.y = HAND_HEIGHT;
        }
        return new Vector3f(hand);
    }

    // Clear the player's view of the dice when the pointer rests.
    static float idleRetreat(long idleMs) {
        return ease((idleMs - 900) / 320f);
    }

    boolean handIsPointing() {
        return showsHand() && idleRetreat(Util.getMillis() - Math.max(lastMotion, tapAt)) == 0;
    }

    /**
     * Where the fist goes for the mouse at (nx, ny), screen units in [-1, 1]: over the point under the mouse,
     * stopped short of it back along the arm so the pointed die stays in sight.
     */
    static Vector3f handTarget(float nx, float ny, float aspect, float dip) {
        float half = (float) Math.tan(Math.toRadians(35)) * (TOP_HEIGHT - HAND_HEIGHT);
        // The hand keeps to the near half of the board (z >= 0), where the dice come out from under the cup.
        float x = Mth.clamp(nx * half * aspect, -HAND_X, HAND_X);
        float z = Mth.clamp(-ny * half + 0.17f, 0.17f, HAND_Z);
        // Keep the entire forearm above the standing cup, even when tapping nearby.
        float clearance = ease((Math.abs(x - CupThrow.REST.x) - 0.22f) / 0.12f);
        return new Vector3f(x, HAND_HEIGHT - dip * clearance, z);
    }

    /** The mouse is over the part of the board the hand follows it on; elsewhere the hand waits at the edge. */
    static boolean inHandArea(float nx, float ny, float aspect) {
        float half = (float) Math.tan(Math.toRadians(35)) * (TOP_HEIGHT - HAND_HEIGHT);
        float x = nx * half * aspect, z = -ny * half;
        return Math.abs(x) <= HAND_X && z >= 0 && z <= HAND_Z;
    }

    // --- drawing helpers for the renderer and the screen ---

    boolean showProps(long now) {
        return showThrowProps(showing, topDown, game.current == FarkleGame.HUMAN, game.phase, throwTime(now), putDown);
    }

    static boolean showThrowProps(boolean showing, boolean topDown, boolean human, FarkleGame.Phase phase, float t, boolean putDown) {
        return showing && human && phase != FarkleGame.Phase.OVER && (topDown ? SHOW_PICKING_PROPS : t >= 0 || (putDown && phase != FarkleGame.Phase.START));
    }

    boolean isVisible(int die) {
        return dice[die].onTable;
    }

    Vec3 position(int die, long now) {
        Die d = dice[die];
        if (d.slot >= 0) {
            // Set aside: a short hop from where it lay to its place in the row.
            float t = Mth.clamp((now - d.moveStart) / (float) SET_ASIDE_MS, 0, 1);
            d.shown = d.moveFrom.lerp(keptSlot(d.slot), ease(t)).add(0, 0.12 * Mth.sin(t * Mth.PI), 0);
            d.lastFrame = now;
            return d.shown;
        }
        float t = (now - d.rollStart) / (float) d.duration;
        if (t < 1) {
            t = Math.max(t, 0);
            double e = 1 - Math.pow(1 - t, 3);
            double y = d.rest.y + (d.from.y - d.rest.y) * (1 - t) * (1 - t) * Math.abs(Math.cos(1.5 * Math.PI * t));
            // The rotated corners touch the board at each impact. Three successively
            // shorter ballistic arcs lose height with every bounce.
            Vector3f up = rotation(die, now).transformInverse(new Vector3f(0, 1, 0)).absolute();
            float contact = DIE * (0.5f * (up.x + up.y + up.z)
                    - TableMeshes.CUT * up.get(up.minComponent()));
            if (d.fromCup) {
                double u = t < 0.48 ? t / 0.48 : t < 0.8 ? (t - 0.48) / 0.32 : (t - 0.8) / 0.2;
                double height = t < 0.48 ? 0.031 : t < 0.8 ? 0.011 : 0.003;
                y = center.y + contact + 4 * height * u * (1 - u);
            } else {
                y += contact - DIE / 2;
            }
            d.shown = new Vec3(Mth.lerp(e, d.from.x, d.rest.x), y, Mth.lerp(e, d.from.z, d.rest.z));
            d.lastFrame = now;
            return d.shown;
        }
        double lift = game.selected[die] ? 0.032 : hovered == die && humanChoosing() ? 0.014 : 0;
        Vec3 target = d.rest.add(0, lift, 0);
        d.shown = d.shown.lerp(target, 1 - Math.exp(-(now - d.lastFrame) / 80.0));
        d.lastFrame = now;
        return d.shown;
    }

    Quaternionf rotation(int die, long now) {
        Die d = dice[die];
        float yaw = d.yaw;
        boolean rolling = now - d.rollStart < d.duration;
        if (d.slot >= 0) {
            // straighten up along the table edge while hopping
            float aligned = Math.round(d.yawFrom / Mth.HALF_PI) * Mth.HALF_PI;
            yaw = Mth.lerp(ease(Mth.clamp((now - d.moveStart) / (float) SET_ASIDE_MS, 0, 1)), d.yawFrom, aligned);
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

    // Dice are picked (and highlighted) only in the top-down view, as in the reference.
    boolean pickable(int die) {
        return topDown && dice[die].onTable && dice[die].slot < 0 && dice[die].screenR > 0;
    }

    int dieAt(double mouseX, double mouseY) {
        int best = -1;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < 6; i++) {
            double distance = Math.hypot(mouseX - dice[i].screenX, mouseY - dice[i].screenY);
            if (pickable(i) && distance <= dice[i].screenR && distance < bestDistance) {
                best = i;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static float ease(float x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }
}
