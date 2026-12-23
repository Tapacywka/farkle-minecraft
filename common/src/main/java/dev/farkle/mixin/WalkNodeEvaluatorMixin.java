package dev.farkle.mixin;

import dev.farkle.block.DiceTableBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Nobody's way leads over a dice table: they walk around it. */
@Mixin(WalkNodeEvaluator.class)
abstract class WalkNodeEvaluatorMixin {
    @Inject(method = "getPathTypeStatic(Lnet/minecraft/world/level/pathfinder/PathfindingContext;"
            + "Lnet/minecraft/core/BlockPos$MutableBlockPos;)Lnet/minecraft/world/level/pathfinder/PathType;",
            at = @At("RETURN"), cancellable = true)
    private static void farkle$aroundTables(PathfindingContext context, BlockPos.MutableBlockPos pos,
            CallbackInfoReturnable<PathType> cir) {
        PathType type = cir.getReturnValue();
        if (type == PathType.OPEN || type == PathType.BLOCKED) return;
        if (context.getBlockState(pos.below()).getBlock() instanceof DiceTableBlock) cir.setReturnValue(PathType.BLOCKED);
    }
}
