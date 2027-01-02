package dev.farkle.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.farkle.block.DiceTableBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A table or a board is outlined as a whole, whatever part of it somebody looks at. */
@Mixin(net.minecraft.client.renderer.LevelRenderer.class)
abstract class TableOutlineMixin {
    @WrapOperation(method = "extractBlockOutline", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;"))
    private VoxelShape farkle$wholeTable(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context,
                                         Operation<VoxelShape> shape) {
        return state.getBlock() instanceof DiceTableBlock table ? table.whole(state) : shape.call(state, level, pos, context);
    }
}
