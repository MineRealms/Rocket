package cn.minerealms.ImmersiveAstra.space.mixin;

import cn.minerealms.ImmersiveAstra.core.celestial.PlanetDayCycle;
import cn.minerealms.ImmersiveAstra.platform.neo.PlanetTimeData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Level.class)
abstract class PlanetLevelTimeMixin implements LevelAccessor {
    @Override
    public long dayTime() {
        return ((Level) (Object) this).getDayTime();
    }

    @Inject(method = "getDayTime", at = @At("HEAD"), cancellable = true)
    private void astra$getLocalTime(CallbackInfoReturnable<Long> cir) {
        if ((Object) this instanceof ServerLevel level && level instanceof PlanetTimeData.Access access) {
            PlanetTimeData calendar = access.astra$localCalendar();
            if (calendar != null) cir.setReturnValue(calendar.getOrInitialize(level));
        }
    }

    @Inject(method = "advanceDaytime", at = @At("HEAD"), cancellable = true)
    private void astra$advanceDayTime(CallbackInfoReturnable<Long> cir) {
        Level level = (Level) (Object) this;
        long duration = PlanetTimeData.duration(level);
        if (duration > 0) cir.setReturnValue(PlanetDayCycle.advance(level.getGameTime(), duration));
    }
}
