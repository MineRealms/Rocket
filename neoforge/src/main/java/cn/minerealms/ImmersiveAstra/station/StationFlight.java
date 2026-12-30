package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.hv.FlightRocket;
import cn.minerealms.ImmersiveAstra.hv.HvCargo;
import cn.minerealms.ImmersiveAstra.hv.HvMissionPurpose;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.lunar.LunarSystems;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.BlockSnapshot;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A C-20 carries its own service manifest through transfers, holds and recovery. */
public final class StationFlight {
    private StationFlight() {}
    private static final String KEY = "AstraStationService";
    public record Plan(Map<Item, Integer> items, int fuel, int oxygen, long energy) {
        public double mass() { return HvCargo.payload(items.values().stream().mapToInt(Integer::intValue).sum(), fuel, oxygen); }
    }

    public static boolean assigned(FlightRocket ship) { return ship.getPersistentData().contains(KEY, Tag.TAG_COMPOUND); }
    public static CompoundTag manifest(FlightRocket ship) { return ship.getPersistentData().getCompound(KEY); }
    public static HvMissionPurpose purpose(FlightRocket ship) {
        return switch (manifest(ship).getString("Purpose")) {
            case "CONSTRUCTION" -> HvMissionPurpose.CONSTRUCTION;
            case "SUPPLY" -> HvMissionPurpose.SUPPLY;
            case "REPAIR" -> HvMissionPurpose.REPAIR;
            default -> null;
        };
    }

    public static UUID target(FlightRocket ship) {
        var task = manifest(ship);
        return task.hasUUID("Target") ? task.getUUID("Target") : null;
    }

    public static boolean assign(FlightRocket ship, HvMissionPurpose purpose, UUID target) {
        if (assigned(ship) || ship.vehicle() != HvVehicle.C20 || ship.isFreight() || !ship.staged() || ship.isVehicle()
                || ship.hasLuggage() || ship.missionPurpose() != HvMissionPurpose.UNCREWED_TEST
                || !allowed(ship.level().getServer(), ship.owner(), purpose, target)) return false;
        var task = new CompoundTag();
        task.putString("Purpose", purpose.name());
        if (target != null) task.putUUID("Target", target);
        ship.getPersistentData().put(KEY, task);
        return true;
    }

    public static boolean allowed(MinecraftServer server, UUID actor, HvMissionPurpose purpose, UUID target) {
        var space = server.getLevel(SpaceRuntime.host());
        if (space == null || actor == null || purpose == null) return false;
        if (purpose == HvMissionPurpose.CONSTRUCTION)
            return target == null && StationIndex.get(space).count(actor) < StationIndex.LIMIT;
        var station = target == null ? null : StationSystems.byId(server, target);
        if (station == null || !station.canAccessCargo(actor) || !station.orbiting("earth")) return false;
        return purpose == HvMissionPurpose.REPAIR ? station.canBuild(actor)
                : purpose == HvMissionPurpose.SUPPLY && station.ready();
    }

    private static List<StationSystems.Tile> damaged(ServerLevel space, StationService station) {
        var missing = new ArrayList<StationSystems.Tile>();
        for (var tile : StationSystems.SHELL) {
            var pos = tile.at(station.anchor());
            var state = space.getBlockState(pos);
            if (StationSkin.matches(state, tile.block().get())) continue;
            if (!state.isAir()) return null;
            missing.add(tile);
        }
        return missing;
    }

    public static Plan plan(FlightRocket ship) {
        var server = ship.level().getServer();
        var purpose = purpose(ship);
        var target = target(ship);
        if (!allowed(server, ship.owner(), purpose, target)) return null;
        if (purpose == HvMissionPurpose.CONSTRUCTION)
            return new Plan(Map.of(StationSystems.CORE.get(), 1), 0, 0, 0);
        if (purpose == HvMissionPurpose.SUPPLY)
            return new Plan(Map.of(LunarSystems.SUPPLY_CARTRIDGE.get(), 4), HvCargo.SUPPLY_FUEL, HvCargo.SUPPLY_LOX, 1_000_000);
        var missing = damaged(server.getLevel(SpaceRuntime.host()), StationSystems.byId(server, target));
        if (missing == null || missing.isEmpty()) return null;
        Map<Item, Integer> items = new LinkedHashMap<>();
        items.put(Propulsion.SEAL.get(), 4);
        for (var tile : missing) {
            var item = tile.block().get().asItem();
            // Integral fixtures have no stand-alone item. Use the same structural frame as the core.
            items.merge(item == Items.AIR ? StationSystems.FRAME.get() : item, 1, Integer::sum);
        }
        return new Plan(items, 0, 0, 500_000);
    }

    public static boolean signed(MinecraftServer server, UUID ship, UUID owner) {
        var space = server.getLevel(SpaceRuntime.host());
        return space != null && owner != null && owner.equals(StationIndex.get(space).serviceReceipts.get(ship));
    }

    public static List<ItemStack> cargo(FlightRocket ship) {
        List<ItemStack> result = new ArrayList<>();
        for (Tag row : manifest(ship).getList("Items", Tag.TAG_COMPOUND)) {
            var stack = ItemStack.parseOptional(ship.registryAccess(), (CompoundTag)row);
            if (!stack.isEmpty()) result.add(stack);
        }
        return result;
    }

    public static void load(FlightRocket ship, List<ItemStack> items, Plan plan, String fuel) {
        var task = manifest(ship);
        var rows = new ListTag();
        for (var stack : items) if (!stack.isEmpty()) rows.add(stack.save(ship.registryAccess()));
        task.put("Items", rows);
        task.putString("Fluid", fuel);
        task.putInt("Fuel", plan.fuel);
        task.putInt("Oxygen", plan.oxygen);
        task.putLong("Power", plan.energy);
        task.putBoolean("Packed", true);
    }

    public static boolean packed(FlightRocket ship, Plan plan) {
        var task = manifest(ship);
        if (!task.getBoolean("Packed") || plan == null || task.getInt("Fuel") != plan.fuel
                || task.getInt("Oxygen") != plan.oxygen || task.getLong("Power") != plan.energy) return false;
        var items = new LinkedHashMap<Item, Integer>();
        for (var stack : cargo(ship)) items.merge(stack.getItem(), stack.getCount(), Integer::sum);
        return items.equals(plan.items);
    }

    public static void unassign(FlightRocket ship) {
        if (!manifest(ship).getBoolean("Packed")) ship.getPersistentData().remove(KEY);
    }

    public static void clear(FlightRocket ship) {
        var task = manifest(ship);
        task.remove("Packed");
        task.remove("Items");
        task.remove("Fuel");
        task.remove("Oxygen");
        task.remove("Power");
    }

    public static boolean deliver(ServerLevel space, FlightRocket ship) {
        if (!SpaceRuntime.inSpace(space) || space.getEntity(ship.getUUID()) != ship || ship.isVehicle()
                || ship.transfers() != 1 || !ship.computer().verifiedOrbit() || !ship.computer().verifiedFlight()) return false;
        var server = space.getServer();
        if (signed(server, ship.getUUID(), ship.owner())) {
            clear(ship);
            return true;
        }
        var plan = plan(ship);
        if (!packed(ship, plan)) return false;
        var index = StationIndex.get(space);
        var target = target(ship);
        var station = target == null ? null : index.byId(target);
        var actor = server.getPlayerList().getPlayer(ship.owner());
        if (station != null && (!StationBerths.get(server).moored(target, ship.getUUID(), StationBerths.Port.F1)
                || ship.distanceToSqr(StationPassengerPorts.position(station, StationBerths.Port.F1)) > 1)) return false;
        if (purpose(ship) == HvMissionPurpose.SUPPLY) {
            // The station status can lag a broken pressure boundary by a tick.
            if (StationSystems.cargoBerth(space, target, ship.owner(), false) == null) return false;
            String fluid = manifest(ship).getString("Fluid");
            var orbit = station.orbit;
            if (!StationOrbit.FUELS.contains(fluid) || orbit.fuel >= 1 && !fluid.equals(orbit.propellant)
                    || orbit.fuel + plan.fuel > StationOrbit.capacity(1) || orbit.oxidizer + plan.oxygen > StationOrbit.capacity(2)
                    || station.energy + plan.energy > station.capacity() || station.oxygen >= StationService.OXYGEN && orbit.scrubber >= 64_000)
                return false;
            station.oxygen = Math.min(StationService.OXYGEN, station.oxygen + 4000);
            orbit.scrubber = Math.min(64_000, orbit.scrubber + 4000);
            orbit.propellant = fluid;
            orbit.fuel += plan.fuel;
            orbit.oxidizer += plan.oxygen;
            station.energy += (int)plan.energy;
        } else {
            if (actor == null || actor.isSpectator() || !actor.isAlive() || !actor.mayBuild()) return false;
            if (purpose(ship) == HvMissionPurpose.CONSTRUCTION) {
                var center = index.allocate(space);
                if (center == null || !StationSystems.deploy(space, actor, index, center, "earth")) return false;
            } else if (!repair(space, actor, station)) return false;
        }
        index.serviceReceipts.put(ship.getUUID(), ship.owner());
        index.setDirty();
        clear(ship);
        return true;
    }

    private static boolean repair(ServerLevel level, ServerPlayer actor, StationService station) {
        var pieces = damaged(level, station);
        if (pieces == null || pieces.isEmpty()) return false;
        var snapshots = new ArrayList<BlockSnapshot>();
        boolean committed = false;
        try {
            for (var tile : pieces) {
                BlockPos pos = tile.at(station.anchor());
                if (!level.isEmptyBlock(pos) || !level.mayInteract(actor, pos)
                        || !level.getEntities((net.minecraft.world.entity.Entity)null, new AABB(pos), entity -> !entity.isSpectator()).isEmpty()) return false;
                snapshots.add(BlockSnapshot.create(level.dimension(), level, pos));
                if (!level.setBlock(pos, tile.block().get().defaultBlockState(), Block.UPDATE_CLIENTS)) return false;
            }
            committed = !StationGuard.placeRepair(level, actor, snapshots, station) && StationSystems.intact(level, station.anchor());
            return committed;
        } finally {
            if (!committed) for (int i = snapshots.size() - 1; i >= 0; i--) snapshots.get(i).restore(Block.UPDATE_CLIENTS);
        }
    }
}
