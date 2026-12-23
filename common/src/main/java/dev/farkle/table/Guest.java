package dev.farkle.table;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Somebody of this world who has been asked to a table: walks up to it, sits there and has no other wishes until the
 * table lets them go or something happens to them. Nothing of this is saved with them, so they can never get stuck.
 */
public final class Guest {
    /** What each of them was asked for last. Only the server's thread comes here. */
    private static final Map<Mob, Guest> BUSY = new WeakHashMap<>();
    /** From the middle of the table; a little further than the stool, whose place is partly under the table. */
    private static final double STAND = 1.45;
    private static final int PATIENCE = 20 * 20;
    /** Blocks a tick, about the pace of somebody who is not in a hurry. */
    private static final double PACE = .27;

    private final Mob mob;
    private final UUID host;
    private final BlockPos table;
    private final Vec3 middle, place;
    private final int facing;
    private boolean sits, gone;
    private int walked;
    private BlockPos door;

    /** @param facing where they will look from their seat, a horizontal direction index */
    public Guest(Mob mob, UUID host, BlockPos table, int facing) {
        this.mob = mob;
        this.host = host;
        this.table = table;
        this.facing = facing;
        middle = Vec3.atLowerCornerOf(table).add(1, 0, 1);
        Direction back = Direction.from2DDataValue(facing).getOpposite();
        place = floor(middle.add(back.getStepX() * STAND, 0, back.getStepZ() * STAND));
        BUSY.put(mob, this);
        mob.getNavigation().stop();
    }

    // The board may lie on barrels, so the floor can be lower than its block.
    private Vec3 floor(Vec3 at) {
        BlockPos pos = BlockPos.containing(at);
        for (int i = 0; i < 2 && mob.level().getBlockState(pos.below()).getCollisionShape(mob.level(), pos.below()).isEmpty(); i++) {
            pos = pos.below();
        }
        return new Vec3(at.x, pos.getY(), at.z);
    }

    /** The one who has asked this creature to a table, or null when it is free. */
    public static Guest of(Mob mob) {
        if (BUSY.isEmpty()) return null;
        Guest guest = BUSY.get(mob);
        return guest == null || guest.gone ? null : guest;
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
        if (BUSY.get(mob) == this) BUSY.remove(mob);
    }

    private boolean near(double distance) {
        double x = mob.getX() - place.x, z = mob.getZ() - place.z;
        return x * x + z * z <= distance * distance && Math.abs(mob.getY() - place.y) < 1.7;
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
        if (near(1.1)) {
            sit();
            return true;
        }
        doors();
        if (walked++ % 20 == 0 || mob.getNavigation().isDone()) {
            Path path = mob.isNoAi() ? null : mob.getNavigation().createPath(BlockPos.containing(place), 1);
            boolean reaches = path != null && path.getEndNode() != null
                    && path.getEndNode().asVec3().add(.5, 0, .5).distanceToSqr(place) < 2.6 * 2.6;
            if (!reaches && !near(2.4)) {
                // The way may only be blocked for a moment, by somebody who stands in it.
                if (path == null || walked > 60) walked = Math.max(walked, PATIENCE - 20);
            } else if (near(2.4) && (path == null || path.getEndNode().asBlockPos().equals(mob.blockPosition()))) {
                sit(); // there is a chair in their place, or they cannot walk and stand close enough
                return true;
            } else {
                double speed = mob.getAttributeValue(Attributes.MOVEMENT_SPEED);
                mob.getNavigation().moveTo(path, speed <= 0 ? 1 : Mth.clamp(PACE / speed, .2, 2));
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
        if (mob.level().noCollision(mob, mob.getBoundingBox().move(step))) mob.moveTo(place.x, place.y, place.z);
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

    // Their own mind would open doors for them, but it rests now.
    private void doors() {
        ServerLevel level = (ServerLevel) mob.level();
        if (door != null && mob.distanceToSqr(Vec3.atBottomCenterOf(door)) > 1.7 * 1.7) close();
        Path path = mob.getNavigation().getPath();
        if (path == null || path.isDone() || door != null) return;
        for (int i = Math.max(0, path.getNextNodeIndex() - 1); i <= Math.min(path.getNextNodeIndex(), path.getNodeCount() - 1); i++) {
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
        BlockState state = mob.level().getBlockState(door);
        if (DoorBlock.isWoodenDoor(state) && state.getValue(DoorBlock.OPEN)) {
            ((DoorBlock) state.getBlock()).setOpen(mob, mob.level(), state, door, false);
        }
        door = null;
    }
}
