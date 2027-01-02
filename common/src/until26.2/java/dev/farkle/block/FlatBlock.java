package dev.farkle.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.BaseEntityBlock;

/** The dice table and the board. Until 26.2 blocks have to say how they are written down. */
abstract class FlatBlock extends BaseEntityBlock {
    private static final MapCodec<DiceTableBlock> TABLE = simpleCodec(DiceTableBlock::new);
    private static final MapCodec<DiceBoardBlock> BOARD = simpleCodec(DiceBoardBlock::new);

    FlatBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return this instanceof DiceBoardBlock ? BOARD : TABLE;
    }
}
