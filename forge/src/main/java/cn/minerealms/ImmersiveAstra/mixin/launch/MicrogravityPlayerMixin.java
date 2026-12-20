package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.space.MicrogravityMotion;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Player.class, remap = false)
abstract class MicrogravityPlayerMixin implements MicrogravityMotion.User {
    @Unique private final MicrogravityMotion.Input astra$orbitalInput = new MicrogravityMotion.Input();

    @Override public MicrogravityMotion.Input astra$microgravityInput() { return astra$orbitalInput; }

    @Inject(method = {"updatePlayerPose", "m_7594_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void astra$microgravityPose(CallbackInfo callback) {
        if (MicrogravityMotion.updatePose((Player) (Object) this)) callback.cancel();
    }

    @ModifyVariable(method = {"travel", "m_7023_"}, at = @At("HEAD"), argsOnly = true, remap = false)
    private Vec3 astra$microgravityTravel(Vec3 input) {
        return MicrogravityMotion.travel((Player) (Object) this, input);
    }
}
