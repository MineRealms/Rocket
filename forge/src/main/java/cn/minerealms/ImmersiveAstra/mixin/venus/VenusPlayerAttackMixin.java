package cn.minerealms.ImmersiveAstra.mixin.venus;

import cn.minerealms.ImmersiveAstra.venus.VenusGear;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Player.class, remap = false)
abstract class VenusPlayerAttackMixin {
    @Inject(method = {"getAttackStrengthScale", "m_36403_"}, at = @At("HEAD"), cancellable = true)
    private void astra$venusAttackStrength(float partialTick, CallbackInfoReturnable<Float> result) {
        Player player = (Player) (Object) this;
        // The axe is gated by its item cooldown. Any permitted Venus attack uses full strength.
        if (VenusGear.isWeapon(player.getMainHandItem())) {
            result.setReturnValue(1.0f);
        }
    }
}
