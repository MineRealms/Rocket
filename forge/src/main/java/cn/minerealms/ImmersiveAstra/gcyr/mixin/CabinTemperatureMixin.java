package cn.minerealms.ImmersiveAstra.gcyr.mixin;

import cn.minerealms.ImmersiveAstra.fauna.VenusFireBatVent;
import cn.minerealms.ImmersiveAstra.environment.PlanetClimate;
import net.minecraft.world.entity.player.Player;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment;
import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import cn.minerealms.ImmersiveAstra.platform.forge.IntegrationService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets="argent_matter.gcyr.common.entity.data.EntityTemperatureSystem",remap=false)
public abstract class CabinTemperatureMixin {
    @Inject(method="temperatureTick",at=@At("HEAD"),cancellable=true,remap=false)
    private static void astra$cabin(LivingEntity entity,ServerLevel level,CallbackInfo callback) {
        if ((entity instanceof Player && PlanetClimate.controlsTemperature(level))
                || VenusFireBatVent.toleratesVenus(entity, level)) {
            callback.cancel();
            return;
        }
        if (!IntegrationService.adaptsCabin()) return;
        var climate = Habitats.local(level, BlockPos.containing(entity.getEyePosition()));
        if (climate != null && climate.temperate() && (climate.active() || climate.pressure() > 10)
                || HabitatEquipment.thermalProtected(entity)
                || entity.getVehicle() instanceof RocketEntity rocket && rocket.habitableCabin()
                || cn.minerealms.ImmersiveAstra.station.StationService.habitable(entity)
                || cn.minerealms.ImmersiveAstra.lunar.LunarEVA.protectedEntity(entity)) callback.cancel();
    }
}
