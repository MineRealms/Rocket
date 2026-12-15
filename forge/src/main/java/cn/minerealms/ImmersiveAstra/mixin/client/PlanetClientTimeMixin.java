package cn.minerealms.ImmersiveAstra.mixin.client;

import cn.minerealms.ImmersiveAstra.core.celestial.PlanetDayCycle;
import cn.minerealms.ImmersiveAstra.platform.forge.PlanetTimeData;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(value = ClientLevel.class, remap = false)
abstract class PlanetClientTimeMixin {
    @ModifyConstant(method = {"tickTime", "m_104826_"}, constant = @Constant(longValue = 1L, ordinal = 1), remap = false)
    private long astra$localDayTick(long original) {
        ClientLevel level = (ClientLevel) (Object) this;
        long duration = PlanetTimeData.duration(level);
        return duration > 0 ? PlanetDayCycle.advance(level.getGameTime(), duration) : original;
    }
}
