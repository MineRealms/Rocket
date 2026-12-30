package cn.minerealms.ImmersiveAstra.workflow;

import cn.minerealms.ImmersiveAstra.belt.vessel.VesselLasers;

import net.minecraft.core.registries.BuiltInRegistries;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes;
import cn.minerealms.ImmersiveAstra.freight.FreightData;
import cn.minerealms.ImmersiveAstra.freight.FreightIntegration;
import cn.minerealms.ImmersiveAstra.hv.FlightRocket;
import cn.minerealms.ImmersiveAstra.launch.LaunchComplexMachine;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import cn.minerealms.ImmersiveAstra.station.StationService;
import cn.minerealms.ImmersiveAstra.telemetry.EnvironmentTelemetry;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenterMachine;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.IControllable;
import com.gregtechceu.gtceu.api.capability.IWorkable;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import com.gregtechceu.gtceu.api.pipenet.IPipeNode;
import com.gregtechceu.gtceu.common.blockentity.FluidPipeBlockEntity;
import com.gregtechceu.gtceu.common.blockentity.ItemPipeBlockEntity;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

final class WorkflowEnvironment {
    record Asset(String kind, String name, UUID id, Object value) {
        CompoundTag view() {
            var result = new CompoundTag();
            result.putString("Kind", kind);
            result.putString("Title", name);
            result.putString("Id", id.toString());
            return result;
        }
    }

    record Result(boolean accepted, String reason, UUID flight) {}

    final MinecraftServer server;
    final UUID center;
    final UUID actor;
    final boolean online;
    final Map<UUID, Asset> assets = new LinkedHashMap<>();
    private final EnumSet<WorkflowFacilities.Kind> modules;
    private final FreightData freight;
    private final TelemetryCenterMachine controller;
    private final TelemetryAssets.Registered core;

    WorkflowEnvironment(MinecraftServer server, UUID center, UUID actor) {
        this.server = server;
        this.center = center;
        this.actor = actor;
        this.freight = FreightData.get(server);
        var ledger = TelemetryAssets.get(server);
        core = ledger.registered(center);
        var level = core == null ? null : server.getLevel(core.dimension());
        var machine = machine(core);
        controller = machine instanceof TelemetryCenterMachine telemetry ? telemetry : null;
        online = controller != null && controller.isFormed() && controller.powered()
                && ledger.canView(center, actor);
        modules = level == null ? EnumSet.noneOf(WorkflowFacilities.Kind.class) : WorkflowExtension.online(level, center);
        if (!ledger.canView(center, actor)) return;

        if (controller != null) {
            add("environment", net.minecraft.network.chat.Component.translatable("astra.workflow.environment")
                    .getString() + " · " + core.pos().toShortString(), core.id(), core);
        }
        for (var ref : ledger.visible(center, actor)) {
            if (isPad(ref)) {
                var block = BuiltInRegistries.BLOCK.get(ref.type());
                add("pad", (block == null ? ref.type().getPath() : block.getName().getString()) + " · "
                        + ref.pos().toShortString(), ref.id(), ref);
            } else if (!ref.id().equals(center) && online && EnvironmentTelemetry.source(server, controller, ref) != null) {
                var name = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(ref.type()).getName();
                add("environment", name.getString() + " · " + ref.dimension().location() + " "
                        + ref.pos().toShortString(), ref.id(), ref);
            }
        }

        int tier = machine instanceof TelemetryCenterMachine telemetry ? telemetry.workflowTier() : GTValues.EV;
        for (var station : StationSystems.all(server)) {
            if (!ledger.shares(center, station.owner) && !station.canAccessCargo(actor)) continue;
            if (station.sealed || station.anchor() == null) continue;
            add("station", station.label(), station.id, station);
            // A connected 1.21 station provides two different workflow assets.
            if (tier >= GTValues.IV && ElevatorRoutes.paired(server, station)) {
                UUID elevatorId = UUID.nameUUIDFromBytes(("elevator:" + station.id)
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8));
                add("elevator", station.label(), elevatorId, station);
            }
        }

        if (tier >= GTValues.IV) {
            for (var lift : ElevatorRoutes.freightSites(server, actor::equals)) add("elevator", lift.label(), lift.id(), lift);
        }

        for (var satellite : cn.minerealms.ImmersiveAstra.telemetry.TelemetrySatellites.readings(server,
                owner -> ledger.shares(center, owner))) {
            add("satellite", satellite.label(), satellite.id(), satellite);
        }
        if (online) for (var laser : VesselLasers.dashboard(server, center, actor))
            add("laser", net.minecraft.network.chat.Component.translatable("immersiveastra.telemetry.laser")
                    .getString()+" "+laser.label(), laser.id(), laser);
        for (var route : freight.displayViews(server, owner -> ledger.shares(center, owner), actor)) {
            if (freight.workflowRouteAccess(center, route.id())) add("route", route.name(), route.id(), route);
        }
        for (var bus : freight.workflowBuses(center)) {
            if (!bus.present()) continue;
            var pos = bus.address().pos();
            var name = net.minecraft.network.chat.Component.translatable("immersiveastra.workflow.bus."
                    + (!bus.industrial().isEmpty() ? bus.industrial()
                            : (bus.sealed() ? "sealed_" : "public_") + (bus.sending() ? "send" : "receive"))).getString();
            add("bus", name + " · " + bus.address().dimension().location() + " " + pos.toShortString(), bus.workflowId(), bus);
        }
        for (var entry : WorkflowStore.get(server).endpoints(center).entrySet()) {
            var endpoint = entry.getValue();
            if (!endpoint.getBoolean("Machine") || endpoint.getBoolean("Missing")) continue;
            var dimension = ResourceLocation.tryParse(endpoint.getString("Dimension"));
            if (dimension == null) continue;
            var key = ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, dimension);
            var world = server.getLevel(key);
            var pos = BlockPos.of(endpoint.getLong("Pos"));
            var boundMachine = world == null || !world.hasChunkAt(pos) ? null : MetaMachine.getMachine(world, pos);
            var player = server.getPlayerList().getPlayer(actor);
            if (boundMachine == null || player == null
                    || !com.gregtechceu.gtceu.common.machine.owner.MachineOwner.canOpenOwnerMachine(player, boundMachine)) continue;
            var block = world == null ? null : BuiltInRegistries.BLOCK.getKey(world.getBlockState(pos).getBlock());
            add("machine", (block == null ? "GT machine" : block.getPath()) + " · " + pos.toShortString(), entry.getKey(),
                    new WorkflowStore.MachineAddress(entry.getKey(), key, pos));
        }
        if (level != null) {
            var network = SignalLinks.get(server).reachable(level, core);
            for (var entry : WorkflowStore.get(server).endpoints(center).entrySet()) {
                if (!network.contains(entry.getKey())) continue;
                var pos = net.minecraft.core.BlockPos.of(entry.getValue().getLong("Pos"));
                var endpoint = SignalEndpoint.at(level, pos, entry.getKey());
                if (endpoint instanceof WorkflowSignalPort.Port port && !port.relay()) {
                    add("signal", (port.outputMode() ? "OUT" : "IN") + " · " + pos.toShortString(), port.id(), port);
                } else if (endpoint instanceof SignalPipeCover cover) {
                    String title = net.minecraft.network.chat.Component.translatable(cover.actuator()
                            ? "item.immersiveastra.pipe_signal_gate" : "item.immersiveastra.pipe_signal_meter").getString();
                    add(cover.actuator() ? "gate" : "pipe", title + " · " + pos.toShortString()
                            + " / " + cover.attachedSide.getName(), cover.id(), cover);
                }
            }
        }
    }

    private void add(String kind, String name, UUID id, Object value) {
        assets.put(id, new Asset(kind, name, id, value));
    }

    private static boolean isPad(TelemetryAssets.Registered ref) {
        var path = ref.type().getPath();
        return path.equals("launch_complex") || path.endsWith("_launch_pad");
    }

    private MetaMachine machine(TelemetryAssets.Registered ref) {
        if (ref == null) return null;
        var world = server.getLevel(ref.dimension());
        if (world == null || !world.hasChunkAt(ref.pos())
                || !ref.type().equals(BuiltInRegistries.BLOCK.getKey(world.getBlockState(ref.pos()).getBlock()))) return null;
        return MetaMachine.getMachine(world, ref.pos());
    }

    private MetaMachine machine(String target) {
        var asset = asset(target);
        if (asset == null) return null;
        if (asset.value instanceof TelemetryAssets.Registered address) return machine(address);
        if (asset.value instanceof WorkflowStore.MachineAddress address) {
            var world = server.getLevel(address.dimension());
            return world != null && world.hasChunkAt(address.pos()) ? MetaMachine.getMachine(world, address.pos()) : null;
        }
        return null;
    }

    Asset asset(String id) {
        UUID key = uuid(id);
        return key == null ? null : assets.get(key);
    }

    static UUID uuid(String id) {
        if (id == null || id.length() != 36) return null;
        try { return UUID.fromString(id); }
        catch (IllegalArgumentException ignored) { return null; }
    }

    boolean available(WorkflowNodes.Spec spec) {
        boolean enabled = spec.capability().isEmpty()
                || spec.capability().equals("factory") && modules.contains(WorkflowFacilities.Kind.LOGISTICS)
                || modules.stream().anyMatch(kind -> kind.id.equals(spec.capability()));
        if (spec.id().startsWith("ae2_craft")) {
            enabled = enabled && assets.values().stream().anyMatch(asset -> asset.value instanceof FreightData.BusView bus
                    && FreightIntegration.craftingAvailable(server, bus.id()));
        }
        return enabled && (spec.assetKind().isEmpty()
                || assets.values().stream().anyMatch(asset -> matchesKind(spec.assetKind(), asset.kind)));
    }

    String lock(WorkflowGraph.Node node) { return lock(node, null); }

    String lock(WorkflowGraph.Node node, WorkflowGraph graph) {
        var spec = WorkflowNodes.find(node.type());
        if (spec == null) return "unknown_node";
        if (!spec.capability().isEmpty() && modules.stream().noneMatch(kind -> kind.id.equals(spec.capability()))) {
            if (!spec.capability().equals("factory") || !modules.contains(WorkflowFacilities.Kind.LOGISTICS))
                return "missing_" + spec.capability();
        }
        if (!available(spec)) return "asset_unavailable";
        for (var field : spec.parameters().entrySet()) {
            String name = field.getKey(), kind = field.getValue();
            if (graph != null && graph.input(node.id(), name) != null) continue;
            if (!java.util.Set.of("asset", "station", "location", "pad", "route", "signal", "elevator", "bus", "machine", "pipe", "gate").contains(kind)) continue;
            String value = node.text(name, "");
            var asset = asset(value);
            if (!value.isEmpty() && (asset == null || !matchesKind(kind, asset.kind))) {
                return "asset_unavailable";
            }
        }
        return null;
    }

    static boolean matchesKind(String expected, String actual) {
        return expected.equals(actual) || expected.equals("asset") || expected.equals("pipe") && actual.equals("gate")
                || expected.equals("location") && (actual.equals("station") || actual.equals("elevator"));
    }

    private FlightRocket current(String id) {
        if (machine(id) instanceof LaunchComplexMachine pad) {
            var ship = pad.craft();
            if (ship != null) return ship;
        }
        var asset = asset(id);
        if (asset == null || !(asset.value instanceof TelemetryAssets.Registered ref)) return null;
        var latest = WorkflowFlights.get(server).latest(ref);
        if (latest != null) {
            for (var level : server.getAllLevels()) {
                if (level.getEntity(latest) instanceof FlightRocket ship && !ship.isRemoved()
                        && ref.owner().equals(ship.owner())) return ship;
            }
        }
        return null;
    }

    Boolean ready(String id) {
        if (machine(id) instanceof LaunchComplexMachine pad) {
            var ship = pad.craft();
            return pad.isFormed() && !pad.busy() && ship != null && ship.loaded() && ship.staged();
        }
        var asset = asset(id);
        var ship = current(id);
        if (ship == null || asset == null || !(asset.value instanceof TelemetryAssets.Registered ref)) return null;
        var level = server.getLevel(ref.dimension());
        return level != null && ship.atPad(ref.pos())
                && cn.minerealms.ImmersiveAstra.ground.GroundSystems.ready(level, ref.pos(), ship.vehicle());
    }

    UUID ship(String id) {
        var ship = current(id);
        if (ship != null) return ship.missionId();
        var asset = asset(id);
        if (asset == null || !(asset.value instanceof TelemetryAssets.Registered ref)) return null;
        return WorkflowFlights.get(server).latest(ref);
    }

    Object lp2Reading(String id, String pin) {
        var asset = asset(id);
        if (!online || asset == null || !(asset.value instanceof TelemetryAssets.Registered ref)
                || !actor.equals(ref.owner()) || !(machine(id) instanceof LaunchComplexMachine pad) || pad.superHeavy() || pad.vehicle() != cn.minerealms.ImmersiveAstra.hv.HvVehicle.C20) return null;
        return pad.lp2Reading(actor, pin);
    }

    Object bridgeReading(String id, String pin) {
        var asset = asset(id);
        if (!online || asset == null || !(asset.value instanceof FreightData.BusView bus)) return null;
        var bridge = FreightIntegration.bridgeView(server, center, actor, bus.id());
        return bridge == null ? null : bridge.reading(pin);
    }

    String status(String id) {
        var ship = current(id);
        if (ship != null && !ship.staged()) return ship.phase().name().toLowerCase(Locale.ROOT);
        if (machine(id) instanceof LaunchComplexMachine pad) return pad.status();
        if (ship != null) return "pad";
        var asset = asset(id);
        if (asset != null && asset.value instanceof VesselLasers.Reading laser) return laser.status();
        if (asset != null && asset.value instanceof FreightData.View route) return route.status();
        if (asset != null && asset.value instanceof StationService station) return station.ready() ? "ready" : "offline";
        if (asset != null && asset.value instanceof cn.minerealms.ImmersiveAstra.telemetry.TelemetrySatellites.Reading satellite) return satellite.status();
        return null;
    }

    Long stock(String id, String item) {
        var asset = asset(id);
        if (asset == null || !(asset.value instanceof StationService station)) return null;
        if (station.canAccessCargo(actor)) keep(station);
        return freight.workflowStock(server, station, actor, item);
    }

    Long busStock(String id, String item) {
        var asset = asset(id);
        return asset != null && asset.value instanceof FreightData.BusView bus
                ? freight.workflowBusStock(center, bus.id(), item) : null;
    }

    Long machineStock(String id, String item) {
        var machine = machine(id);
        var asset = asset(id);
        var key = ResourceLocation.tryParse(item);
        var requested = key == null ? null : BuiltInRegistries.ITEM.get(key);
        if (machine == null || requested == null || requested == net.minecraft.world.item.Items.AIR
                || asset == null || !asset.kind.equals("machine") || !canUseMachine(machine)) return null;
        IItemHandler inventory = machine.getItemHandlerCap(null, true);
        long total = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            var stack = inventory.getStackInSlot(slot);
            if (!stack.isEmpty() && stack.is(requested)) total += stack.getCount();
        }
        return total;
    }

    String machineStatus(String id) {
        var machine = machine(id);
        var asset = asset(id);
        if (machine == null || asset == null || !asset.kind.equals("machine") || !canUseMachine(machine)) return null;
        if (machine instanceof IRecipeLogicMachine logic) {
            if (!logic.isWorkingEnabled()) return "suspended";
            if (logic.getRecipeLogic().isWaiting()) return "waiting";
            if (logic.isActive()) return logic.getRecipeLogic().isWorking() ? "working" : "active";
            return "idle";
        }
        if (machine instanceof IWorkable workable) return workable.isActive() ? "working" : "idle";
        return "online";
    }

    Long machineProgress(String id) {
        var machine = machine(id);
        var asset = asset(id);
        return machine instanceof IWorkable workable && asset != null && asset.kind.equals("machine") && canUseMachine(machine)
                ? (long) Math.max(0, workable.getProgress()) : null;
    }

    Long machineMaxProgress(String id) {
        var machine = machine(id);
        var asset = asset(id);
        return machine instanceof IWorkable workable && asset != null && asset.kind.equals("machine") && canUseMachine(machine)
                ? (long) Math.max(0, workable.getMaxProgress()) : null;
    }

    boolean machineControl(String id, boolean enabled) {
        var machine = machine(id);
        var asset = asset(id);
        if (machine == null || asset == null || !asset.kind.equals("machine") || !canUseMachine(machine)
                || !(machine instanceof IControllable controllable)) return false;
        controllable.setWorkingEnabled(enabled);
        machine.onChanged();
        return true;
    }

    private boolean canUseMachine(MetaMachine machine) {
        var owner = machine.getOwner();
        return owner == null || owner.isPlayerFriendly(actor) || owner.isPlayerInTeam(actor);
    }

    record HandoffResult(String status, int moved) {}

    HandoffResult handoff(String sourceId, String targetId, String material, int amount, UUID operation) {
        var source = asset(sourceId);
        var target = asset(targetId);
        if (source == null || target == null || amount < 1) return new HandoffResult("failed", 0);
        if (!physicallyConnected(source, target, material)) return new HandoffResult("waiting", 0);
        if (!(source.value instanceof FreightData.BusView from) || !(target.value instanceof FreightData.BusView to)) {
            var itemId = ResourceLocation.tryParse(material);
            var item = itemId == null ? null : BuiltInRegistries.ITEM.get(itemId);
            if (item == null || item == net.minecraft.world.item.Items.AIR) return new HandoffResult("failed", 0);
            var moved = moveItems(source, target, item, amount);
            return moved < 0 ? new HandoffResult("waiting", 0) : new HandoffResult("accepted", moved);
        }
        String status = freight.handoff(server, center, actor, operation, from.id(), to.id(), material, amount);
        return new HandoffResult(status.equals("accepted") ? "accepted" : status, status.equals("accepted") ? amount : 0);
    }

    private record PhysicalEndpoint(ServerLevel level, BlockPos pos) {}

    private PhysicalEndpoint physicalEndpoint(Asset asset) {
        if (asset.value instanceof FreightData.BusView bus)
            return new PhysicalEndpoint(bus.address().level(server), bus.address().pos());
        if (asset.value instanceof WorkflowStore.MachineAddress machine)
            return new PhysicalEndpoint(server.getLevel(machine.dimension()), machine.pos());
        return null;
    }

    private boolean physicallyConnected(Asset source, Asset target, String material) {
        var first = physicalEndpoint(source);
        var second = physicalEndpoint(target);
        if (first == null || second == null || first.level() == null || first.level() != second.level()
                || first.pos().equals(second.pos())) return false;
        Class<?> pipeType = material.startsWith("fluid:") ? FluidPipeBlockEntity.class : ItemPipeBlockEntity.class;
        var queue = new java.util.ArrayDeque<BlockPos>();
        var seen = new java.util.HashSet<BlockPos>();
        for (var side : Direction.values()) {
            var pos = first.pos().relative(side);
            if (first.level().getBlockEntity(pos) instanceof IPipeNode<?, ?> node
                    && pipeType.isInstance(node) && node.isConnected(side.getOpposite())) {
                queue.add(pos);
                seen.add(pos);
            }
        }
        int visited = 0;
        while (!queue.isEmpty() && visited++ < 2048) {
            var pos = queue.removeFirst();
            var node = first.level().getBlockEntity(pos);
            if (!(node instanceof IPipeNode<?, ?> pipe) || !pipeType.isInstance(pipe)) continue;
            for (var side : Direction.values()) {
                if (!pipe.isConnected(side)) continue;
                var next = pos.relative(side);
                if (next.equals(second.pos())) return true;
                if (!first.level().hasChunkAt(next)) continue;
                var neighbor = first.level().getBlockEntity(next);
                if (neighbor instanceof IPipeNode<?, ?> nextPipe && pipeType.isInstance(nextPipe)
                        && nextPipe.isConnected(side.getOpposite()) && seen.add(next)) queue.addLast(next);
            }
        }
        return false;
    }

    private IItemHandler itemHandler(Asset asset) {
        if (asset.value instanceof FreightData.BusView bus) return freight.workflowPortInventory(center, actor, bus.id());
        if (asset.kind.equals("machine")) {
            var machine = machine(asset.id.toString());
            return machine == null || !canUseMachine(machine) ? null : machine.getItemHandlerCap(null, true);
        }
        return null;
    }

    private int moveItems(Asset source, Asset target, net.minecraft.world.item.Item item, int amount) {
        var from = itemHandler(source);
        var to = itemHandler(target);
        if (from == null || to == null) return 0;
        int left = amount;
        for (int slot = 0; slot < from.getSlots() && left > 0; slot++) {
            var stack = from.getStackInSlot(slot);
            if (stack.isEmpty() || !stack.is(item)) continue;
            var extracted = from.extractItem(slot, Math.min(left, stack.getCount()), true);
            if (!extracted.isEmpty()) left -= extracted.getCount();
        }
        if (left > 0) return -1;
        int moved = 0;
        for (int slot = 0; slot < from.getSlots() && moved < amount; slot++) {
            var stack = from.getStackInSlot(slot);
            if (stack.isEmpty() || !stack.is(item)) continue;
            var extracted = from.extractItem(slot, Math.min(amount - moved, stack.getCount()), false);
            if (extracted.isEmpty()) continue;
            var remainder = insert(to, extracted);
            moved += extracted.getCount() - remainder.getCount();
            if (!remainder.isEmpty() && from instanceof net.neoforged.neoforge.items.IItemHandlerModifiable modifiable)
                modifiable.insertItem(slot, remainder, false);
        }
        return moved;
    }

    private static ItemStack insert(IItemHandler handler, ItemStack stack) {
        var remainder = stack;
        for (int slot = 0; slot < handler.getSlots() && !remainder.isEmpty(); slot++)
            remainder = handler.insertItem(slot, remainder, false);
        return remainder;
    }

    boolean requestAe2Craft(String busId, UUID operation, String item, int amount) {
        var asset = asset(busId);
        return asset != null && asset.value instanceof FreightData.BusView bus
                && FreightIntegration.requestCraft(server, bus.id(), actor, operation, item, amount).accepted();
    }

    String ae2CraftStatus(UUID operation) {
        var view = FreightIntegration.craftStatus(server, operation, actor);
        return view == null ? null : view.status();
    }

    private Long environmentMetric(Asset asset, String key) {
        if (!online || !controller.isFormed() || !controller.powered()) return null;
        var ledger = TelemetryAssets.get(server);
        if (!ledger.canView(center, actor) || !(controller.getLevel() instanceof ServerLevel local)
                || !core.equals(ledger.registered(local, core.pos()))) return null;
        if (asset.value instanceof TelemetryAssets.Registered ref) {
            if (!ledger.shares(center, ref.owner())) return null;
            var source = EnvironmentTelemetry.source(server, controller, ref);
            return source == null ? null : source.read(key);
        }
        if (!(asset.value instanceof WorkflowStore.MachineAddress address)) return null;
        var level = server.getLevel(address.dimension());
        if (level == null || level != controller.getLevel() && controller.workflowTier() < GTValues.LuV
                || !level.hasChunkAt(address.pos())) return null;
        var endpoint = WorkflowStore.get(server).endpoints(center).get(address.id());
        if (endpoint == null || !endpoint.getBoolean("Machine") || endpoint.getBoolean("Missing")
                || !level.dimension().location().toString().equals(endpoint.getString("Dimension"))
                || endpoint.getLong("Pos") != address.pos().asLong()
                || !WorkflowStore.stillBound(level, address.pos(), endpoint.getString("Block"), center, address.id()))
            return null;
        var target = MetaMachine.getMachine(level, address.pos());
        if (target == null || !canUseMachine(target)
                || target instanceof com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine multi
                && !multi.isFormed()) return null;
        var owner = target.getOwnerUUID();
        if (owner != null && !ledger.shares(center, owner)) return null;
        return new EnvironmentTelemetry.Source(level, address.pos(), owner == null ? core.owner() : owner).read(key);
    }

    Long metric(String id, String metric) {
        var asset = asset(id);
        if (asset == null) return null;
        if (asset.value instanceof VesselLasers.Reading laser) return laser.metric(metric);
        if (metric.startsWith("env_")) return environmentMetric(asset, metric);
        if (asset.value instanceof StationService station) {
            return switch (metric) {
                case "yard_active", "yard_done", "yard_total", "yard_missing" -> station.constructionMetric(metric);
                case "oxygen" -> (long) station.oxygen();
                case "energy" -> (long) station.energy();
                case "fuel" -> (long) station.fuel();
                case "docked" -> station.docked() ? 1L : 0L;
                default -> null;
            };
        }
        if (asset.value instanceof cn.minerealms.ImmersiveAstra.telemetry.TelemetrySatellites.Reading satellite) {
            return switch (metric) {
                case "range" -> (long) satellite.range();
                case "signals" -> satellite.signals();
                default -> null;
            };
        }
        if (asset.value instanceof FreightData.View route) {
            return switch (metric) {
                case "in_transit" -> (long) route.pending();
                case "delivered" -> route.delivered();
                case "trips" -> route.trips();
                default -> null;
            };
        }
        var ship = current(id);
        var computer = ship == null ? null : ship.telemetry();
        if (computer != null) {
            if (ship instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity rocket && rocket.staged()) {
                return switch (metric) {
                    case "oxygen" -> (long) rocket.loadedOxidizer();
                    case "fuel" -> (long) rocket.loadedFuel();
                    case "energy" -> rocket.loadedEnergy();
                    case "ready" -> Boolean.TRUE.equals(ready(id)) ? 1L : 0L;
                    case "altitude" -> 0L;
                    default -> null;
                };
            }
            var engine = ship.propulsion();
            var type = ship.vehicle();
            // The launch complex carries a different propellant load from the C-20 flight model.
            boolean heavy = ship instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
            int oxygen = heavy ? 16_000 : engine.oxygenMb(type);
            int fuel = heavy ? 10_000 : engine.fuelMb(type);
            long battery = heavy ? 2_000_000 : type.batteryEu;
            double mass = heavy ? fuel * .8 + oxygen * 1.14 : engine.propellantMass(type);
            var fraction = Math.clamp(1.0 - computer.usedPropellant() / mass, 0.0, 1.0);
            return switch (metric) {
                case "oxygen" -> Math.round(oxygen * fraction);
                case "fuel" -> Math.round(fuel * fraction);
                case "energy" -> Math.max(0L, battery - Math.round(computer.energyUsed()));
                case "altitude" -> (long) computer.altitude();
                case "ready" -> Boolean.TRUE.equals(ready(id)) ? 1L : 0L;
                default -> null;
            };
        }
        return null;
    }

    Boolean reached(String pad, UUID ship, String phase) {
        if (ship == null) return null;
        var asset = asset(pad);
        if (asset == null || !(asset.value instanceof TelemetryAssets.Registered ref)) return null;
        if (ref.type().getPath().equals("launch_complex") && phase.equals("recovered")
                && TelemetryAssets.get(server).heavyWasRecovered(ref, ship)) return true;
        var result = WorkflowFlights.get(server).reached(ref, ship, phase, freight, server);
        if (result != null) return result;
        var current = current(pad);
        return current != null && ship.equals(current.missionId()) ? Boolean.FALSE : null;
    }

    Result command(String type, String id, String target, UUID request) {
        var asset = asset(id);
        if (asset == null || !(asset.value instanceof TelemetryAssets.Registered ref)
                || !actor.equals(ref.owner()) || !(machine(id) instanceof LaunchComplexMachine pad)) {
            return new Result(false, "unsupported_flight", null);
        }
        var destination = asset(target);
        if (destination != null && destination.kind.equals("elevator") && destination.value instanceof ElevatorRoutes.FreightSite site) {
            if (!pad.superHeavy() || !type.equals("launch") || !site.independent() || !site.heavy() || !actor.equals(site.owner()))
                return new Result(false, "asset_unavailable", null);
            var rocket = pad.craft();
            boolean accepted = rocket != null && pad.requestElevatorCargo(actor, site.id());
            return new Result(accepted, accepted ? "accepted" : "target_or_crew", rocket == null ? null : rocket.missionId());
        }
        StationService station = destination != null && destination.value instanceof StationService found ? found : null;
        if (target != null && !target.isBlank() && (station == null || !station.canAccessCargo(actor)))
            return new Result(false, "asset_unavailable", null);
        var ship = pad.craft();
        if (type.startsWith("lp2_")) {
            if (destination != null && !destination.kind.equals("station")) return new Result(false, "target_unavailable", null);
            UUID receipt = pad.assembleService(type, actor, station == null ? null : station.id, request);
            return new Result(receipt != null, receipt != null ? "accepted" : pad.status(), receipt);
        }
        if (pad.superHeavy()) {
            boolean accepted = type.equals("launch") ? station != null && destination.kind.equals("station")
                    && pad.requestStationSupply(actor, station.id)
                    : pad.action(type.equals("fuel") ? "load" : type, actor);
            if (ship == null && accepted) ship = pad.craft();
            return new Result(accepted, accepted ? "accepted" : pad.status(), ship == null ? null : ship.missionId());
        }
        if (type.equals("assemble") && ship == null && station != null)
            ship = pad.assembleFreight(actor, station.id);
        if (station != null && (ship == null || !station.id.equals(ship.stationId())))
            return new Result(false, "target_or_crew", null);
        boolean accepted = type.equals("assemble") && ship != null
                ? ship.staged() && actor.equals(ship.owner())
                : pad.action(type.equals("fuel") ? "load" : type, actor);
        if (ship == null && accepted) ship = pad.craft();
        return new Result(accepted, accepted ? "accepted" : pad.status(), ship == null ? null : ship.missionId());
    }

    boolean route(String id, Boolean enabled, Integer target) {
        var asset = asset(id);
        return asset != null && asset.value instanceof FreightData.View
                && freight.workflowRoute(asset.id, actor, enabled, target);
    }

    Boolean shuttleClear(String route) {
        var asset = asset(route);
        return asset != null && asset.value instanceof FreightData.View ? freight.shuttleClear(server, asset.id, actor) : null;
    }

    boolean requestFreight(String route, UUID operation, int amount, long timeout) {
        var asset = asset(route);
        return asset != null && asset.value instanceof FreightData.View
                && freight.requestShipment(server, asset.id, actor, operation, amount, timeout);
    }

    void cancelShipment(UUID id) {
        if (id != null) freight.cancelShipment(server, id, actor);
    }

    FreightData.ShipmentView shipment(UUID id) {
        return id == null ? null : freight.shipment(id, actor);
    }

    private void keep(StationService station) {
        var space = server.getLevel(SpaceRuntime.host());
        if (space != null) station.keepForWorkflow(space);
    }

    void keepStation(String id) {
        var asset = asset(id);
        if (asset != null && asset.value instanceof StationService station
                && asset.kind.equals("station") && station.canAccessCargo(actor)) {
            keep(station);
        }
    }

    boolean assignCarrier(String route, String pad, boolean include) {
        var destination = asset(route);
        var candidate = asset(pad);
        return destination != null && destination.value instanceof FreightData.View
                && candidate != null && candidate.value instanceof TelemetryAssets.Registered ref
                && freight.workflowCarrier(server, destination.id, actor, ref.dimension(), ref.pos(), include);
    }

    boolean elevator(String id, String route) {
        var asset = asset(id);
        if (asset == null || !asset.kind.equals("elevator")) return false;
        if (asset.value instanceof ElevatorRoutes.FreightSite lift) return freight.workflowElevator(uuid(route), actor, lift);
        return asset.value instanceof StationService station && freight.workflowElevator(uuid(route), actor, station);
    }

    Long elevatorProgress(String id) {
        var asset = asset(id);
        if (asset == null || !asset.kind.equals("elevator")) return null;
        if (asset.value instanceof ElevatorRoutes.FreightSite lift) return Math.round(100 * ElevatorRoutes.freightProgress(server, lift));
        return asset.value instanceof StationService station ? Math.round(100 * ElevatorRoutes.progress(server, station)) : null;
    }

    Long pipeMetric(String id, String metric, String material) {
        var cover = pipeCover(id);
        return cover == null ? null : cover.sample(SignalPipeCover.Metric.parse(metric), material);
    }

    boolean gate(String id, boolean open) {
        var cover = pipeCover(id);
        return cover != null && cover.setGate(open);
    }

    boolean switchGate(String first, String second, boolean selectSecond) {
        var a = pipeCover(first);
        var b = pipeCover(second);
        if (a == null || b == null || a == b || !a.actuator() || !b.actuator()) return false;
        var close = selectSecond ? a : b;
        var open = selectSecond ? b : a;
        return close.setGate(false) && open.setGate(true);
    }

    private SignalPipeCover pipeCover(String id) {
        var asset = asset(id);
        if (!online || !modules.contains(WorkflowFacilities.Kind.SIGNALS)
                || asset == null || !(asset.value instanceof SignalPipeCover cover)) return null;
        var core = TelemetryAssets.get(server).registered(center);
        if (core == null) return null;
        var level = server.getLevel(core.dimension());
        return level != null && cover.registered(level, core)
                && SignalEndpoint.at(level, cover.position(), cover.id()) == cover
                && SignalLinks.get(server).reachable(level, core).contains(cover.id()) ? cover : null;
    }

    Integer signal(String id) {
        var asset = asset(id);
        return online && asset != null && asset.value instanceof WorkflowSignalPort.Port port && port.connected()
                ? port.sample() : null;
    }

    boolean emit(String id, UUID request, int value, int ticks) {
        var asset = asset(id);
        return online && modules.contains(WorkflowFacilities.Kind.SIGNALS)
                && asset != null && asset.value instanceof WorkflowSignalPort.Port port && port.emit(request, value, ticks);
    }
}
