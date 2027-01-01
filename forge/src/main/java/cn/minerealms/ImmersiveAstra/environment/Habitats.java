package cn.minerealms.ImmersiveAstra.environment;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.core.body.BodyId;
import cn.minerealms.ImmersiveAstra.platform.forge.IntegrationService;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import cn.minerealms.ImmersiveAstra.station.airlock.StationPressure;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/** Runtime index of active installations. The block entity owns the persistent resources and state. */
@Mod.EventBusSubscriber(modid = IA.MODID)
public final class Habitats {
    public record Snapshot(UUID regionId, boolean breathable, int temperature, boolean humid, int pressure,
                           boolean active) {
        public boolean temperate() { return temperature >= 5 && temperature <= 36; }
        public boolean growing() { return breathable && temperate() && humid; }
    }

    static final Map<ServerLevel, Map<Long, List<HabitatController>>> INDEX = new IdentityHashMap<>();
    private static final Comparator<Snapshot> PREFERENCE = Comparator.comparing(Snapshot::growing)
            .thenComparing(Snapshot::breathable).thenComparing(Snapshot::temperate)
            .thenComparing(Snapshot::active).thenComparingInt(Snapshot::pressure);

    private Habitats() {}

    public static Snapshot sample(ServerLevel level, BlockPos pos) {
        var room = HabitatRooms.local(level, pos);
        if (room != null) return room;
        var local = local(level, pos);
        if (local == null) return ambient(level, pos, true);
        if (local.growing()) return local;
        var outside = ambient(level, pos, true);
        return PREFERENCE.compare(outside, local) > 0 ? outside : local;
    }

    public static Snapshot controlled(ServerLevel level, BlockPos pos) {
        var local = local(level, pos);
        return local == null ? ambient(level, pos, false) : local;
    }

    public static Snapshot local(ServerLevel level, BlockPos pos) {
        var room = HabitatRooms.local(level, pos);
        if (room != null) return room;
        var levelIndex = INDEX.get(level);
        var controllers = levelIndex == null ? null : levelIndex.get(ChunkPos.asLong(pos));
        Snapshot selected = null;
        if (controllers != null) {
            for (var controller : controllers) {
                if (controller.isRemoved() || !controller.covers(pos)) continue;
                var candidate = controller.snapshot();
                if (selected == null || PREFERENCE.compare(candidate, selected) > 0) selected = candidate;
            }
        }
        if ((selected == null || !selected.breathable())
                && cn.minerealms.ImmersiveAstra.belt.ruins.BeltRuins.oxygen(level, pos))
            return new Snapshot(null, true, 20, false, 90, true);
        return selected;
    }

    public static boolean needsProtection(ServerLevel level, BlockPos pos) {
        if (IntegrationService.serverCatalog().binding(level.dimension()) == null && PlanetClimate.expeditionAmbient(level) == null) return false;
        var outside = ambient(level, pos, false);
        return !outside.breathable() || !outside.temperate();
    }

    public record Installation(ResourceLocation dimension, BlockPos pos, Component name, Snapshot climate) {}

    public static List<Installation> installations(MinecraftServer server, Predicate<UUID> allowed) {
        var result = new ArrayList<Installation>();
        for (var level : server.getAllLevels()) {
            var chunks = INDEX.get(level);
            if (chunks == null) continue;
            var seen = java.util.Collections.newSetFromMap(new IdentityHashMap<HabitatController, Boolean>());
            chunks.values().forEach(seen::addAll);
            for (var machine : seen) {
                if (machine.isRemoved() || machine.owner() == null || !allowed.test(machine.owner())) continue;
                result.add(new Installation(level.dimension().location(), machine.getBlockPos(),
                        machine.getBlockState().getBlock().getName(), machine.snapshot()));
            }
        }
        result.sort(Comparator.comparing(Installation::dimension).thenComparing(Installation::pos));
        return result;
    }

    public static boolean isMars(ServerLevel level) {
        var binding = IntegrationService.serverCatalog().binding(level.dimension());
        return binding != null && binding.surface() && binding.body().id().equals(BodyId.MARS);
    }

    static Snapshot ambient(ServerLevel level, BlockPos pos, boolean includeStation) {
        if (includeStation && level.dimension().equals(StationService.host(level.getServer()))) {
            var station = StationData.get(level.getServer()).at(pos.getX(), pos.getZ());
            if (station != null && station.status == StationData.Status.READY && station.energy > 0
                    && station.oxygen > 0 && station.absorber > 0
                    && StationPressure.habitable(level, station, Vec3.atCenterOf(pos))) {
                return new Snapshot(null, true, 20, false, 90, true);
            }
        }
        var binding = IntegrationService.serverCatalog().binding(level.dimension());
        if (binding == null) {
            if (level.dimension().location().equals(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("gcyr", "luna")))
                return new Snapshot(null, false, -20, false, 0, false);
            var climate = PlanetClimate.expeditionAmbient(level);
            if (climate != null) return climate;
            return new Snapshot(null, true, level.dimensionType().ultraWarm() ? 45 : 20, true, 101, false);
        }
        var outside = cn.minerealms.ImmersiveAstra.environment.industry.Biosphere.climate(level, pos);
        if (outside != null) return outside;
        var body = binding.body();
        boolean safeAir = binding.surface() && body.oxygen();
        return new Snapshot(null, safeAir, (int) Math.round(body.temperature() - 273.15),
                safeAir, safeAir ? 101 : binding.surface() && body.atmosphere() ? 1 : 0, false);
    }

    static void attach(ServerLevel level, HabitatController controller) {
        var levelIndex = INDEX.computeIfAbsent(level, ignored -> new HashMap<>());
        sections(controller).forEach(chunk -> {
            var list = levelIndex.computeIfAbsent(chunk, ignored -> new ArrayList<>());
            if (!list.contains(controller)) list.add(controller);
        });
    }

    static void detach(ServerLevel level, HabitatController controller) {
        var levelIndex = INDEX.get(level);
        if (levelIndex == null) return;
        sections(controller).forEach(chunk -> {
            var list = levelIndex.get(chunk);
            if (list != null) {
                list.remove(controller);
                if (list.isEmpty()) levelIndex.remove(chunk);
            }
        });
        if (levelIndex.isEmpty()) INDEX.remove(level);
    }

    public static boolean mayModify(ServerLevel level, BlockPos pos, UUID actor) {
        var levelIndex = INDEX.get(level);
        var controllers = levelIndex == null ? null : levelIndex.get(new ChunkPos(pos).toLong());
        if (controllers == null) return true;
        for (var controller : controllers) {
            if (!controller.isRemoved() && controller.covers(pos) && !actor.equals(controller.owner())) return false;
        }
        return true;
    }

    static void distribute(ServerLevel level, HabitatController source) {
        var levelIndex = INDEX.get(level);
        if (levelIndex == null) return;
        var peers = java.util.Collections.newSetFromMap(new IdentityHashMap<HabitatController, Boolean>());
        sections(source).forEach(chunk -> {
            var at = levelIndex.get(chunk);
            if (at != null) peers.addAll(at);
        });
        peers.stream().filter(peer -> !peer.isRemoved() && source.covers(peer.getBlockPos()))
                .sorted(Comparator.comparingLong(peer -> peer.getBlockPos().asLong()))
                .forEach(source::support);
    }

    private static java.util.stream.Stream<Long> sections(HabitatController controller) {
        var pos = controller.getBlockPos();
        int range = controller.kind().radius;
        return ChunkPos.rangeClosed(new ChunkPos(pos.offset(-range, 0, -range)),
                new ChunkPos(pos.offset(range, 0, range))).map(ChunkPos::toLong);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) INDEX.remove(level);
    }
}
