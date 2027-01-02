package dev.farkle.block;

import dev.farkle.table.Pockets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The board without its table: lies on any flat 2x2 surface and can be picked up again. */
public class DiceBoardBlock extends DiceTableBlock {
    private static final VoxelShape[] OUTLINES = {outline(0), outline(1), outline(2), outline(3) };
    private static final VoxelShape[] WHOLE = whole(OUTLINES);
    private static final SoundEvent TAKEN = SoundEvent.createVariableRangeEvent(Identifier.withDefaultNamespace("block.wood.break"));

    public DiceBoardBlock(Properties properties) {
        super(properties);
    }

    private static VoxelShape outline(int corner) {
        return Shapes.or(
                part(corner, 2.5, 0, 2.5, 13.5, 1, 13.5),
                part(corner, 1.5, 1, 1.5, 14.5, 1, 14.5),
                part(corner, 1.5, 2, 1.5, 14.5, 1, 2),
                part(corner, 1.5, 2, 3.5, 2, 1, 12.5));
    }

    @Override
    public double surface() {
        return 2 / 16.0;
    }

    @Override
    public VoxelShape whole(BlockState state) {
        return WHOLE[state.getValue(CORNER)];
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINES[state.getValue(CORNER)];
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINES[state.getValue(CORNER)];
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos below = pos.below();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    }

    // Losing the support under one quarter takes the whole board; the origin drops the item.
    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
            BlockPos neighborPos, BlockState neighborState, RandomSource random) {
        if (direction == Direction.DOWN && !canSurvive(state, level, pos)) return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, level, ticks, pos, direction, neighborPos, neighborState, random);
    }

    // Sneaking with empty hands takes the board along.
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.isSecondaryUseActive()) return super.useWithoutItem(state, level, pos, player, hit);
        if (!player.mayBuild()) return InteractionResult.PASS;
        if (!level.isClientSide()) {
            level.removeBlock(origin(pos, state), false); // the other quarters follow and drop nothing
            level.playSound(null, pos, TAKEN, SoundSource.BLOCKS, .7f, 1.1f);
            Pockets.give(player, new ItemStack(this));
        }
        return InteractionResult.SUCCESS;
    }
}
