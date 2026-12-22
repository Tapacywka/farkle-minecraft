package dev.farkle.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The board without its table: lies on any flat 2x2 surface and can be picked up again. */
public class DiceBoardBlock extends DiceTableBlock {

    public static final MapCodec<DiceBoardBlock> CODEC = simpleCodec(DiceBoardBlock::new);
    private static final VoxelShape[] OUTLINES = {outline(0), outline(1), outline(2), outline(3)};

    private static VoxelShape outline(int corner) {
        return Shapes.or(
                part(corner, 2.5, 0, 2.5, 13.5, 0.5, 13.5),
                part(corner, 2, 0.5, 2, 14, 1.5, 14),
                part(corner, 2, 2, 2, 14, 1, 1.5),
                part(corner, 2, 2, 3.5, 1.5, 1, 12.5));
    }

    public DiceBoardBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    public double surface() {
        return 2 / 16.0;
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
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (direction == Direction.DOWN && !canSurvive(state, level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    // Sneaking with empty hands takes the board along. With anything in hand Minecraft uses the item instead.
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.isSecondaryUseActive()) {
            return super.useWithoutItem(state, level, pos, player, hit);
        }
        if (!player.mayBuild()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            level.removeBlock(origin(pos, state), false); // the other quarters follow and drop nothing
            level.playSound(null, pos, getSoundType(state).getBreakSound(), SoundSource.BLOCKS, 0.7f, 1.1f);
            ItemStack board = new ItemStack(this);
            if (!player.getInventory().add(board)) {
                player.drop(board, false);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
