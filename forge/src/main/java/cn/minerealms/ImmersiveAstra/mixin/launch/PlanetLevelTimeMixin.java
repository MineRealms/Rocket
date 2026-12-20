package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.platform.forge.PlanetTimeData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Level.class, remap = false)
abstract class PlanetLevelTimeMixin implements LevelAccessor {
    @Override
    public long dayTime() {
        return ((Level) (Object) this).getDayTime();
    }

    @Inject(method = {"getDayTime", "m_46468_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void astra$getLocalTime(CallbackInfoReturnable<Long> cir) {
        if ((Object) this instanceof ServerLevel level && level instanceof PlanetTimeData.Access access) {
            PlanetTimeData calendar = access.astra$localCalendar();
            if (calendar != null) cir.setReturnValue(calendar.getOrInitialize(level));
        }
    }
}
