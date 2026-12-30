package cn.minerealms.ImmersiveAstra.environment;

import cn.minerealms.ImmersiveAstra.equipment.EvaSuitPower;
import cn.minerealms.ImmersiveAstra.lunar.*;
import cn.minerealms.ImmersiveAstra.station.StationService;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Optional Bandfolk bridge. No dependency on Bandfolk classes or client state. */
public final class CrewPort {
    private CrewPort() {}

    /** Evaluate the proposed eye cell. The traveller's current pressurised
     * cabin cannot make a different corridor safe. No oxygen is consumed. */
    public static boolean walkAir(ServerLevel level,BlockPos eyes,LivingEntity traveller) {
        if (!level.hasChunkAt(eyes)) return false;
        if (level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)
                || LunarEVA.protectedEntity(traveller)) return true;
        if (traveller instanceof cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior.Resident resident) {
            var behavior=resident.residentBehavior();
            if (behavior!=null && !behavior.biological()
                    || traveller instanceof cn.minerealms.ImmersiveAstra.lunar.village.LunarVillager
                        && level.dimension().equals(StationService.moon(level.getServer()))
                    || cn.minerealms.ImmersiveAstra.fauna.VenusFireBatVent.toleratesVenus(traveller,level)) return true;
        }
        return Habitats.sample(level,eyes).breathable();
    }

    public static CompoundTag request(String op, ServerLevel level, BlockPos at, LivingEntity entity, UUID owner) {
        var reply = new CompoundTag();
        switch (op) {
            case "walkAir" -> reply.putBoolean("Safe",entity!=null && walkAir(level,at,entity));
            case "depot" -> {
                reply.putBoolean("Gravity",!cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry.zeroGravity(level)
                        || cn.minerealms.ImmersiveAstra.space.SpaceFields.gravity(level,at));
            }
            case "volunteer" -> {
                if (entity instanceof net.minecraft.world.entity.PathfinderMob mob)
                    reply.putBoolean("Ok",cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior.volunteer(mob));
            }
            case "hazard" -> {
                var climate=Habitats.sample(level,at);
                boolean nativeSafe=entity!=null && (StationService.habitable(entity)
                        || entity instanceof cn.minerealms.ImmersiveAstra.lunar.village.LunarVillager
                            && level.dimension().equals(StationService.moon(level.getServer()))
                        || cn.minerealms.ImmersiveAstra.fauna.VenusFireBatVent.toleratesVenus(entity,level));
                reply.putBoolean("Safe",nativeSafe || climate.breathable() && climate.temperate());
            }
            case "residentReport", "residentMood", "residentComfort", "residentWitness", "residentNeeds", "residentIntent", "residentOffer", "residentThinking", "residentBiography" -> {
                if (level.getPlayerByUUID(owner) instanceof ServerPlayer player
                        && entity instanceof net.minecraft.world.entity.PathfinderMob resident
                        && resident.level()==level && player.isAlive() && !player.isSpectator()
                        && player.distanceToSqr(resident)<=9 && player.hasLineOfSight(resident))
                    reply.putString("Report",op.equals("residentReport")
                            ?cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior.interview(resident)
                            :cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior.conversation(resident,player,switch(op) {
                                case "residentWitness" -> "刚才发生了什么";
                                case "residentNeeds" -> "需要什么";
                                case "residentIntent" -> "打算做什么";
                                case "residentOffer" -> "我能帮忙吗";
                                case "residentThinking" -> "思考";
                                case "residentBiography" -> "人生";
                                case "residentComfort" -> "安慰";
                                default -> "心情";
                            }));
            }
            case "sponsor" -> {
                if (level.getPlayerByUUID(owner) instanceof ServerPlayer player && entity instanceof net.minecraft.world.entity.PathfinderMob resident
                        && player.distanceToSqr(entity)<=9 && player.hasLineOfSight(entity) && !player.isSpectator())
                    reply.putBoolean("Ok",cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior.sponsor(resident,player.getMainHandItem()));
            }
            case "moon" -> reply.putBoolean("Moon", level.dimension().equals(StationService.moon(level.getServer())));
            case "access" -> reply.putBoolean("Allow", level.hasChunkAt(at) && Habitats.mayModify(level,at,owner));
            case "check", "board" -> {
                if (level.getPlayerByUUID(owner) instanceof ServerPlayer pilot)
                    reply.putBoolean("Ok", CrewSeats.board(pilot,entity,op.equals("board")));
            }
            case "suit","consume" -> {
                var armor = entity.getItemBySlot(EquipmentSlot.CHEST);
                var climate = Habitats.controlled(level,BlockPos.containing(entity.getEyePosition()));
                boolean safe = StationService.habitable(entity) || climate.breathable() && climate.temperate();
                if (op.equals("consume") && !safe && LunarEVA.protectedEntity(entity) && EvaSuitPower.consumeSecond(armor))
                    armor.getOrCreateTag().putInt("UsedSeconds",LunarEVA.CAPACITY_SECONDS-LunarEVA.remainingSeconds(armor)+1);
                reply.putBoolean("Safe",safe);
                reply.putBoolean("Protected",LunarEVA.protectedEntity(entity));
                reply.putInt("Seconds", (int)Math.min(LunarEVA.remainingSeconds(armor),
                        EvaSuitPower.get(armor)/EvaSuitPower.CONSUMPTION_PER_SECOND));
            }
            case "exit" -> {
                if (!(entity.getVehicle() instanceof LunarCraftEntity ship) || ship.phase()!=LunarCraftEntity.Phase.LANDED
                        || !CrewSeats.crew(entity,owner) || !owner.equals(ship.owner()) || !ship.habitableCabin()
                        || !(level.getPlayerByUUID(owner) instanceof ServerPlayer player) || player.isPassenger()
                        || player.distanceToSqr(ship)>32*32 || !level.dimension().equals(StationService.moon(level.getServer()))) break;
                var feet=Vec3.atBottomCenterOf(at);
                double horizontal=Math.hypot(feet.x-ship.getX(),feet.z-ship.getZ());
                if (horizontal<4.8 || horizontal>10 || Math.abs(ship.getY()-feet.y)>12 || !level.hasChunkAt(at)
                        || !level.noCollision(entity,entity.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(feet))) break;
                SpaceTransit.authorized(entity::stopRiding);
                if (entity.isPassenger()) break;
                entity.moveTo(feet.x,feet.y,feet.z,entity.getYRot(),0);
                entity.setDeltaMovement(Vec3.ZERO);
                entity.fallDistance=0;
                reply.putUUID("Ship",ship.getUUID());
            }
            case "return" -> {
                for (var ship : level.getEntitiesOfClass(LunarCraftEntity.class,entity.getBoundingBox().inflate(12))) {
                    if (CrewSeats.returnToSeat(entity,ship,owner)) { reply.putBoolean("Ok",true); break; }
                }
            }
            case "environment" -> {
                var air = Habitats.controlled(level,at);
                reply.putBoolean("Safe",air.breathable() && air.temperate());
                reply.putInt("Pressure",air.pressure());
            }
            case "read" -> {
                if (!level.hasChunkAt(at) || !(level.getBlockEntity(at) instanceof HabitatController c)
                        || owner == null || !owner.equals(c.owner()) || !Habitats.mayModify(level,at,owner)) break;
                var status = c.snapshot();
                boolean split = c.electrolysing() && c.storedOxygen()<c.kind().air;
                reply.putBoolean("Known",true);
                reply.putBoolean("Enabled",c.enabled());
                reply.putBoolean("Active",status.active());
                reply.putInt("Power",c.storedPower());
                reply.putInt("MinPower",c.kind().power*(split?3:1));
                int irrigation=c.irrigation()?c.kind().water:0;
                reply.putInt("WaterPerCycle",split?2*c.kind().air+irrigation:0);
                reply.putInt("IrrigationPerCycle",irrigation);
                reply.putInt("OxygenPerCycle",split?0:c.kind().air);
                reply.putBoolean("Electrolysis",c.electrolysing());
                reply.putInt("Oxygen",c.storedOxygen());
                reply.putInt("Water",c.storedWater());
                reply.putInt("Pressure",status.pressure());
                reply.putBoolean("Breathable",status.breathable());
                reply.putString("Need",split && c.storedWater()<c.kind().air*2 ? "水" : !split && c.storedOxygen()<c.kind().air ? "氧气" : "");
                if (c.breach()!=null) reply.putLong("Breach",c.breach().asLong());
            }
        }
        return reply;
    }
}
