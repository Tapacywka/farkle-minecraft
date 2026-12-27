package dev.farkle.mixin;

import dev.farkle.table.Guest;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.JumpControl;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * One who has been asked to a dice table only walks there: the goals and the brain, of whatever mod, rest meanwhile, and
 * until they have got up in the end.
 */
@Mixin(Mob.class)
abstract class MobMixin {
    @Shadow protected PathNavigation navigation;
    @Shadow protected MoveControl moveControl;
    @Shadow protected LookControl lookControl;
    @Shadow protected JumpControl jumpControl;

    @Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
    private void farkle$goToTable(CallbackInfo ci) {
        Guest guest = Guest.of((Mob) (Object) this);
        if (guest == null && !Guest.rises((Mob) (Object) this)) return;
        ci.cancel();
        if (guest == null || guest.sits()) return;
        navigation.tick();
        moveControl.tick();
        lookControl.tick();
        jumpControl.tick();
    }
}
