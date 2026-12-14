package cn.minerealms.ImmersiveAstra.crew.mixin;

import cn.minerealms.ImmersiveAstra.crew.CrewSystems;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import cn.minerealms.ImmersiveAstra.environment.PlanetClimate;
import cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment;
import cn.minerealms.ImmersiveAstra.platform.neo.IntegrationService;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import cn.minerealms.ImmersiveAstra.lunar.LunarEVA;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = {
        "argent_matter.gcyr.common.entity.data.EntityOxygenSystem",
        "argent_matter.gcyr.common.entity.data.EntityTemperatureSystem"
}, remap = false)
abstract class CabinOxygenMixin {
    @Inject(method = "oxygenTick", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void astra$breathing(LivingEntity entity, ServerLevel level, CallbackInfo ci) {
        if (entity instanceof ServerPlayer && PlanetClimate.managesExpeditionHazards(level) && !entity.isEyeInFluid(FluidTags.WATER)) {
            ci.cancel();
            return;
        }
        if (!IntegrationService.adaptsCabin()) return;
        var climate = Habitats.local(level, BlockPos.containing(entity.getEyePosition()));
        if ((climate != null && climate.breathable() && !entity.isEyeInFluid(FluidTags.WATER))
                || HabitatEquipment.oxygenProtected(entity)) ci.cancel();
    }

    @Inject(method = "temperatureTick", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void astra$climate(LivingEntity entity, ServerLevel level, CallbackInfo ci) {
        // Only player climate is replaced. Mobs still use GCYR's temperature tags and protections.
        if (entity instanceof ServerPlayer && PlanetClimate.controlsTemperature(level)) {
            ci.cancel();
            return;
        }
        if (!IntegrationService.adaptsCabin()) return;
        var climate = Habitats.local(level, BlockPos.containing(entity.getEyePosition()));
        if ((climate != null && climate.temperate() && (climate.active() || climate.pressure() > 10))
                || HabitatEquipment.thermalProtected(entity) || StationSystems.breathable(level, entity.blockPosition())) ci.cancel();
    }

    @Inject(method = {"oxygenTick", "temperatureTick"}, at = @At("HEAD"), cancellable = true,
            require = 0, remap = false)
    private static void astra$sealedCabin(LivingEntity entity, ServerLevel level, CallbackInfo ci) {
        if (entity instanceof ServerPlayer player && (CrewSystems.supplied(player) || (player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity cabin && !cabin.cargo() || player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.freight.OrbitalFerry ferry && !ferry.freighter()) || LunarEVA.protectedEntity(player))) ci.cancel();
    }
}
