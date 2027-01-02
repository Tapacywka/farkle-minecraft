package dev.farkle.table;

import dev.farkle.block.DiceTableBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Somebody of this world who has been asked to a table: walks up to it, sits there and has no other wishes until the
 * table lets them go or something happens to them. Nothing of this is saved with them.
 */
public final class Guest {
    /** What each of them was asked for last. Only the server's thread comes here. The tables keep their guests. */
    private static final Map<Mob, WeakReference<Guest>> BUSY = new WeakHashMap<>();
    /** Until when those who have left a table are still getting up, in the time of the world, and how many ticks that takes. */
    private static final Map<Mob, Long> RISING = new WeakHashMap<>();
    private static final int RISE = 55;
    /** How far from the middle of the table they stand. */
    private static final double STAND = 1.45;
    /** How far beside a stool, and beside a bench of two blocks or four. */
    private static final double[] BESIDE = {.6, 1.35, 2.35};
    private static final int PATIENCE = 20 * 20;
    /** Blocks a tick, about the pace of somebody who is not in a hurry. */
    private static final double PACE = .27;

    private final Mob mob;
    private final UUID host;
    private final BlockPos table;
    private final Vec3 middle, place;
    private final int facing;
    private boolean sits, gone;
    /** What their own legs do with doors. */
    private final boolean opens, passes;
    private int walked;
    private @Nullable BlockPos door;

    /** @param facing where they will look from their seat, a horizontal direction index */
    public Guest(Mob mob, UUID host, BlockPos table, int facing) {
        this.mob = mob;
        this.host = host;
        this.table = table;
        this.facing = facing;
        middle = Vec3.atLowerCornerOf(table).add(1, 0, 1);
        Direction back = Direction.from2DDataValue(facing).getOpposite();
        place = beside(floor(middle.add(back.getStepX() * STAND, 0, back.getStepZ() * STAND)));
        BUSY.put(mob, new WeakReference<>(this));
        RISING.remove(mob);
        mob.getNavigation().stop();
        NodeEvaluator legs = mob.getNavigation().getNodeEvaluator();
        opens = legs.canOpenDoors();
        passes = legs.canPassDoors();
        legs.setCanOpenDoors(true);
        legs.setCanPassDoors(true);
    }

    // The floor below this place, up to two blocks lower.
    private Vec3 floor(Vec3 at) {
        BlockPos pos = BlockPos.containing(at);
        for (int i = 0; i < 2 && mob.level().getBlockState(pos.below()).getCollisionShape(mob.level(), pos.below())
                .isEmpty(); i++) {
            pos = pos.below();
        }
        return new Vec3(at.x, pos.getY(), at.z);
    }

    // Nobody stands where their stool will be: they sit down from its side, the nearer one if there is room.
    private Vec3 beside(Vec3 seat) {
        if (!(mob.level().getBlockState(table).getBlock() instanceof DiceTableBlock block)
                || table.getY() + block.surface() - seat.y < .5) return seat; // on the floor
        Direction side = Direction.from2DDataValue(facing).getClockWise();
        if (side.getStepX() * (mob.getX() - seat.x) + side.getStepZ() * (mob.getZ() - seat.z) < 0) side = side.getOpposite();
        for (double out : BESIDE) for (int way = 1; way >= -1; way -= 2) {
            Vec3 at = floor(seat.add(way * out * side.getStepX(), 0, way * out * side.getStepZ()));
            if (at.y == seat.y && mob.level().noCollision(mob, mob.getDimensions(mob.getPose()).makeBoundingBox(at))) return at;
        }
        return seat;
    }

    /** The one who has asked this creature to a table, or null when it is free. */
    public static @Nullable Guest of(Mob mob) {
        if (BUSY.isEmpty()) return null;
        WeakReference<Guest> known = BUSY.get(mob);
        Guest guest = known == null ? null : known.get();
        return guest == null || guest.gone ? null : guest;
    }

    /** Whether they still get up from a table. Nobody walks away before they are on their feet, unless something is wrong. */
    public static boolean rises(Mob mob) {
        Long until = RISING.isEmpty() ? null : RISING.get(mob);
        if (until == null) return false;
        if (mob.level().getGameTime() < until && Neighbour.free(mob)) return true;
        RISING.remove(mob);
        return false;
    }

    static boolean elsewhere(Mob mob, BlockPos table) {
        Guest guest = of(mob);
        return guest != null && !guest.table.equals(table);
    }

    public UUID id() {
        return mob.getUUID();
    }

    /** The player who has asked them. */
    public UUID host() {
        return host;
    }

    public int facing() {
        return facing;
    }

    /** They are at the table and play. */
    public boolean sits() {
        return sits;
    }

    /** They go about their own business again. */
    public void leave() {
        if (gone) return;
        gone = true;
        close();
        mob.getNavigation().stop();
        mob.getNavigation().getNodeEvaluator().setCanOpenDoors(opens);
        mob.getNavigation().getNodeEvaluator().setCanPassDoors(passes);
        if (of(mob) != null) return; // somebody else has asked them since
        BUSY.remove(mob);
        if (sits) RISING.put(mob, mob.level().getGameTime() + RISE);
    }

    private boolean near(double distance) {
        double x = mob.getX() - place.x, z = mob.getZ() - place.z;
        return x * x + z * z <= distance * distance && Math.abs(mob.getY() - place.y) < 1.7;
    }

    /** Whether nothing stands between them and their place, higher than a chair or the table. */
    private boolean clear() {
        Vec3 up = new Vec3(0, 1.4, 0);
        return mob.level().clip(new ClipContext(mob.position().add(up), place.add(up), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, mob)).getType() == HitResult.Type.MISS;
    }

    /** Called every tick by the table. @return false when they will not come or do not sit there any more */
    public boolean tick() {
        if (gone) return false;
        if (!Neighbour.free(mob) || sits && !near(3)) {
            leave();
            return false;
        }
        if (sits) {
            hold();
            return true;
        }
        if (near(1.1) && clear()) {
            sit();
            return true;
        }
        doors();
        walked++;
        boolean falls = !mob.isNoAi() && !mob.onGround() && !mob.isInLiquid();
        if (!falls && (walked % 20 == 0 || mob.getNavigation().isDone())) {
            Path path = mob.isNoAi() ? null : mob.getNavigation().createPath(BlockPos.containing(place), 0);
            Node end = path == null ? null : path.getEndNode();
            boolean arrived = end == null || end.asBlockPos().equals(mob.blockPosition());
            if (arrived && near(2.4) && clear()) {
                sit(); // there is a chair in their place, or they cannot walk and stand close enough
                return true;
            }
            if (arrived || end.asVec3().add(.5, 0, .5).distanceToSqr(place) >= 2.6 * 2.6) {
                // Without a way they give up a second later.
                if (path == null || walked > 60) walked = Math.max(walked, PATIENCE - 20);
            } else {
                double speed = mob.getAttributeValue(Attributes.MOVEMENT_SPEED);
                mob.getNavigation().moveTo(path, speed <= 0 ? 1 : Math.clamp(PACE / speed, .2, 2));
            }
        }
        if (walked < PATIENCE) return true;
        leave();
        return false;
    }

    private void sit() {
        sits = true;
        close();
        Vec3 step = place.subtract(mob.position());
        if (mob.level().noCollision(mob, mob.getBoundingBox().move(step))) mob.snapTo(place.x, place.y, place.z);
        hold();
    }

    private void hold() {
        mob.getNavigation().stop();
        mob.setZza(0);
        mob.setXxa(0);
        mob.setSpeed(0);
        mob.setDeltaMovement(0, Math.min(0, mob.getDeltaMovement().y), 0);
        float yaw = (float) (Mth.atan2(middle.x - mob.getX(), mob.getZ() - middle.z) * Mth.RAD_TO_DEG) + 180;
        mob.setYRot(yaw);
        mob.yBodyRot = mob.yHeadRot = yaw;
        mob.setXRot(12);
    }

    // Opens the next door on their way.
    private void doors() {
        ServerLevel level = (ServerLevel) mob.level();
        if (door != null && mob.distanceToSqr(Vec3.atBottomCenterOf(door)) > 1.7 * 1.7) close();
        Path path = mob.getNavigation().getPath();
        if (path == null || path.isDone() || door != null) return;
        for (int i = Math.max(0, path.getNextNodeIndex() - 1); i <= Math.min(path.getNextNodeIndex(),
                path.getNodeCount() - 1); i++) {
            BlockPos pos = path.getNodePos(i);
            BlockState state = level.getBlockState(pos);
            if (!DoorBlock.isWoodenDoor(state) || state.getValue(DoorBlock.OPEN)
                    || mob.distanceToSqr(Vec3.atBottomCenterOf(pos)) > 1.8 * 1.8) continue;
            ((DoorBlock) state.getBlock()).setOpen(mob, level, state, pos, true);
            door = pos;
            return;
        }
    }

    private void close() {
        if (door == null) return;
        // A door that is not loaded stays as it is.
        BlockState state = mob.level().isLoaded(door) ? mob.level().getBlockState(door) : Blocks.AIR.defaultBlockState();
        if (DoorBlock.isWoodenDoor(state) && state.getValue(DoorBlock.OPEN)) {
            ((DoorBlock) state.getBlock()).setOpen(mob, mob.level(), state, door, false);
        }
        door = null;
    }
}
