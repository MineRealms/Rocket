package cn.minerealms.ImmersiveAstra.gcyr.mixin;

import cn.minerealms.ImmersiveAstra.fauna.VenusFireBatVent;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import cn.minerealms.ImmersiveAstra.environment.PlanetClimate;
import cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment;
import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import cn.minerealms.ImmersiveAstra.platform.forge.IntegrationService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets="argent_matter.gcyr.common.entity.data.EntityOxygenSystem",remap=false)
public abstract class CabinOxygenMixin {
    @Inject(method="oxygenTick",at=@At("HEAD"),cancellable=true,remap=false)
    private static void astra$cabin(LivingEntity entity,ServerLevel level,CallbackInfo callback) {
        if (entity instanceof ServerPlayer && PlanetClimate.managesExpeditionHazards(level) && !entity.isEyeInFluid(FluidTags.WATER)) {
            callback.cancel();
            return;
        }
        if (VenusFireBatVent.toleratesVenus(entity, level)) {
            callback.cancel();
            return;
        }
        if (!IntegrationService.adaptsCabin()) return;
        var climate = Habitats.sample(level, BlockPos.containing(entity.getEyePosition()));
        if (climate != null && climate.breathable() && !entity.isEyeInFluid(FluidTags.WATER) || HabitatEquipment.oxygenProtected(entity)
                || entity.getVehicle() instanceof RocketEntity rocket && rocket.habitableCabin()
                || cn.minerealms.ImmersiveAstra.station.StationService.habitable(entity)
                || cn.minerealms.ImmersiveAstra.lunar.LunarEVA.protectedEntity(entity)) callback.cancel();
    }

    @Inject(method="posHasOxygen",at=@At("HEAD"),cancellable=true,remap=false,require=0)
    private static void astra$habitat(Level world, BlockPos pos, CallbackInfoReturnable<Boolean> callback) {
        if (!(world instanceof ServerLevel level) || !IntegrationService.adaptsCabin()) return;
        var climate = Habitats.sample(level, pos);
        if (climate != null && climate.breathable()) callback.setReturnValue(true);
    }
}
