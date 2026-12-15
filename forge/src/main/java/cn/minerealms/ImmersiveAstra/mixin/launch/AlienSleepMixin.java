package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.environment.settlement.SleepingBag;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.dimension.DimensionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = ServerPlayer.class, remap = false)
abstract class AlienSleepMixin {
    @Group(name = "astra$sleepingBag", min = 1, max = 1)
    @Redirect(method = "startSleepInBed", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/dimension/DimensionType;natural()Z"),
            require = 0, remap = false)
    private boolean astra$allowSleepingBag(DimensionType type, BlockPos head) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        return type.natural() || player.level().getBlockState(head).getBlock() instanceof SleepingBag;
    }

    @Group(name = "astra$sleepingBag", min = 1, max = 1)
    @Redirect(method = "m_7720_", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/dimension/DimensionType;f_63858_()Z"),
            require = 0, remap = false)
    private boolean astra$allowSleepingBagSrg(DimensionType type, BlockPos head) {
        return astra$allowSleepingBag(type, head);
    }
}
