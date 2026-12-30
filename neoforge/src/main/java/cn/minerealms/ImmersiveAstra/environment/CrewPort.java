package cn.minerealms.ImmersiveAstra.environment;

import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitPower;
import cn.minerealms.ImmersiveAstra.lunar.LunarEVA;
import cn.minerealms.ImmersiveAstra.space.SpaceFields;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;

/** Optional server-side Bandfolk bridge. No dependency on the addon. */
public final class CrewPort {
    private CrewPort() {}

    public static CompoundTag request(String op, ServerLevel level, BlockPos at, LivingEntity entity, UUID owner) {
        var result = new CompoundTag();
        if (!level.hasChunkAt(at)) return result;
        switch (op) {
            case "access" -> result.putBoolean("Allow", Habitats.mayModify(level, at, owner));
            case "depot" -> result.putBoolean("Gravity", !PlanetRegistry.zeroGravity(level) || SpaceFields.gravity(level, at));
            case "environment" -> {
                var climate = Habitats.controlled(level, at);
                result.putBoolean("Safe", climate.breathable() && climate.temperate());
            }
            case "volunteer" -> {
                if (entity instanceof net.minecraft.world.entity.PathfinderMob mob
                        && mob instanceof cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior.Resident resident) {
                    var behavior=resident.residentBehavior();
                    var climate=Habitats.sample(level,at);
                    boolean nativeSafe=entity instanceof cn.minerealms.ImmersiveAstra.lunar.village.LunarVillager
                            && level.dimension().equals(cn.minerealms.ImmersiveAstra.lunar.LunarSystems.MOON);
                    result.putBoolean("Ok", behavior!=null && behavior.civilian() && behavior.freeForHandoff()
                            && entity.isAlive() && !entity.isSleeping() && !entity.isOnFire()
                            && entity.getHealth()>=entity.getMaxHealth()*.5f && mob.getTarget()==null
                            && (nativeSafe || climate.breathable() && climate.temperate())
                            && (!PlanetRegistry.zeroGravity(level) || SpaceFields.gravity(level,at)));
                }
            }
            case "read" -> {
                if (!level.hasChunkAt(at) || !(level.getBlockEntity(at) instanceof HabitatController c)
                        || owner == null || !owner.equals(c.owner()) || !Habitats.mayModify(level,at,owner)) break;
                var status = c.snapshot();
                boolean split = c.electrolysing() && c.storedOxygen()<c.kind().air;
                result.putBoolean("Known",true);
                result.putBoolean("Enabled",c.enabled());
                result.putBoolean("Active",status.active());
                result.putInt("Power",c.storedPower());
                result.putInt("MinPower",c.kind().power*(split?3:1));
                int irrigation=c.irrigation()?c.kind().water:0;
                result.putInt("WaterPerCycle",split?2*c.kind().air+irrigation:0);
                result.putInt("IrrigationPerCycle",irrigation);
                result.putInt("OxygenPerCycle",split?0:c.kind().air);
                result.putBoolean("Electrolysis",c.electrolysing());
                result.putInt("Oxygen",c.storedOxygen());
                result.putInt("Water",c.storedWater());
                result.putInt("Pressure",status.pressure());
                result.putBoolean("Breathable",status.breathable());
                result.putString("Need",split && c.storedWater()<c.kind().air*2 ? "水" : !split && c.storedOxygen()<c.kind().air ? "氧气" : "");
                if (c.breach()!=null) result.putLong("Breach",c.breach().asLong());
            }
            case "suit" -> {
                var armor = entity.getItemBySlot(EquipmentSlot.CHEST);
                result.putInt("Seconds", (int)Math.min(LunarEVA.remainingSeconds(armor),
                        EvaSuitPower.get(armor) / EvaSuitPower.CONSUMPTION_PER_SECOND));
            }
        }
        return result;
    }
}
