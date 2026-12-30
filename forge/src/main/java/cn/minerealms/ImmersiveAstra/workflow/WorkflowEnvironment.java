package cn.minerealms.ImmersiveAstra.workflow;

import cn.minerealms.ImmersiveAstra.belt.vessel.VesselLasers;

import cn.minerealms.ImmersiveAstra.elevator.HeavyElevatorConstruction;
import cn.minerealms.ImmersiveAstra.freight.FreightData;
import cn.minerealms.ImmersiveAstra.freight.FreightIntegration;
import cn.minerealms.ImmersiveAstra.hv.HvFlightComputer;
import cn.minerealms.ImmersiveAstra.hv.HvProgramData;
import cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine;
import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexMachine;
import cn.minerealms.ImmersiveAstra.station.StationData;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;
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
                var block = ForgeRegistries.BLOCKS.getValue(ref.type());
                add("pad", (block == null ? ref.type().getPath() : block.getName().getString()) + " · "
                        + ref.pos().toShortString(), ref.id(), ref);
            } else if (!ref.id().equals(center) && online && EnvironmentTelemetry.source(server, controller, ref) != null) {
                var name = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(ref.type()).getName();
                add("environment", name.getString() + " · " + ref.dimension().location() + " "
                        + ref.pos().toShortString(), ref.id(), ref);
            }
        }

        int tier = machine instanceof TelemetryCenterMachine telemetry ? telemetry.workflowTier() : GTValues.EV;
        for (var station : StationData.get(server).all()) {
            if (station.archived) continue;
            if (!ledger.shares(center, station.owner) && !station.canAccessCargo(actor)) continue;
            if (station.isElevator()) {
                if (tier >= GTValues.IV && station.elevatorGround() != null) add("elevator", station.label(), station.id, station);
            } else if (station.anchor() != null) {
                add("station", station.label(), station.id, station);
            }
        }

        for (var satellite : cn.minerealms.ImmersiveAstra.hv.L10Relays.readings(server, owner -> ledger.shares(center, owner)))
            add("satellite", satellite.label(), satellite.id(), satellite);
        if (net.minecraftforge.fml.ModList.get().isLoaded("gcyr")) {
            for (var satellite : cn.minerealms.ImmersiveAstra.telemetry.TelemetrySatellites.readings(server,
                    owner -> ledger.shares(center, owner))) {
                add("satellite", satellite.label(), satellite.id(), satellite);
            }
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
            var block = world == null ? null : ForgeRegistries.BLOCKS.getKey(world.getBlockState(pos).getBlock());
            add("machine", (block == null ? "GT machine" : block.getPath()) + " 路 " + pos.toShortString(), entry.getKey(),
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
        return switch (ref.type().getPath()) {
            case "proto_launch_pad", "light_launch_pad", "medium_launch_pad", "heavy_launch_pad", "launch_complex" -> true;
            default -> false;
        };
    }

    private MetaMachine machine(TelemetryAssets.Registered ref) {
        if (ref == null) return null;
        var world = server.getLevel(ref.dimension());
        if (world == null || !world.hasChunkAt(ref.pos())
                || !ref.type().equals(ForgeRegistries.BLOCKS.getKey(world.getBlockState(ref.pos()).getBlock()))) return null;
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

    Boolean ready(String id) {
        if (machine(id) instanceof HvGroundMachine pad) {
            var ship = pad.craft();
            return pad.isFormed() && !pad.busy() && ship != null && ship.loaded()
                    && ship.computer().phase() == HvFlightComputer.Phase.PAD
                    && (pad.kind() != HvGroundMachine.Kind.LP2 || pad.pad() != null && pad.pad().mayPrepareLaunch());
        }
        if (machine(id) instanceof LaunchComplexMachine pad) {
            return pad.workflowReady();
        }
        return null;
    }

    UUID ship(String id) {
        if (machine(id) instanceof HvGroundMachine pad && pad.craft() != null) return pad.craft().getUUID();
        if (machine(id) instanceof LaunchComplexMachine pad && pad.rocket() != null) return pad.rocket().getUUID();
        var asset = asset(id);
        if (asset == null || !(asset.value instanceof TelemetryAssets.Registered ref)) return null;
        if (ref.type().getPath().equals("launch_complex")) return TelemetryAssets.get(server).trackedCraft(ref);
        UUID latest = null;
        for (var mission : HvProgramData.get(server).missions()) {
            if (mission.homeDimension.equals(ref.dimension()) && mission.site.equals(ref.pos())
                    && mission.owner.equals(ref.owner())) latest = mission.entity;
        }
        return latest;
    }

    Object lp2Reading(String id, String pin) {
        var asset = asset(id);
        if (!online || asset == null || !(asset.value instanceof TelemetryAssets.Registered ref)
                || !actor.equals(ref.owner()) || !(machine(id) instanceof HvGroundMachine pad) || pad.kind() != HvGroundMachine.Kind.LP2) return null;
        return pad.lp2Reading(actor, pin);
    }

    Object bridgeReading(String id, String pin) {
        var asset = asset(id);
        if (!online || asset == null || !(asset.value instanceof FreightData.BusView bus)) return null;
        var bridge = FreightIntegration.bridgeView(server, center, actor, bus.id());
        return bridge == null ? null : bridge.reading(pin);
    }

    String status(String id) {
        if (machine(id) instanceof HvGroundMachine pad) {
            var ship = pad.craft();
            return ship != null && ship.computer().phase() != HvFlightComputer.Phase.PAD
                    ? ship.computer().phase().name().toLowerCase(Locale.ROOT) : pad.status();
        }
        if (machine(id) instanceof LaunchComplexMachine pad && pad.rocket() != null) {
            return pad.rocket().phase().name().toLowerCase(Locale.ROOT);
        }
        var asset = asset(id);
        if (asset != null && asset.value instanceof VesselLasers.Reading laser) return laser.status();
        if (asset != null && asset.value instanceof FreightData.View route) return route.status();
        if (asset != null && asset.value instanceof StationData.Station station) return station.status.name().toLowerCase(Locale.ROOT);
        if (asset != null && asset.value instanceof cn.minerealms.ImmersiveAstra.telemetry.TelemetrySatellites.Reading satellite) return satellite.status();
        return null;
    }

    Long stock(String id, String item) {
        var asset = asset(id);
        if (asset == null || !(asset.value instanceof StationData.Station station)) return null;
        if (station.canAccessCargo(actor)) StationService.keepForWorkflow(server, station);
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
        var requested = key == null ? null : ForgeRegistries.ITEMS.getValue(key);
        if (machine == null || requested == null || asset == null || !asset.kind.equals("machine") || !canUseMachine(machine)) return null;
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
        return true;
    }

    private boolean canUseMachine(MetaMachine machine) {
        var owner = machine.getOwner();
        return owner == null || owner.isPlayerFriendly(actor) || owner.isPlayerInTeam(actor);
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
        if (asset.value instanceof StationData.Station station) {
            return switch (metric) {
                case "yard_active", "yard_done", "yard_total", "yard_missing" -> station.constructionMetric(metric);
                case "oxygen" -> (long) station.oxygen;
                case "energy" -> (long) station.energy;
                case "fuel" -> (long) station.fuel;
                case "docked" -> (long) station.docked.size();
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
        if (machine(id) instanceof HvGroundMachine pad && pad.craft() != null) {
            var ship = pad.craft();
            return switch (metric) {
                case "oxygen" -> (long) ship.oxygenLoaded();
                case "fuel" -> (long) ship.fuelLoaded();
                case "energy" -> ship.batteryLoaded();
                case "altitude" -> (long) ship.computer().altitude();
                case "ready" -> Boolean.TRUE.equals(ready(id)) ? 1L : 0L;
                default -> null;
            };
        }
        if (machine(id) instanceof LaunchComplexMachine pad && pad.rocket() != null) {
            var ship = pad.rocket();
            var state = ship.telemetry();
            boolean staged = ship.phase() == cn.minerealms.ImmersiveAstra.rocket.MissionPhase.PAD;
            return switch (metric) {
                case "oxygen" -> staged ? (long) ship.loadedOxidizer() : Math.round(ship.loadedOxidizer() * state.getDouble("Fuel"));
                case "fuel" -> staged ? (long) ship.loadedFuel() : Math.round(ship.loadedFuel() * state.getDouble("Fuel"));
                case "energy" -> staged ? ship.loadedEnergy() : Math.round(ship.loadedEnergy() * state.getDouble("Power"));
                case "altitude" -> Math.round(state.getDouble("Altitude"));
                case "ready" -> pad.workflowReady() ? 1L : 0L;
                default -> null;
            };
        }
        return null;
    }

    Boolean reached(String pad, UUID ship, String phase) {
        if (ship == null) return null;
        var asset = asset(pad);
        if (asset == null || !(asset.value instanceof TelemetryAssets.Registered ref)) return null;
        for (var mission : HvProgramData.get(server).missions()) {
            if (!mission.entity.equals(ship) || !mission.owner.equals(ref.owner())
                    || !mission.homeDimension.equals(ref.dimension()) || !mission.site.equals(ref.pos())) continue;
            return switch (phase) {
                case "lift_off" -> mission.lifted;
                case "arrived" -> mission.transfers > 0 && mission.station != null;
                case "docked" -> mission.dockedEver;
                case "departure" -> mission.leftDock;
                case "picked_up" -> mission.cargoPickedUp;
                case "signed" -> mission.cargoReceived
                        || mission.purpose == cn.minerealms.ImmersiveAstra.hv.HvMissionPurpose.CONSTRUCTION && mission.operationComplete
                        || mission.purpose == cn.minerealms.ImmersiveAstra.hv.HvMissionPurpose.FREIGHT
                        && freight.signedShipment(ship, mission.owner);
                case "recovered" -> mission.collected;
                case "orbit" -> mission.orbit;
                case "deployed" -> cn.minerealms.ImmersiveAstra.hv.L10Relays.deployed(server, ship);
                case "landed" -> mission.landed;
                case "failed" -> mission.phase.equals("FAILED");
                default -> mission.phase.equalsIgnoreCase(phase);
            };
        }
        if (machine(pad) instanceof HvGroundMachine controller && controller.craft() != null
                && controller.craft().getUUID().equals(ship)) return false;
        if (ref.type().getPath().equals("launch_complex")) {
            boolean recovered = TelemetryAssets.get(server).heavyWasRecovered(ref, ship);
            if (phase.equals("recovered")) return recovered;
            if (recovered && (phase.equals("landed") || phase.equals("lift_off"))) return true;
            var orbital = server.getLevel(StationService.host(server));
            boolean signed = cn.minerealms.ImmersiveAstra.rocket.S50Supply.signed(server, ship, ref.owner())
                    || orbital != null && assets.values().stream().anyMatch(candidate -> candidate.kind.equals("elevator")
                    && HeavyElevatorConstruction.signed(orbital, candidate.id, ref.owner(), ship));
            if (phase.equals("signed") || phase.equals("docked")) return signed;
            if (signed && (phase.equals("arrived") || phase.equals("orbit") || recovered && phase.equals("departure"))) return true;
            if (machine(pad) instanceof LaunchComplexMachine controller && controller.rocket() != null
                    && controller.rocket().getUUID().equals(ship)) {
                var rocket = controller.rocket();
                var current = rocket.phase();
                return switch (phase) {
                    case "lift_off" -> current != cn.minerealms.ImmersiveAstra.rocket.MissionPhase.PAD
                            && current != cn.minerealms.ImmersiveAstra.rocket.MissionPhase.COUNTDOWN;
                    case "arrived" -> signed || rocket.level() == orbital;
                    case "departure" -> signed && (current == cn.minerealms.ImmersiveAstra.rocket.MissionPhase.DEORBIT
                            || current == cn.minerealms.ImmersiveAstra.rocket.MissionPhase.REENTRY
                            || current == cn.minerealms.ImmersiveAstra.rocket.MissionPhase.LANDED);
                    default -> current.name().equalsIgnoreCase(phase);
                };
            }
        }
        return null;
    }

    Result command(String type, String id, String target, UUID request) {
        var asset = asset(id);
        if (asset == null || !(asset.value instanceof TelemetryAssets.Registered ref)
                || !actor.equals(ref.owner())) {
            return new Result(false, "unsupported_flight", null);
        }
        var machine = machine(id);
        UUID destination = uuid(target);
        if (machine instanceof LaunchComplexMachine heavy) {
            if (!type.equals("launch")) {
                var result = heavy.workflowGroundCommand(type, actor);
                return new Result(result.accepted(), result.status(), result.ship());
            }
            var rocket = heavy.rocket();
            var landing = asset(target);
            if (destination == null || landing == null || rocket == null) {
                return new Result(false, "unsupported_flight", null);
            }
            boolean accepted = switch (landing.kind) {
                case "elevator" -> heavy.requestElevatorCargo(actor, destination);
                case "station" -> heavy.requestStationSupply(actor, destination);
                default -> false;
            };
            return new Result(accepted, accepted ? "accepted" : "target_or_crew", rocket.getUUID());
        }
        if (!(machine instanceof HvGroundMachine pad)) return new Result(false, "unsupported_flight", null);
        if (destination != null && (asset(target) == null || !asset(target).kind.equals("station"))) {
            return new Result(false, "asset_unavailable", null);
        }
        var result = pad.workflowCommand(type.equals("fuel") ? "load" : type, actor, destination, request);
        return new Result(result.accepted(), result.status(), result.ship());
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

    record HandoffResult(String status, int moved) {}

    HandoffResult handoff(String sourceId, String targetId, String material, int amount, UUID operation) {
        var source = asset(sourceId);
        var target = asset(targetId);
        if (source == null || target == null || amount < 1) return new HandoffResult("failed", 0);
        if (!physicallyConnected(source, target, material)) return new HandoffResult("waiting", 0);
        if (source.value instanceof FreightData.BusView from && target.value instanceof FreightData.BusView to) {
            String status = freight.handoff(server, center, actor, operation, from.id(), to.id(), material, amount);
            return new HandoffResult(status.equals("accepted") ? "accepted" : status, status.equals("accepted") ? amount : 0);
        }
        var itemId = ResourceLocation.tryParse(material);
        if (itemId != null && ForgeRegistries.ITEMS.containsKey(itemId)) {
            var moved = moveItems(source, target, ForgeRegistries.ITEMS.getValue(itemId), amount);
            return moved < 0 ? new HandoffResult("waiting", 0) : new HandoffResult("accepted", moved);
        }
        if (material.startsWith("fluid:")) {
            var fluidId = ResourceLocation.tryParse(material.substring("fluid:".length()));
            var fluid = fluidId == null ? null : ForgeRegistries.FLUIDS.getValue(fluidId);
            if (fluid == null) return new HandoffResult("failed", 0);
            var moved = moveFluid(source, target, fluid, amount);
            return moved < 0 ? new HandoffResult("waiting", 0) : new HandoffResult("accepted", moved);
        }
        return new HandoffResult("failed", 0);
    }

    private record PhysicalEndpoint(ServerLevel level, BlockPos pos) {}

    private PhysicalEndpoint physicalEndpoint(Asset asset) {
        if (asset.value instanceof FreightData.BusView bus) {
            return new PhysicalEndpoint(bus.address().level(server), bus.address().pos());
        }
        if (asset.value instanceof WorkflowStore.MachineAddress machine) {
            return new PhysicalEndpoint(server.getLevel(machine.dimension()), machine.pos());
        }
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
        if (asset.value instanceof FreightData.BusView bus)
            return freight.workflowPortInventory(center, actor, bus.id());
        if (asset.kind.equals("machine")) {
            var machine = machine(asset.id.toString());
            return machine == null || !canUseMachine(machine) ? null : machine.getItemHandlerCap(null, true);
        }
        return null;
    }

    private IFluidHandler fluidHandler(Asset asset) {
        if (asset.value instanceof FreightData.BusView bus)
            return freight.workflowPortFluid(center, actor, bus.id());
        if (asset.kind.equals("machine")) {
            var machine = machine(asset.id.toString());
            return machine == null || !canUseMachine(machine) ? null : machine.getFluidHandlerCap(null, true);
        }
        return null;
    }

    private int moveItems(Asset source, Asset target, net.minecraft.world.item.Item item, int amount) {
        var from = itemHandler(source);
        var to = itemHandler(target);
        if (from == null || to == null) return 0;
        var plan = new java.util.ArrayList<ItemStack>();
        int left = amount;
        for (int slot = 0; slot < from.getSlots() && left > 0; slot++) {
            var stack = from.getStackInSlot(slot);
            if (stack.isEmpty() || !stack.is(item)) continue;
            var take = Math.min(left, stack.getCount());
            var simulated = from.extractItem(slot, take, true);
            if (!simulated.isEmpty()) {
                plan.add(simulated);
                left -= simulated.getCount();
            }
        }
        if (left > 0) return -1;
        for (var stack : plan) if (!insert(to, stack.copy(), true).isEmpty()) return -1;
        int moved = 0;
        for (var wanted : plan) {
            int need = wanted.getCount();
            for (int slot = 0; slot < from.getSlots() && need > 0; slot++) {
                var stack = from.getStackInSlot(slot);
                if (stack.isEmpty() || !stack.is(item)) continue;
                var extracted = from.extractItem(slot, Math.min(need, stack.getCount()), false);
                if (extracted.isEmpty()) continue;
                var remainder = insert(to, extracted, false);
                int accepted = extracted.getCount() - remainder.getCount();
                moved += accepted;
                need -= accepted;
                if (!remainder.isEmpty() && from instanceof net.minecraftforge.items.IItemHandlerModifiable modifiable)
                    modifiable.insertItem(slot, remainder, false);
            }
        }
        return moved;
    }

    private static ItemStack insert(IItemHandler handler, ItemStack stack, boolean simulate) {
        var remainder = stack;
        for (int slot = 0; slot < handler.getSlots() && !remainder.isEmpty(); slot++)
            remainder = handler.insertItem(slot, remainder, simulate);
        return remainder;
    }

    private int moveFluid(Asset source, Asset target, net.minecraft.world.level.material.Fluid fluid, int amount) {
        var from = fluidHandler(source);
        var to = fluidHandler(target);
        if (from == null || to == null) return 0;
        var request = new FluidStack(fluid, amount);
        var offered = from.drain(request, IFluidHandler.FluidAction.SIMULATE);
        if (offered.getAmount() < amount || to.fill(offered, IFluidHandler.FluidAction.SIMULATE) < amount) return -1;
        var drained = from.drain(request, IFluidHandler.FluidAction.EXECUTE);
        int accepted = to.fill(drained, IFluidHandler.FluidAction.EXECUTE);
        if (accepted < drained.getAmount()) return -1;
        return accepted;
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

    void cancelShipment(UUID id) {
        if (id != null) freight.cancelShipment(server, id, actor);
    }

    FreightData.ShipmentView shipment(UUID id) {
        return id == null ? null : freight.shipment(id, actor);
    }

    void keepStation(String id) {
        var asset = asset(id);
        if (asset != null && asset.value instanceof StationData.Station station
                && asset.kind.equals("station") && station.canAccessCargo(actor)) {
            StationService.keepForWorkflow(server, station);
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
        return asset != null && asset.value instanceof StationData.Station station
                && asset.kind.equals("elevator") && freight.workflowElevator(uuid(route), actor, station);
    }

    Long elevatorProgress(String id) {
        var asset = asset(id);
        if (asset == null || !(asset.value instanceof StationData.Station station) || !asset.kind.equals("elevator")) return null;
        var level = server.getLevel(StationService.host(server));
        return level == null ? null : Math.round(100 * HeavyElevatorConstruction.progress(level, station));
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
