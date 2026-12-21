package dev.farkle.block;

import dev.farkle.FarkleMod;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Holds no data: it only gives the dice renderer a place to draw. */
public class DiceTableBlockEntity extends BlockEntity {

    public DiceTableBlockEntity(BlockPos pos, BlockState state) {
        super(FarkleMod.DICE_TABLE_ENTITY, pos, state);
    }
}
