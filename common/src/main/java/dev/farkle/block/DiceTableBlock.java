package dev.farkle.block;

import dev.farkle.FarkleMod;
import dev.farkle.client.FarkleClient;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * A 2x1x2 table made of four blocks. CORNER says which quarter a block is: bit 0 set = the +x half,
 * bit 1 set = the +z half. Corner 0 (lowest x and z) is the origin: it holds the block entity and drops the item.
 */
public class DiceTableBlock extends FlatBlock {
    public static final IntegerProperty CORNER = IntegerProperty.create("corner", 0, 3);
    private static final VoxelShape[] OUTLINES = {outline(0), outline(1), outline(2), outline(3) };
    private static final VoxelShape[] WHOLE = whole(OUTLINES);

    public DiceTableBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(CORNER, 0));
    }

    static VoxelShape part(int corner, double x, double y, double z, double w, double h, double d) {
        if ((corner & 1) != 0) x = 16 - x - w;
        if ((corner & 2) != 0) z = 16 - z - d;
        return box(x, y, z, x + w, y + h, z + d);
    }

    private static VoxelShape outline(int corner) {
        return Shapes.or(
                part(corner, 1, 0, 1, 4, 3, 4),
                part(corner, 1.5, 3, 1.5, 3, 5, 3),
                part(corner, 1, 8, 1, 4, 3, 4),
                part(corner, 5, 9, 2, 11, 2, 1),
                part(corner, 2, 9, 5, 1, 2, 11),
                part(corner, .5, 11, .5, 15.5, 1, 15.5),
                box(0, 12, 0, 16, 14, 16),
                part(corner, 2.5, 14, 2.5, 13.5, 1, 13.5),
                part(corner, 1.5, 15, 1.5, 14.5, 1, 14.5),
                part(corner, 1.5, 16, 1.5, 14.5, 1, 2),
                part(corner, 1.5, 16, 3.5, 2, 1, 12.5));
    }

    /** All four parts together, seen from each of them. */
    static VoxelShape[] whole(VoxelShape[] parts) {
        VoxelShape[] whole = new VoxelShape[4];
        for (int from = 0; from < 4; from++) {
            whole[from] = Shapes.empty();
            for (int part = 0; part < 4; part++) {
                whole[from] = Shapes.or(whole[from], parts[part].move((part & 1) - (from & 1), 0, (part >> 1) - (from >> 1)));
            }
        }
        return whole;
    }

    /** What is outlined when somebody looks at one of the parts: all of it. */
    public VoxelShape whole(BlockState state) {
        return WHOLE[state.getValue(CORNER)];
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINES[state.getValue(CORNER)];
    }

    // A flat walking surface across the four blocks.
    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.block();
    }

    /** Height of the playing field above the bottom of the block. */
    public double surface() {
        return 1;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CORNER);
    }

    public static BlockPos origin(BlockPos pos, BlockState state) {
        int corner = state.getValue(CORNER);
        return pos.offset(-(corner & 1), 0, -(corner >> 1));
    }

    // The clicked block becomes the near-left corner; the table grows away from the player and to the right.
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Direction forward = context.getHorizontalDirection();
        Direction right = forward.getClockWise();
        BlockPos[] parts = {pos, pos.relative(forward), pos.relative(right), pos.relative(forward).relative(right) };
        int minX = pos.getX(), minZ = pos.getZ();
        for (BlockPos part : parts) {
            if (!context.getLevel().getBlockState(part).canBeReplaced(context)
                    || !context.getLevel().getWorldBorder().isWithinBounds(part)
                    || !defaultBlockState().canSurvive(context.getLevel(), part)) {
                return null;
            }
            minX = Math.min(minX, part.getX());
            minZ = Math.min(minZ, part.getZ());
        }
        return defaultBlockState().setValue(CORNER, (pos.getX() - minX) | (pos.getZ() - minZ) << 1);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide()) {
            BlockPos origin = origin(pos, state);
            for (int corner = 0; corner < 4; corner++) {
                BlockPos part = origin.offset(corner & 1, 0, corner >> 1);
                if (!part.equals(pos)) level.setBlock(part, state.setValue(CORNER, corner), Block.UPDATE_ALL);
            }
        }
    }

    // A part whose x or z partner is gone removes itself.
    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
            BlockPos neighborPos, BlockState neighborState, RandomSource random) {
        int corner = state.getValue(CORNER);
        Direction partnerX = (corner & 1) == 0 ? Direction.EAST : Direction.WEST;
        Direction partnerZ = (corner >> 1) == 0 ? Direction.SOUTH : Direction.NORTH;
        if (direction == partnerX || direction == partnerZ) {
            int expected = corner ^ (direction == partnerX ? 1 : 2);
            if (!neighborState.is(this) || neighborState.getValue(CORNER) != expected) {
                return Blocks.AIR.defaultBlockState();
            }
        }
        return super.updateShape(state, level, ticks, pos, direction, neighborPos, neighborState, random);
    }

    // Only the origin drops the item. Breaking another part in survival breaks the origin first.
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && state.getValue(CORNER) != 0) {
            if (player.isCreative()) level.removeBlock(origin(pos, state), false); // no drop
            else level.destroyBlock(origin(pos, state), true, player);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(CORNER) == 0 ? new DiceTableBlockEntity(pos, state) : null;
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state,
            BlockEntityType<T> type) {
        // On a client FarkleClient ticks the table.
        return level.isClientSide()
                ? createTickerHelper(type, FarkleMod.DICE_TABLE_ENTITY, (l, p, s, table) -> FarkleClient.tick(table))
                : createTickerHelper(type, FarkleMod.DICE_TABLE_ENTITY, (l, p, s, table) -> table.tick());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server
                && level.getBlockEntity(origin(pos, state)) instanceof DiceTableBlockEntity table) {
            table.open(server); // the answer opens the screen
        }
        if (level.isClientSide()) FarkleClient.use();
        return InteractionResult.SUCCESS;
    }
}
