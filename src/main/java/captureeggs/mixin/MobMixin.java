package captureeggs.mixin;

import captureeggs.CaughtMob;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A plain spawn egg used on a mob of its kind makes a baby. A filled one would be used up for that baby and the caught
 * mob be lost, so it lets the caught mob out instead.
 */
@Mixin(Mob.class)
abstract class MobMixin {
    @Inject(method = "checkAndHandleImportantInteractions", at = @At("HEAD"), cancellable = true)
    private void captureeggs$releaseCaughtMob(Player player, InteractionHand hand,
            CallbackInfoReturnable<InteractionResult> result) {
        Mob self = (Mob) (Object) this;
        ItemStack stack = player.getItemInHand(hand);
        if (self.level() instanceof ServerLevel level && SpawnEggItem.spawnsEntity(stack, self.getType())
                && CaughtMob.isIn(stack)) {
            result.setReturnValue(CaughtMob.release(level, player, self, stack) ? InteractionResult.SUCCESS_SERVER
                    : InteractionResult.PASS);
        }
    }
}
