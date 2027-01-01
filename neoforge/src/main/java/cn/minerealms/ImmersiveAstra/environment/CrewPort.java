package cn.minerealms.ImmersiveAstra.environment;

import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitPower;
import cn.minerealms.ImmersiveAstra.lunar.CrewSeats;
import cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity;
import cn.minerealms.ImmersiveAstra.lunar.LunarEVA;
import cn.minerealms.ImmersiveAstra.lunar.LunarSystems;
import cn.minerealms.ImmersiveAstra.space.SpaceFields;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;

/** Optional server-side Bandfolk bridge. No dependency on the addon. */
public final class CrewPort {
    private CrewPort() {}

    /** Evaluate the proposed eye cell without consuming suit air. */
    public static boolean walkAir(ServerLevel level, BlockPos eyes, LivingEntity traveller) {
        if (traveller == null || !level.hasChunkAt(eyes)) return false;
        if (level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)
                || LunarEVA.protectedEntity(traveller)) return true;
        if (traveller instanceof ResidentBehavior.Resident resident) {
            var behavior = resident.residentBehavior();
            if (behavior != null && !behavior.biological()) return true;
            if (traveller instanceof cn.minerealms.ImmersiveAstra.lunar.village.LunarVillager
                    && level.dimension().equals(LunarSystems.MOON)
                    || cn.minerealms.ImmersiveAstra.fauna.VenusFireBatVent.toleratesVenus(traveller, level)) return true;
        }
        return Habitats.sample(level, eyes).breathable();
    }

    private static boolean nativeSafe(ServerLevel level, LivingEntity entity) {
        if (entity == null) return false;
        if (ResidentBehavior.habitable(entity)) return true;
        return entity instanceof cn.minerealms.ImmersiveAstra.lunar.village.LunarVillager
                && level.dimension().equals(LunarSystems.MOON)
                || cn.minerealms.ImmersiveAstra.fauna.VenusFireBatVent.toleratesVenus(entity, level);
    }

    public static CompoundTag request(String op, ServerLevel level, BlockPos at, LivingEntity entity, UUID owner) {
        var reply = new CompoundTag();
        switch (op) {
            case "walkAir" -> reply.putBoolean("Safe", walkAir(level, at, entity));
            case "depot" -> reply.putBoolean("Gravity", !PlanetRegistry.zeroGravity(level)
                    || SpaceFields.gravity(level, at));
            case "volunteer" -> {
                if (entity instanceof PathfinderMob mob)
                    reply.putBoolean("Ok", ResidentBehavior.volunteer(mob));
            }
            case "hazard" -> {
                var climate = Habitats.sample(level, at);
                reply.putBoolean("Safe", nativeSafe(level, entity)
                        || climate.breathable() && climate.temperate());
            }
            case "residentReport", "residentMood", "residentComfort", "residentWitness",
                    "residentNeeds", "residentIntent", "residentOffer", "residentThinking",
                    "residentBiography" -> {
                if (owner != null && level.getPlayerByUUID(owner) instanceof ServerPlayer player
                        && entity instanceof PathfinderMob resident && resident.level() == level
                        && player.isAlive() && !player.isSpectator()
                        && player.distanceToSqr(resident) <= 9 && player.hasLineOfSight(resident)) {
                    String topic = switch (op) {
                        case "residentWitness" -> "刚才发生了什么";
                        case "residentNeeds" -> "需要什么";
                        case "residentIntent" -> "打算做什么";
                        case "residentOffer" -> "我能帮忙吗";
                        case "residentThinking" -> "思考";
                        case "residentBiography" -> "人生";
                        case "residentComfort" -> "安慰";
                        default -> "心情";
                    };
                    reply.putString("Report", op.equals("residentReport")
                            ? ResidentBehavior.interview(resident)
                            : ResidentBehavior.conversation(resident, player, topic));
                }
            }
            case "sponsor" -> {
                if (owner != null && level.getPlayerByUUID(owner) instanceof ServerPlayer player
                        && entity instanceof PathfinderMob resident && resident.level() == level
                        && player.isAlive() && !player.isSpectator()
                        && player.distanceToSqr(resident) <= 9 && player.hasLineOfSight(resident))
                    reply.putBoolean("Ok", ResidentBehavior.sponsor(resident, player.getMainHandItem()));
            }
            case "moon" -> reply.putBoolean("Moon", level.dimension().equals(LunarSystems.MOON));
            case "access" -> reply.putBoolean("Allow", level.hasChunkAt(at)
                    && Habitats.mayModify(level, at, owner));
            case "check", "board" -> {
                if (owner != null && level.getPlayerByUUID(owner) instanceof ServerPlayer pilot)
                    reply.putBoolean("Ok", CrewSeats.board(pilot, entity, op.equals("board")));
            }
            case "exit" -> {
                if (entity == null || !(entity.getVehicle() instanceof LunarCraftEntity ship)
                        || ship.phase() != LunarCraftEntity.Phase.LANDED || !CrewSeats.crew(entity, owner)
                        || !owner.equals(ship.owner()) || !ship.habitableCabin()
                        || !(level.getPlayerByUUID(owner) instanceof ServerPlayer player)
                        || player.isPassenger() || player.distanceToSqr(ship) > 1024
                        || !level.dimension().equals(LunarSystems.MOON) || !level.hasChunkAt(at)) break;
                var feet = Vec3.atBottomCenterOf(at);
                var box = entity.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(feet);
                if (Math.hypot(feet.x - ship.getX(), feet.z - ship.getZ()) < 4.8
                        || Math.hypot(feet.x - ship.getX(), feet.z - ship.getZ()) > 10
                        || Math.abs(ship.getY() - feet.y) > 12 || !level.noCollision(entity, box)) break;
                entity.stopRiding();
                if (entity.isPassenger()) break;
                entity.moveTo(feet.x, feet.y, feet.z, entity.getYRot(), 0);
                entity.setDeltaMovement(Vec3.ZERO);
                entity.fallDistance = 0;
                reply.putUUID("Ship", ship.getUUID());
            }
            case "return" -> {
                if (entity != null) {
                    for (var ship : level.getEntitiesOfClass(LunarCraftEntity.class,
                            entity.getBoundingBox().inflate(12))) {
                        if (CrewSeats.returnToSeat(entity, ship, owner)) {
                            reply.putBoolean("Ok", true);
                            break;
                        }
                    }
                }
            }
            case "suit", "consume" -> {
                if (entity == null) break;
                var armor = entity.getItemBySlot(EquipmentSlot.CHEST);
                var climate = Habitats.controlled(level, BlockPos.containing(entity.getEyePosition()));
                boolean safe = ResidentBehavior.habitable(entity) || climate.breathable() && climate.temperate();
                boolean protectedEntity = LunarEVA.protectedEntity(entity);
                if (op.equals("consume") && !safe && protectedEntity && EvaSuitPower.consumeSecond(armor))
                    CustomData.update(DataComponents.CUSTOM_DATA, armor,
                            tag -> tag.putInt("UsedSeconds", LunarEVA.CAPACITY_SECONDS
                                    - LunarEVA.remainingSeconds(armor) + 1));
                reply.putBoolean("Safe", safe);
                reply.putBoolean("Protected", protectedEntity);
                reply.putInt("Seconds", (int) Math.min(LunarEVA.remainingSeconds(armor),
                        EvaSuitPower.get(armor) / EvaSuitPower.CONSUMPTION_PER_SECOND));
            }
            case "environment" -> {
                var air = Habitats.controlled(level, at);
                reply.putBoolean("Safe", air.breathable() && air.temperate());
                reply.putInt("Pressure", air.pressure());
            }
            case "read" -> {
                if (!level.hasChunkAt(at) || !(level.getBlockEntity(at) instanceof HabitatController c)
                        || owner == null || !owner.equals(c.owner()) || !Habitats.mayModify(level, at, owner)) break;
                var status = c.snapshot();
                boolean split = c.electrolysing() && c.storedOxygen() < c.kind().air;
                reply.putBoolean("Known", true);
                reply.putBoolean("Enabled", c.enabled());
                reply.putBoolean("Active", status.active());
                reply.putInt("Power", c.storedPower());
                reply.putInt("MinPower", c.kind().power * (split ? 3 : 1));
                int irrigation = c.irrigation() ? c.kind().water : 0;
                reply.putInt("WaterPerCycle", split ? 2 * c.kind().air + irrigation : 0);
                reply.putInt("IrrigationPerCycle", irrigation);
                reply.putInt("OxygenPerCycle", split ? 0 : c.kind().air);
                reply.putBoolean("Electrolysis", c.electrolysing());
                reply.putInt("Oxygen", c.storedOxygen());
                reply.putInt("Water", c.storedWater());
                reply.putInt("Pressure", status.pressure());
                reply.putBoolean("Breathable", status.breathable());
                reply.putString("Need", split && c.storedWater() < c.kind().air * 2
                        ? "水" : !split && c.storedOxygen() < c.kind().air ? "氧气" : "");
                if (c.breach() != null) reply.putLong("Breach", c.breach().asLong());
            }
        }
        return reply;
    }
}
