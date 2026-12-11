package cn.minerealms.ImmersiveAstra.workflow;

import cn.minerealms.ImmersiveAstra.elevator.HeavyElevatorConstruction;
import cn.minerealms.ImmersiveAstra.freight.FreightData;
import cn.minerealms.ImmersiveAstra.hv.HvFlightComputer;
import cn.minerealms.ImmersiveAstra.hv.HvProgramData;
import cn.minerealms.ImmersiveAstra.hv.HvRocketEntity;
import cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine;
import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexMachine;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenterMachine;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.registries.ForgeRegistries;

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

    WorkflowEnvironment(MinecraftServer server, UUID center, UUID actor) {
        this.server = server;
        this.center = center;
        this.actor = actor;
        this.freight = FreightData.get(server);
        var ledger = TelemetryAssets.get(server);
        var core = ledger.registered(center);
        var level = core == null ? null : server.getLevel(core.dimension());
        var machine = machine(core);
        online = machine instanceof TelemetryCenterMachine telemetry && telemetry.isFormed() && telemetry.powered()
                && ledger.canView(center, actor);
        modules = level == null ? EnumSet.noneOf(WorkflowFacilities.Kind.class) : WorkflowExtension.online(level, center);
        if (!ledger.canView(center, actor)) return;

        for (var ref : ledger.visible(center, actor)) {
            if (isPad(ref)) {
                var block = ForgeRegistries.BLOCKS.getValue(ref.type());
                add("pad", (block == null ? ref.type().getPath() : block.getName().getString()) + " · "
                        + ref.pos().toShortString(), ref.id(), ref);
            }
        }

        int tier = machine instanceof TelemetryCenterMachine telemetry ? telemetry.workflowTier() : GTValues.EV;
        for (var station : StationData.get(server).all()) {
            if (!ledger.shares(center, station.owner) && !station.canAccessCargo(actor)) continue;
            if (station.isElevator()) {
                if (tier >= GTValues.IV && station.elevatorGround() != null) add("elevator", station.name, station.id, station);
            } else if (station.anchor() != null) {
                add("station", station.name, station.id, station);
            }
        }

        if (net.minecraftforge.fml.ModList.get().isLoaded("gcyr")) {
            for (var satellite : cn.minerealms.ImmersiveAstra.telemetry.TelemetrySatellites.readings(server,
                    owner -> ledger.shares(center, owner))) {
                add("satellite", satellite.label(), satellite.id(), satellite);
            }
        }
        for (var route : freight.views(owner -> ledger.shares(center, owner))) {
            add("route", route.name(), route.id(), route);
        }
        for (var port : WorkflowSignalPort.list(server, center)) {
            if (level != null && (!port.remote(level) || tier >= GTValues.LuV)) {
                add("signal", (port.outputMode() ? "OUT" : "IN") + " · " + port.getBlockPos().toShortString(), port.id(), port);
            }
        }
    }

    private void add(String kind, String name, UUID id, Object value) {
        assets.put(id, new Asset(kind, name, id, value));
    }

    private static boolean isPad(TelemetryAssets.Registered ref) {
        return switch (ref.type().getPath()) {
            case "proto_launch_pad", "light_launch_pad", "medium_launch_pad", "launch_complex" -> true;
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
        return asset != null && asset.value instanceof TelemetryAssets.Registered address ? machine(address) : null;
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
                || modules.stream().anyMatch(kind -> kind.id.equals(spec.capability()));
        return enabled && (spec.assetKind().isEmpty()
                || assets.values().stream().anyMatch(asset -> asset.kind.equals(spec.assetKind())));
    }

    String lock(WorkflowGraph.Node node) { return lock(node, null); }

    String lock(WorkflowGraph.Node node, WorkflowGraph graph) {
        var spec = WorkflowNodes.find(node.type());
        if (spec == null) return "unknown_node";
        if (!spec.capability().isEmpty() && modules.stream().noneMatch(kind -> kind.id.equals(spec.capability()))) {
            return "missing_" + spec.capability();
        }
        if (!available(spec)) return "asset_unavailable";
        for (var field : spec.parameters().entrySet()) {
            String name = field.getKey(), kind = field.getValue();
            if (graph != null && graph.input(node.id(), name) != null) continue;
            if (!java.util.Set.of("asset", "station", "location", "pad", "route", "signal", "elevator").contains(kind)) continue;
            String value = node.text(name, "");
            var asset = asset(value);
            if (!value.isEmpty() && (asset == null || !kind.equals("asset") && !asset.kind.equals(kind)
                    && !(kind.equals("location") && (asset.kind.equals("station") || asset.kind.equals("elevator"))))) {
                return "asset_unavailable";
            }
        }
        return null;
    }

    Boolean ready(String id) {
        if (machine(id) instanceof HvGroundMachine pad) {
            var ship = pad.craft();
            return pad.isFormed() && !pad.busy() && ship != null && ship.loaded()
                    && ship.computer().phase() == HvFlightComputer.Phase.PAD
                    && (pad.kind() != HvGroundMachine.Kind.LP2 || pad.pad() != null && pad.pad().mayPrepareLaunch());
        }
        if (machine(id) instanceof LaunchComplexMachine pad) {
            var ship = pad.rocket();
            return pad.commissioned() && ship != null && ship.groundLoaded()
                    && ship.phase() == cn.minerealms.ImmersiveAstra.rocket.MissionPhase.PAD;
        }
        return null;
    }

    UUID ship(String id) {
        if (machine(id) instanceof HvGroundMachine pad && pad.craft() != null) return pad.craft().getUUID();
        if (machine(id) instanceof LaunchComplexMachine pad && pad.rocket() != null) return pad.rocket().getUUID();
        var asset = asset(id);
        if (asset == null || !(asset.value instanceof TelemetryAssets.Registered ref)) return null;
        UUID latest = null;
        for (var mission : HvProgramData.get(server).missions()) {
            if (mission.homeDimension.equals(ref.dimension()) && mission.site.equals(ref.pos())
                    && mission.owner.equals(ref.owner())) latest = mission.entity;
        }
        return latest;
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
        if (asset != null && asset.value instanceof FreightData.View route) return route.status();
        if (asset != null && asset.value instanceof StationData.Station station) return station.status.name().toLowerCase(Locale.ROOT);
        if (asset != null && asset.value instanceof cn.minerealms.ImmersiveAstra.telemetry.TelemetrySatellites.Reading satellite) return satellite.status();
        return null;
    }

    Long stock(String id, String item) {
        var asset = asset(id);
        return asset != null && asset.value instanceof StationData.Station station
                ? freight.workflowStock(server, station, actor, item) : null;
    }

    Long metric(String id, String metric) {
        var asset = asset(id);
        if (asset == null) return null;
        if (asset.value instanceof StationData.Station station) {
            return switch (metric) {
                case "oxygen" -> (long) station.oxygen;
                case "energy" -> (long) station.energy;
                case "fuel" -> (long) station.fuel;
                case "docked" -> (long) station.docked.size();
                default -> null;
            };
        }
        if (asset.value instanceof cn.minerealms.ImmersiveAstra.telemetry.TelemetrySatellites.Reading satellite) {
            return metric.equals("range") ? (long) satellite.range() : null;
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
                case "signed" -> mission.operationComplete && mission.purpose == cn.minerealms.ImmersiveAstra.hv.HvMissionPurpose.FREIGHT;
                case "recovered" -> mission.collected;
                case "orbit" -> mission.orbit;
                case "landed" -> mission.landed;
                case "failed" -> mission.phase.equals("FAILED");
                default -> mission.phase.equalsIgnoreCase(phase);
            };
        }
        if (machine(pad) instanceof HvGroundMachine controller && controller.craft() != null
                && controller.craft().getUUID().equals(ship)) return false;
        if (ref.type().getPath().equals("launch_complex")) {
            var orbital = server.getLevel(StationService.host(server));
            boolean signed = orbital != null && assets.values().stream().anyMatch(candidate -> candidate.kind.equals("elevator")
                    && HeavyElevatorConstruction.signed(orbital, candidate.id, ref.owner(), ship));
            if (phase.equals("signed") || phase.equals("docked")) return signed;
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
            var rocket = heavy.rocket();
            if (!type.equals("launch") || destination == null || asset(target) == null
                    || !asset(target).kind.equals("elevator") || rocket == null) {
                return new Result(false, "unsupported_flight", null);
            }
            boolean accepted = heavy.requestElevatorCargo(actor, destination);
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

    boolean requestFreight(String route, UUID operation, int amount, long timeout) {
        var asset = asset(route);
        return asset != null && asset.value instanceof FreightData.View
                && freight.requestShipment(server, asset.id, actor, operation, amount, timeout);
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

    Integer signal(String id) {
        var asset = asset(id);
        return asset != null && asset.value instanceof WorkflowSignalPort.Port port ? port.sample() : null;
    }

    boolean emit(String id, UUID request, int value, int ticks) {
        var asset = asset(id);
        return asset != null && asset.value instanceof WorkflowSignalPort.Port port && port.emit(request, value, ticks);
    }
}
