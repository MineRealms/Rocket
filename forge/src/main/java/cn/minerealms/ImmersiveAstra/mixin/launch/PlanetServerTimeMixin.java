package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.core.celestial.PlanetDayCycle;
import cn.minerealms.ImmersiveAstra.platform.forge.PlanetTimeData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ServerLevel.class, remap = false)
abstract class PlanetServerTimeMixin implements PlanetTimeData.Access {
    @Unique private PlanetTimeData astra$calendar;
    @Unique private long astra$cycleTicks = -1;

    @Override
    public PlanetTimeData astra$localCalendar() {
        if (astra$cycleTicks < 0) {
            ServerLevel level = (ServerLevel) (Object) this;
            if (level.getChunkSource() == null) return null;
            astra$cycleTicks = Level.OVERWORLD.equals(level.dimension()) ? 0 : PlanetTimeData.duration(level);
            if (astra$cycleTicks > 0) astra$calendar = PlanetTimeData.get(level);
        }
        return astra$calendar;
    }

    @Inject(method = {"tickTime", "m_8809_"}, at = @At("HEAD"), remap = false)
    private void astra$tickLocalTime(CallbackInfo ci) {
        ServerLevel level = (ServerLevel) (Object) this;
        PlanetTimeData calendar = astra$localCalendar();
        if (calendar == null || !level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)) return;
        long delta = PlanetDayCycle.advance(level.getGameTime(), astra$cycleTicks);
        if (delta != 0) calendar.set(calendar.getOrInitialize(level) + delta);
    }

    @Inject(method = {"setDayTime", "m_8615_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void astra$setLocalTime(long time, CallbackInfo ci) {
        PlanetTimeData calendar = astra$localCalendar();
        if (calendar != null) {
            calendar.set(time);
            ci.cancel();
        }
    }

    @ModifyConstant(method = {"tickTime", "m_8809_"}, constant = @Constant(longValue = 1L, ordinal = 1), remap = false)
    private long astra$earthTick(long increment) {
        ServerLevel level = (ServerLevel) (Object) this;
        return Level.OVERWORLD.equals(level.dimension()) ? PlanetDayCycle.DAY_LENGTH / PlanetDayCycle.EARTH_TICKS : increment;
    }
}
