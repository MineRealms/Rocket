package cn.minerealms.ImmersiveAstra.telemetry;

import cn.minerealms.ImmersiveAstra.hv.HvRocketEntity;

import cn.minerealms.ImmersiveAstra.ui.FlightProcedure;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.hv.HvProgramData;
import cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine;
import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexMachine;
import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import cn.minerealms.ImmersiveAstra.station.StationData;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class TelemetryAssets extends SavedData {
    record Address(ResourceKey<Level> dimension, BlockPos pos) {
        static Address at(ServerLevel level, BlockPos pos) { return new Address(level.dimension(), pos.immutable()); }

        CompoundTag write() {
            var data = new CompoundTag();
            data.putString("Dimension", dimension.location().toString());
            data.putLong("Pos", pos.asLong());
            return data;
        }

        static Address read(CompoundTag data) {
            var dimension = ResourceLocation.tryParse(data.getString("Dimension"));
            return dimension == null || !data.contains("Pos", Tag.TAG_LONG) ? null
                    : new Address(ResourceKey.create(Registries.DIMENSION, dimension), BlockPos.of(data.getLong("Pos")));
        }
    }

    static final class Asset {
        final UUID id;
        final UUID owner;
        final ResourceLocation type;
        boolean team;
        UUID craft;
        UUID lastFlight;
        final java.util.Set<UUID> recoveredCraft = new java.util.HashSet<>();
        double lastElapsed;
        UUID focus;
        Asset(UUID id, UUID owner, ResourceLocation type) { this.id = id; this.owner = owner; this.type = type; }
    }

    private static final UUID UNOWNED = new UUID(0, 0);
    private static final ResourceLocation CENTER = TelemetryCenter.id("telemetry_center");

    public record Registered(UUID id, UUID owner, ResourceLocation type, ResourceKey<Level> dimension, BlockPos pos) {}

    public static boolean centerType(ResourceLocation type) {
        return CENTER.equals(type) || TelemetryCenter.id("telemetry_core").equals(type);
    }

    public Registered registered(ServerLevel level, BlockPos pos) {
        var address = Address.at(level, pos);
        var asset = assets.get(address);
        return asset == null ? null : reference(address, asset);
    }

    public java.util.List<Registered> boardCenters(UUID viewer) {
        return assets.entrySet().stream().filter(e -> mayView(e.getValue(), viewer))
                .map(e -> reference(e.getKey(), e.getValue()))
                .sorted(java.util.Comparator.comparing(Registered::id)).toList();
    }

    public Registered registered(UUID id) {
        return assets.entrySet().stream().filter(entry -> entry.getValue().id.equals(id))
                .map(entry -> reference(entry.getKey(), entry.getValue())).findFirst().orElse(null);
    }

    public java.util.List<Registered> visible(UUID centerId, UUID viewer) {
        var center = assets.values().stream().filter(asset -> asset.id.equals(centerId)).findFirst().orElse(null);
        if (!mayView(center, viewer)) return java.util.List.of();
        return assets.entrySet().stream()
                .filter(entry -> entry.getValue().owner.equals(center.owner)
                        || center.team && TelemetryTeams.sameTeam(center.owner, entry.getValue().owner))
                .map(entry -> reference(entry.getKey(), entry.getValue())).toList();
    }

    public boolean canView(UUID center, UUID actor) {
        return assets.values().stream().anyMatch(asset -> asset.id.equals(center) && mayView(asset, actor));
    }

    public boolean shares(UUID center, UUID owner) {
        return assets.values().stream().anyMatch(asset -> asset.id.equals(center)
                && (asset.owner.equals(owner) || asset.team && TelemetryTeams.sameTeam(asset.owner, owner)));
    }

    private static Registered reference(Address address, Asset asset) {
        return new Registered(asset.id, asset.owner, asset.type, address.dimension, address.pos);
    }
    private static final Map<String, Integer> SORT = Map.of("pad", 0, "flight", 1, "station", 2, "lane", 3,
            "satellite", 4, "ground", 5, "habitat", 6, "freight", 7);
    private final Map<Address, Asset> assets = new LinkedHashMap<>();

    public static TelemetryAssets get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TelemetryAssets::load, TelemetryAssets::new,
                "immersiveastra_telemetry_assets");
    }

    static ResourceLocation trackable(MetaMachine machine) {
        if (machine == null) return null;
        var id = ForgeRegistries.BLOCKS.getKey(machine.getDefinition().getBlock());
        if (machine instanceof TelemetryCenterMachine || machine instanceof LaunchComplexMachine
                || machine instanceof HvGroundMachine hv && switch (hv.kind()) {
                    case LP0, LP1, LP2, LP3, TEST, TELEMETRY, SOLAR -> true;
                    default -> false;
                }) return id;
        if (id == null || !id.getNamespace().equals(IA.MODID)) return null;
        return switch (id.getPath()) {
            case "space_elevator_ground_terminal", "heavy_space_elevator_ground_terminal", "return_dock", "heavy_return_dock",
                    "workflow_flight", "workflow_logistics", "workflow_signals" -> id;
            default -> null;
        };
    }

    @SubscribeEvent(priority = EventPriority.MONITOR)
    public static void placed(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer
                || !(event.getLevel() instanceof ServerLevel level) || !ModList.get().isLoaded("gtceu")) return;
        var pos = event.getPos();
        var type = trackable(MetaMachine.getMachine(level, pos));
        if (type == null || !event.getPlacedBlock().is(ForgeRegistries.BLOCKS.getValue(type))) return;
        var data = get(level.getServer());
        var address = Address.at(level, pos);
        var previous = data.assets.get(address);
        if (centerType(type) && previous != null && previous.type.equals(type) && previous.owner.equals(player.getUUID())) {
            // Rebuilding an owned core at its original address preserves the warehouse and workflow bindings.
            return;
        }
        data.assets.put(address, new Asset(UUID.randomUUID(), player.getUUID(), type));
        data.setDirty();
    }

    public static void heavyAssembled(ServerLevel level, BlockPos controller, UUID craft) {
        var data = get(level.getServer());
        var asset = data.assets.get(Address.at(level, controller));
        if (asset != null && TelemetryCenter.id("launch_complex").equals(asset.type)) {
            asset.craft = craft;
            data.setDirty();
        }
    }

    public static void heavyRecovered(ServerLevel level, BlockPos controller, RocketEntity rocket) {
        var data = get(level.getServer());
        var asset = data.assets.get(Address.at(level, controller));
        if (asset == null || !rocket.getUUID().equals(asset.craft)) return;
        asset.lastFlight = rocket.flightId();
        asset.recoveredCraft.add(rocket.getUUID());
        asset.lastElapsed = rocket.telemetry().getInt("MissionTicks") / 20.0;
        data.setDirty();
    }

    public boolean heavyWasRecovered(Registered pad, UUID craft) {
        var asset = assets.get(new Address(pad.dimension(), pad.pos()));
        return asset != null && asset.id.equals(pad.id()) && asset.owner.equals(pad.owner())
                && asset.recoveredCraft.contains(craft);
    }

    public UUID trackedCraft(Registered pad) {
        var asset = assets.get(new Address(pad.dimension(), pad.pos()));
        return asset != null && asset.id.equals(pad.id()) ? asset.craft : null;
    }

    Asset at(Address address) { return assets.get(address); }
    public static boolean controls(ServerLevel level, BlockPos pos, UUID player) {
        var storage = get(level.getServer());
        var address = Address.at(level, pos);
        var asset = storage.assets.get(address);
        if (asset != null) return asset.owner.equals(player);
        return HvProgramData.get(level.getServer()).missions().stream().anyMatch(mission ->
                player.equals(mission.owner) && mission.homeDimension.equals(level.dimension()) && pos.equals(mission.site));
    }
    public static boolean freightTeamsAvailable() { return TelemetryTeams.available(); }
    public static boolean freightTeam(UUID owner, UUID actor) { return TelemetryTeams.sameTeam(owner, actor); }
    static boolean mayView(Asset center, UUID viewer) {
        return center != null && centerType(center.type)
                && (center.owner.equals(viewer) || center.team && TelemetryTeams.sameTeam(viewer, center.owner));
    }

    boolean claim(ServerPlayer player, BlockPos pos, ResourceLocation type) {
        var address = Address.at(player.serverLevel(), pos);
        var current = assets.get(address);
        if (current != null) return current.owner.equals(player.getUUID()) && current.type.equals(type);
        var playerId = player.getUUID();
        boolean verified = HvProgramData.get(player.server).missions().stream()
                .anyMatch(mission -> playerId.equals(mission.owner) && mission.homeDimension.equals(address.dimension)
                        && mission.site.equals(pos));
        if (!player.hasPermissions(2) && !verified) return false;
        assets.put(address, new Asset(UUID.randomUUID(), playerId, type));
        setDirty();
        return true;
    }

    void share(Asset center, UUID actor) {
        if (center.owner.equals(actor) && (center.team || TelemetryTeams.available())) {
            center.team = !center.team;
            setDirty();
        }
    }

    record Row(String category, Component label, Component status) {}
    record Task(UUID id, String name, String phase, double elapsed, double altitude, double peak, double propellant,
                ResourceLocation dimension, String failure, FlightProcedure procedure) {
        Component phaseLabel() {
            return phase.equals("RECOVERED") ? Component.translatable("ia.outreach.flight.recovered")
                    : flightPhase(phase, name.equals("S-50"));
        }
        Component failureLabel() {
            return Component.translatableWithFallback("ia.outreach.failure." + failure, failure);
        }
        Component height() {
            if (Double.isFinite(altitude)) return Component.translatable("immersiveastra.telemetry.altitude", (long)altitude);
            if (Double.isFinite(peak)) return Component.translatable("immersiveastra.telemetry.peak", (long)peak);
            return status("height_unavailable");
        }
    }

    java.util.List<Task> tasks(MinecraftServer server, Asset center, UUID viewer) {
        if (!mayView(center, viewer)) return java.util.List.of();
        var result = new ArrayList<Task>();
        var membership = new HashMap<UUID, Boolean>();
        java.util.function.Predicate<UUID> allowed = owner -> membership.computeIfAbsent(owner,
                id -> center.owner.equals(id) || center.team && TelemetryTeams.sameTeam(viewer, id));
        for (var mission : HvProgramData.get(server).missions()) {
            if (allowed.test(mission.owner)) {
                var world = server.getLevel(mission.dimension);
                var rocket = world != null && world.getEntity(mission.entity) instanceof HvRocketEntity found ? found : null;
                double altitude = rocket == null ? Double.NaN : rocket.computer().altitude();
                result.add(new Task(mission.id, mission.vehicle.display, mission.phase, mission.elapsed, altitude, mission.peak,
                        mission.used, mission.dimension.location(), mission.failure,
                        FlightProcedure.forMission(mission, rocket != null && rocket.loaded(), "", rocket != null && rocket.docked())));
            }
        }
        var seen = new HashSet<UUID>();
        for (var entry : assets.entrySet()) {
            var asset = entry.getValue();
            if (asset.lastFlight != null && allowed.test(asset.owner)) result.add(new Task(asset.lastFlight, "S-50",
                    "RECOVERED", asset.lastElapsed, 0, Double.NaN, -1, entry.getKey().dimension().location(), "",
                    FlightProcedure.heavy("LANDED", true, true, "").recovered()));
            if (asset.craft == null || !seen.add(asset.craft) || !allowed.test(asset.owner)) continue;
            for (var world : server.getAllLevels()) {
                if (!(world.getEntity(asset.craft) instanceof RocketEntity rocket)) continue;
                var flight = rocket.telemetry();
                double altitude = flight.getBoolean("NavigationValid") ? flight.getDouble("Altitude")
                        : flight.getBoolean("RadarValid") ? flight.getDouble("RadarAltitude") : Double.NaN;
                result.add(new Task(rocket.flightId(), "S-50", rocket.phase().name(),
                        flight.getInt("MissionTicks") / 20.0, altitude, Double.NaN, -1, world.dimension().location(), "", FlightProcedure.heavy(rocket.phase().name(), true, rocket.groundLoaded(), "")));
                break;
            }
        }
        java.util.Collections.reverse(result);
        return result;
    }

    static Task focused(Asset center, java.util.List<Task> tasks) {
        if (tasks.isEmpty()) return null;
        return tasks.stream().filter(task -> task.id.equals(center.focus)).findFirst().orElse(tasks.get(0));
    }

    void select(MinecraftServer server, Asset center, UUID actor, int step) {
        if (!center.owner.equals(actor)) return;
        var tasks = tasks(server, center, actor);
        var current = focused(center, tasks);
        if (current != null) {
            center.focus = tasks.get(Math.floorMod(tasks.indexOf(current) + step, tasks.size())).id;
            setDirty();
        }
    }

    java.util.List<Row> rows(MinecraftServer server, Asset center, UUID viewer) {
        if (!mayView(center, viewer)) return java.util.List.of();
        var rows = new ArrayList<Row>();
        var core = registered(center.id);
        if (core != null) {
            var level = server.getLevel(core.dimension());
            if (level != null && level.hasChunkAt(core.pos())
                    && MetaMachine.getMachine(level, core.pos()) instanceof TelemetryCenterMachine machine) {
                var source = EnvironmentTelemetry.source(server, machine, core);
                if (source != null) {
                    for (var line : EnvironmentTelemetry.summary(source))
                        rows.add(new Row("ground", status("environment"), line));
                }
            }
        }
        var seenPads = new HashSet<Address>();
        var stale = new ArrayList<Address>();
        var resolved = new HashMap<UUID, Boolean>();
        java.util.function.Predicate<UUID> allowed = owner -> owner != null && !owner.equals(UNOWNED)
                && resolved.computeIfAbsent(owner, id -> center.owner.equals(id)
                || center.team && TelemetryTeams.sameTeam(viewer, id));
        for (var entry : assets.entrySet()) {
            var address = entry.getKey();
            var asset = entry.getValue();
            if (!allowed.test(asset.owner) || centerType(asset.type)) continue;
            var level = server.getLevel(address.dimension);
            boolean loaded = level != null && level.hasChunkAt(address.pos);
            var block = ForgeRegistries.BLOCKS.getValue(asset.type);
            if (loaded && (block == null || !level.getBlockState(address.pos).is(block))) {
                stale.add(address);
                continue;
            }
            var machine = loaded ? MetaMachine.getMachine(level, address.pos) : null;
            boolean formed = machine instanceof com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine ctrl
                    && ctrl.isFormed();
            boolean pad = switch (asset.type.getPath()) {
                case "proto_launch_pad", "light_launch_pad", "medium_launch_pad", "heavy_launch_pad", "launch_complex" -> true;
                default -> false;
            };
            if (pad) seenPads.add(address);
            rows.add(new Row(pad ? "pad" : "ground", located(block == null ? Component.literal(asset.type.toString())
                    : block.getName(), address), status(loaded ? formed ? "formed" : "incomplete" : "offline")));
            if (asset.craft != null) {
                for (var world : server.getAllLevels()) {
                    if (world.getEntity(asset.craft) instanceof RocketEntity rocket) {
                        rows.add(new Row("flight", Component.literal("S-50"), flightPhase(rocket.phase().name(), true)));
                        break;
                    }
                }
            }
        }
        if (!stale.isEmpty()) {
            stale.forEach(assets::remove);
            setDirty();
        }
        for (var mission : HvProgramData.get(server).missions()) {
            if (!allowed.test(mission.owner)) continue;
            var history = new Address(mission.homeDimension, mission.site);
            var world = server.getLevel(history.dimension);
            if (seenPads.add(history) && !assets.containsKey(history) && world != null && world.hasChunkAt(history.pos)
                    && MetaMachine.getMachine(world, history.pos) instanceof HvGroundMachine pad && pad.isFormed()) {
                rows.add(new Row("pad", located(Component.literal(mission.vehicle.display), history), status("formed")));
            }
            if (mission.active || mission.landed && !mission.collected) {
                rows.add(new Row("flight", Component.literal(mission.vehicle.display + " · " + mission.id.toString().substring(0, 8)),
                        flightPhase(mission.phase, false)));
            }
        }
        for (var station : StationData.get(server).all()) {
            if (station.archived) continue;
            if (!allowed.test(station.owner) || station.isElevator() && station.elevatorGround() == null) continue;
            var stationState = Component.translatable("immersiveastra.station.status." + station.status.name().toLowerCase(java.util.Locale.ROOT));
            var label = station.isElevator() ? station.displayLabel() : Component.translatable(
                    "immersiveastra.telemetry.station_resources", station.displayLabel(), (long)station.energy, (int)station.oxygen);
            rows.add(new Row("station", label, stationState));
            if (station.isElevator() && station.status == StationData.Status.READY) {
                for (var lane : cn.minerealms.ImmersiveAstra.elevator.ElevatorTrips.get(server).snapshot(station)) {
                    boolean ground = lane.departure() == cn.minerealms.ImmersiveAstra.elevator.ElevatorTrips.Dock.GROUND;
                    var state = lane.remaining() > 0 ? ground ? "ascending" : "descending"
                            : ground ? "ground_dock" : "orbital_dock";
                    rows.add(new Row("lane", Component.translatable("immersiveastra.telemetry.lane_number", station.displayLabel(), lane.lane() + 1),
                            lane.remaining() > 0 ? Component.translatable("immersiveastra.telemetry.lane_eta",
                                    status(state), (lane.remaining() + 19) / 20) : status(state)));
                }
            }
        }
        for (var satellite : cn.minerealms.ImmersiveAstra.hv.L10Relays.readings(server, allowed))
            rows.add(new Row("satellite", Component.literal(satellite.label()), Component.translatable(
                    "immersiveastra.l10.reading", status(satellite.status()), satellite.signals())));
        if (ModList.get().isLoaded("gcyr")) TelemetrySatellites.append(server, allowed, rows);
        for (var probe : WhiteboardProbe.activeProbes(server, allowed))
            rows.add(new Row("satellite", probe.label(), Component.translatable(
                    "immersiveastra.telemetry.probe_irradiance", Math.round(probe.irradiance()))));

        for (var freight : cn.minerealms.ImmersiveAstra.freight.FreightData.get(server).displayViews(server, allowed, viewer)) {
            rows.add(new Row("freight", Component.literal(freight.name()), Component.translatable(
                    "immersiveastra.freight.telemetry", Component.translatable("immersiveastra.freight.state." + freight.status()),
                    freight.pending(), freight.delivered())));
        }
        for (var habitat : cn.minerealms.ImmersiveAstra.environment.Habitats.installations(server, allowed)) {
            var climate = habitat.climate();
            rows.add(new Row("habitat", Component.translatable("immersiveastra.telemetry.located", habitat.name(),
                    habitat.dimension(), habitat.pos().toShortString()),
                    Component.translatable("immersiveastra.habitat.climate", climate.pressure(), climate.temperature(),
                            Component.translatable(climate.humid() ? "immersiveastra.habitat.wet" : "immersiveastra.habitat.dry"))));
        }
        rows.sort(java.util.Comparator.comparingInt(row -> SORT.getOrDefault(row.category, 99)));
        return rows;
    }

    private static Component located(Component name, Address address) {
        return Component.translatable("immersiveastra.telemetry.located", name, address.dimension.location(),
                address.pos.toShortString());
    }

    private static Component flightPhase(String phase, boolean heavy) {
        String prefix = heavy ? "immersiveastra.phase." : "immersiveastra.lunar.flight.phase.";
        return Component.translatableWithFallback(prefix + phase.toLowerCase(java.util.Locale.ROOT), phase);
    }

    static net.minecraft.network.chat.MutableComponent status(String name) {
        return Component.translatable("immersiveastra.telemetry." + name);
    }

    private static TelemetryAssets load(CompoundTag root) {
        var storage = new TelemetryAssets();
        for (var stored : root.getList("Assets", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) stored;
            var address = Address.read(row);
            var type = ResourceLocation.tryParse(row.getString("Type"));
            if (address == null || type == null || !row.hasUUID("Id") || !row.hasUUID("Owner")) continue;
            var asset = new Asset(row.getUUID("Id"), row.getUUID("Owner"), type);
            asset.team = row.getBoolean("Team");
            asset.lastFlight = row.hasUUID("LastFlight") ? row.getUUID("LastFlight") : null;
            asset.lastElapsed = row.getDouble("LastElapsed");
            asset.craft = row.hasUUID("Craft") ? row.getUUID("Craft") : null;
            for (var recovered : row.getList("RecoveredCraft", Tag.TAG_INT_ARRAY)) asset.recoveredCraft.add(net.minecraft.nbt.NbtUtils.loadUUID(recovered));
            asset.focus = row.hasUUID("Focus") ? row.getUUID("Focus") : null;
            storage.assets.put(address, asset);
        }
        return storage;
    }

    @Override public CompoundTag save(CompoundTag root) {
        var rows = new ListTag();
        assets.forEach((address, asset) -> {
            var row = address.write();
            row.putString("Type", asset.type.toString());
            row.putUUID("Id", asset.id);
            row.putUUID("Owner", asset.owner);
            row.putBoolean("Team", asset.team);
            if (asset.craft != null) row.putUUID("Craft", asset.craft);
            if (asset.lastFlight != null) {
                row.putUUID("LastFlight", asset.lastFlight);
                row.putDouble("LastElapsed", asset.lastElapsed);
            }
            if (!asset.recoveredCraft.isEmpty()) {
                var recovered = new ListTag();
                asset.recoveredCraft.forEach(craft -> recovered.add(net.minecraft.nbt.NbtUtils.createUUID(craft)));
                row.put("RecoveredCraft", recovered);
            }
            if (asset.focus != null) row.putUUID("Focus", asset.focus);
            rows.add(row);
        });
        root.put("Assets", rows);
        return root;
    }
}
