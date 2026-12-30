package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.core.station.StationRegions.Area;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;

/** Protect the physical site independently of a pilot's selected destination. */
final class StationGuard {
    private StationGuard() {}
    private record Site(UUID id, Area area, StationService station, ElevatorRoutes.Site elevator) {
        boolean visit(ServerLevel level, UUID player) {
            return station != null ? station.visit(player) : ElevatorRoutes.canVisit(level,elevator,player);
        }

        boolean engineer(UUID player) {
            return station != null ? station.granted(player,StationAccess.Role.ENGINEER) : elevator.owner().equals(player);
        }

        boolean cargo(UUID player) {
            return station != null ? station.canAccessCargo(player) : elevator.owner().equals(player);
        }
    }

    private record SafePoint(Site site, boolean cargo, boolean engineer, Entity vehicle, Vec3 feet, Vec3 vehiclePos) {}
    private static final java.util.Map<ServerPlayer,SafePoint> previous =
            java.util.Collections.synchronizedMap(new WeakHashMap<>());
    private static final java.util.Map<ServerPlayer,Integer> transitions =
            java.util.Collections.synchronizedMap(new WeakHashMap<>());
    private record VerifiedPlacement(ServerLevel level,ServerPlayer actor,java.util.Set<BlockPos> blocks, StationService repair) {}
    private static final ThreadLocal<VerifiedPlacement> planPlacement = new ThreadLocal<>();

    static boolean placePlan(ServerLevel level, ServerPlayer actor,
                             List<net.neoforged.neoforge.common.util.BlockSnapshot> snapshots) {
        return placeRepair(level, actor, snapshots, null);
    }

    static boolean placeRepair(ServerLevel level, ServerPlayer actor,
                               List<net.neoforged.neoforge.common.util.BlockSnapshot> snapshots, StationService station) {
        var old = planPlacement.get();
        var positions = snapshots.stream().map(snapshot -> snapshot.getPos().immutable())
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        planPlacement.set(new VerifiedPlacement(level,actor,positions,station));
        try {
            return net.neoforged.neoforge.event.EventHooks.onMultiBlockPlace(actor,snapshots,net.minecraft.core.Direction.UP);
        } finally {
            if (old == null) planPlacement.remove();
            else planPlacement.set(old);
        }
    }

    private static final String[] SIDES = {"east", "west", "south", "north"};

    static void forget(ServerPlayer player) {
        previous.remove(player);
        transitions.remove(player);
    }

    static void allowTransition(ServerPlayer player) {
        transitions.put(player,player.server.getTickCount()+3);
    }

    private static boolean transitionAllowed(ServerPlayer player) {
        return player.server.getTickCount() <= transitions.getOrDefault(player,-1);
    }

    private static Site packetSite(ServerPlayer player, ServerLevel level) {
        var before = previous.get(player);
        return before != null && !transitionAllowed(player) ? before.site()
                : site(level,player.getX(),player.getY(),player.getZ());
    }

    static StationService sceneStation(ServerPlayer player) {
        var level = player.serverLevel();
        if (!SpaceRuntime.inSpace(level)) return null;
        var site = packetSite(player, level);
        return site != null && site.visit(level, player.getUUID()) ? site.station() : null;
    }

    private static Site site(ServerLevel level, double x, double y, double z) {
        var index = StationIndex.get(level);
        var station = index.protectedSite(x,z);
        if (station != null) return new Site(station.id,StationIndex.area(station.center),station,null);
        var elevator = ElevatorRoutes.siteAt(level,x,z);
        if (elevator != null) return new Site(elevator.id(),elevator.area(),null,elevator);
        station = StationSystems.claimAt(level,BlockPos.containing(x,y,z));
        return station == null ? null : new Site(station.id,null,station,null);
    }

    private static Site site(ServerLevel level, BlockPos pos) {
        return site(level,pos.getX(),pos.getY(),pos.getZ());
    }

    private static UUID id(Site site) { return site == null ? null : site.id(); }

    private static boolean crosses(ServerLevel level, BlockPos from, BlockPos to) {
        return !Objects.equals(id(site(level,from)),id(site(level,to)));
    }

    static boolean protectedSite(ServerLevel level, Entity entity) {
        var region = site(level,entity.getX(),entity.getY(),entity.getZ());
        return region != null && region.area() != null;
    }

    static boolean mayFlow(ServerLevel level, BlockPos from, BlockPos to) {
        return !SpaceRuntime.inSpace(level) || !crosses(level,from,to);
    }

    static boolean visible(ServerPlayer player, double x, double y, double z) {
        var level = player.serverLevel();
        if (!SpaceRuntime.inSpace(level)) return true;
        var current = packetSite(player,level);
        if (current != null && current.area() != null) {
            return current.area().contains(x,z) && current.visit(level,player.getUUID());
        }
        var target = site(level,x,y,z);
        return Objects.equals(id(current),id(target)) && (current == null || current.visit(level,player.getUUID()));
    }

    static boolean chunkVisible(ServerPlayer player, int x, int z) {
        var level = player.serverLevel();
        if (!SpaceRuntime.inSpace(level)) return true;
        var current = packetSite(player,level);
        if (current != null && current.area() != null) {
            return current.area().contains(x*16d+8,z*16d+8) && current.visit(level,player.getUUID());
        }
        var target = site(level,x*16d+8,player.getY(),z*16d+8);
        if (current != null && current.area() == null) {
            // Old plots lack a chunk-aligned perimeter. Keep the adjoining shell chunks visible.
            return current.visit(level,player.getUUID()) && (target == null || target.id().equals(current.id()));
        }
        return Objects.equals(id(current),id(target)) && (current == null || current.visit(level,player.getUUID()));
    }

    static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(StationGuard::tick);
        bus.addListener((ItemEntityPickupEvent.Pre event) -> {
            if (!(event.getPlayer() instanceof ServerPlayer p) || !SpaceRuntime.inSpace(p.level())) return;
            var item = event.getItemEntity();
            var target = site(p.serverLevel(),item.blockPosition());
            if (!visible(p,item.getX(),item.getY(),item.getZ())
                    || target != null && !target.cargo(p.getUUID()) && item.getOwner() != p) {
                event.setCanPickup(TriState.FALSE);
            }
        });
        bus.addListener(EventPriority.HIGHEST, (AttackEntityEvent event) -> {
            if (!allowed(event.getEntity(),event.getTarget(),true)) event.setCanceled(true);
        });
        bus.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.EntityInteract event) -> {
            if (!allowed(event.getEntity(),event.getTarget(),false)) event.setCanceled(true);
        });
        bus.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.EntityInteractSpecific event) -> {
            if (!allowed(event.getEntity(),event.getTarget(),false)) event.setCanceled(true);
        });
        bus.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.RightClickBlock event) -> {
            if (!(event.getEntity() instanceof ServerPlayer player) || !SpaceRuntime.inSpace(player.level())) return;
            var target = site(player.serverLevel(),event.getPos());
            if (crosses(player.serverLevel(),player.blockPosition(),event.getPos())
                    || target != null && (!target.visit(player.serverLevel(),player.getUUID())
                    || target.elevator() != null && !target.engineer(player.getUUID())
                    && (!event.getItemStack().isEmpty() || !ElevatorRoutes.guestControl(player,event.getPos())))) {
                event.setCanceled(true);
            }
        });
        bus.addListener(EventPriority.HIGHEST, (BlockEvent.BreakEvent event) -> {
            if (event.getLevel() instanceof ServerLevel level && SpaceRuntime.inSpace(level)
                    && !build(level,event.getPlayer(),event.getPos())) event.setCanceled(true);
        });
        bus.addListener(EventPriority.HIGHEST, (BlockEvent.EntityPlaceEvent event) -> {
            if (!(event.getLevel() instanceof ServerLevel level) || !SpaceRuntime.inSpace(level)) return;
            if (!build(level,event.getEntity(),event.getPos()) || event instanceof BlockEvent.EntityMultiPlaceEvent multi
                    && multi.getReplacedBlockSnapshots().stream().anyMatch(snapshot -> !build(level,event.getEntity(),snapshot.getPos()))) {
                event.setCanceled(true);
            }
        });
        bus.addListener((BlockEvent.FluidPlaceBlockEvent event) -> {
            if (event.getLevel() instanceof ServerLevel level && !mayFlow(level,event.getLiquidPos(),event.getPos())) {
                event.setCanceled(true);
            }
        });
        bus.addListener((PistonEvent.Pre event) -> {
            if (!(event.getLevel() instanceof ServerLevel level) || !SpaceRuntime.inSpace(level)) return;
            if (crosses(level,event.getPos(),event.getFaceOffsetPos())) {
                event.setCanceled(true);
                return;
            }
            var resolver = event.getStructureHelper();
            if (!resolver.resolve()) return;
            var direction = resolver.getPushDirection();
            if (resolver.getToPush().stream().anyMatch(pos -> crosses(level,event.getPos(),pos)
                    || crosses(level,pos,pos.relative(direction)))
                    || resolver.getToDestroy().stream().anyMatch(pos -> crosses(level,event.getPos(),pos))) {
                event.setCanceled(true);
            }
        });
        bus.addListener((net.neoforged.neoforge.event.level.ExplosionEvent.Detonate event) -> {
            if (event.getLevel() instanceof ServerLevel level && SpaceRuntime.inSpace(level)) {
                event.getAffectedBlocks().removeIf(pos -> site(level,pos) != null);
            }
        });
        bus.addListener((net.neoforged.neoforge.event.entity.ProjectileImpactEvent event) -> {
            var projectile = event.getProjectile();
            if (!(projectile.level() instanceof ServerLevel level) || !SpaceRuntime.inSpace(level)) return;
            var owner = projectile.getOwner();
            if (owner != null && crosses(level, owner.blockPosition(), BlockPos.containing(event.getRayTraceResult().getLocation()))) {
                event.setCanceled(true);
                projectile.discard();
            }
        });
    }

    private static boolean build(ServerLevel level, Entity entity, BlockPos pos) {
        var target = site(level,pos);
        if (entity == null) return target == null;
        var plan = planPlacement.get();
        if (plan != null && plan.level() == level && plan.actor() == entity && plan.blocks().contains(pos)) {
            if (target == null && plan.repair() == null) return true;
            if (target != null && plan.repair() != null && target.station() == plan.repair()
                    && target.engineer(entity.getUUID()) && target.cargo(entity.getUUID())) return true;
        }
        if (crosses(level,entity.blockPosition(),pos)) return false;
        return target == null || entity instanceof ServerPlayer player && target.engineer(player.getUUID());
    }

    private static boolean allowed(Entity actor, Entity target, boolean attack) {
        if (!(actor instanceof ServerPlayer p) || !SpaceRuntime.inSpace(p.level())) return true;
        var location = site(p.serverLevel(),target.blockPosition());
        if (crosses(p.serverLevel(),p.blockPosition(),target.blockPosition())
                || location != null && !location.visit(p.serverLevel(),p.getUUID())) return false;
        if (location == null) return true;
        if (attack) return location.engineer(p.getUUID()) && !(target instanceof ServerPlayer);
        return location.engineer(p.getUUID()) || target instanceof cn.minerealms.ImmersiveAstra.hv.FlightRocket
                || target instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity;
    }

    private static void tick(ServerTickEvent.Post event) {
        var space = event.getServer().getLevel(SpaceRuntime.host());
        if (space == null) return;
        for (var player : event.getServer().getPlayerList().getPlayers()) {
            if (event.getServer().getTickCount() % 20 == Math.floorMod(player.getUUID().hashCode(),20)) {
                cn.minerealms.ImmersiveAstra.core.station.StationDirectory.refreshAccess(player);
            }
            if (player.serverLevel() != space || !player.isAlive() || player.isRemoved() || player.isSpectator()) {
                forget(player);
            }
        }
        for (var player : List.copyOf(space.players())) {
            if (player.isAlive() && !player.isRemoved() && !player.isSpectator()) trackPlayer(space,player);
        }
    }

    private static void trackPlayer(ServerLevel space, ServerPlayer player) {
        var current = site(space,player.getX(),player.getY(),player.getZ());
        var before = previous.get(player);
        var actor = player.getUUID();
        var vehicle = player.getRootVehicle();
        boolean changed = before != null && !Objects.equals(id(before.site()),id(current));
        boolean restricted = changed && (current != null && current.area() != null
                || before.site() != null && before.site().area() != null);
        boolean rejectedCrossing = restricted && !transitionAllowed(player);
        boolean visit = current == null || current.visit(space,actor);
        if (!visit) {
            if (ElevatorRoutes.controlsPassenger(player)) {
                if (player.containerMenu != player.inventoryMenu) player.closeContainer();
                forget(player);
                return;
            }
            if (rejectedCrossing && (before.site() == null || before.site().visit(space,actor))) {
                restore(player,vehicle,before);
            } else evacuate(space,player,current);
            return;
        }
        var box = player.getBoundingBox().minmax(vehicle.getBoundingBox());
        for (var rider : vehicle.getIndirectPassengers()) box = box.minmax(rider.getBoundingBox());
        boolean outside = current != null && current.area() != null && !fits(box,current.area());
        if (rejectedCrossing || outside) {
            if (before != null && (before.site() == null || before.site().visit(space,actor))) {
                restore(player,vehicle,before);
            } else evacuate(space,player,current);
            return;
        }
        if (changed) {
            transitions.remove(player);
        }
        boolean cargo = current != null && current.cargo(actor);
        boolean engineer = current != null && current.engineer(actor);
        if (before != null && (!Objects.equals(id(before.site()),id(current))
                || before.cargo() && !cargo || before.engineer() && !engineer) && player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        previous.put(player,new SafePoint(current,cargo,engineer,vehicle,player.position(),vehicle.position()));
        if (changed) cn.minerealms.ImmersiveAstra.network.IntegrationNetwork.sendView(player);
        if (current != null && current.area() != null) warn(player,vehicle,box,current.area());
    }

    private static boolean fits(AABB box, Area area) {
        return area.containsBox(box.minX,box.minZ,box.maxX,box.maxZ);
    }

    private static void warn(ServerPlayer player, Entity vehicle, AABB box, Area area) {
        int side = area.nearestSide(box.minX,box.minZ,box.maxX,box.maxZ);
        double distance = area.distance(box.minX,box.minZ,box.maxX,box.maxZ,side);
        if (distance >= 64) return;
        if (player.tickCount % 20 == 0) {
            player.displayClientMessage(Component.translatable("immersiveastra.station.boundary",
                    Component.translatable("immersiveastra.station.boundary." + SIDES[side]),(int)Math.floor(distance)),true);
        }
        var motion = vehicle.getDeltaMovement();
        var limited = new Vec3(area.dampAxis(motion.x,box.minX,box.maxX,true),motion.y,
                area.dampAxis(motion.z,box.minZ,box.maxZ,false));
        if (!limited.equals(motion)) {
            vehicle.setDeltaMovement(limited);
            vehicle.hurtMarked = true;
        }
    }

    private static void restore(ServerPlayer player, Entity vehicle, SafePoint before) {
        if (vehicle == before.vehicle() && vehicle != player) {
            vehicle.setPos(before.vehiclePos());
            vehicle.setDeltaMovement(Vec3.ZERO);
            vehicle.fallDistance = 0;
            vehicle.hurtMarked = true;
            player.setPos(before.feet());
        } else {
            player.stopRiding();
            player.teleportTo(before.feet().x,before.feet().y,before.feet().z);
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        player.hurtMarked = true;
    }

    static void evacuatePassenger(ServerPlayer player) {
        var level = player.serverLevel();
        evacuate(level, player, site(level, player.blockPosition()));
    }

    private static void evacuate(ServerLevel space, ServerPlayer player, Site denied) {
        forget(player);
        if (player.containerMenu != player.inventoryMenu) player.closeContainer();
        if (player.isPassenger()) player.stopRiding();
        var home = StationIndex.get(space).service(player.getUUID());
        if (home != null && !home.id.equals(id(denied)) && home.orbiting("earth") && home.online) {
            Vec3 exit = StationSystems.safe(player,space,home.center);
            if (exit != null && StationSystems.breathable(space,home.center)) {
                StationSystems.move(player,exit);
                return;
            }
        }
        var ground = player.server.overworld();
        var spawn = ground.getSharedSpawnPos();
        for (var column : BlockPos.spiralAround(spawn,5,net.minecraft.core.Direction.EAST,net.minecraft.core.Direction.SOUTH)) {
            BlockPos pos = ground.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,column);
            if (!ground.getWorldBorder().isWithinBounds(pos)) continue;
            Vec3 exit = StationSystems.safe(player,ground,pos);
            if (exit == null) continue;
            player.teleportTo(ground,exit.x,exit.y,exit.z,player.getYRot(),player.getXRot());
            player.setDeltaMovement(Vec3.ZERO);
            player.fallDistance = 0;
            player.displayClientMessage(Component.translatable("astra.station.private"),false);
            break;
        }
    }
}
