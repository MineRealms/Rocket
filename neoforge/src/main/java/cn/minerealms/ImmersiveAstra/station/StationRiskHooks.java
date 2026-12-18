package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.freight.FreightData;
import cn.minerealms.ImmersiveAstra.lunar.LunarEVA;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@EventBusSubscriber(modid = "immersiveastra")
public final class StationRiskHooks {
    private StationRiskHooks() {}

    static boolean real(ServerPlayer player) { return !(player instanceof FakePlayer); }
    static boolean eva(ServerPlayer player) { return player.isCreative() || LunarEVA.equipped(player); }

    static Site current(ServerPlayer player) {
        var level = player.serverLevel();
        if (!SpaceRuntime.inSpace(level)) return null;
        var station = StationSystems.claimAt(level, player.blockPosition());
        if (station != null) return station.sealed ? null : new Site(level, station);
        // Legacy compact sites have no region allocation. Resolve the nearest matching physical work area.
        Site nearest = null;
        double distance = Double.MAX_VALUE;
        for (StationService candidate : StationIndex.get(level).all()) {
            if (candidate.sealed || candidate.region) continue;
            double range = player.distanceToSqr(Vec3.atCenterOf(candidate.anchor()));
            if (range >= distance || range > 135 * 135) continue;
            var site = new Site(level, candidate);
            if (!site.near(player.position())) continue;
            nearest = site;
            distance = range;
        }
        return nearest;
    }

    static Site byId(ServerLevel level, UUID id) {
        if (!SpaceRuntime.inSpace(level)) return null;
        StationService station = StationIndex.get(level).byId(id);
        return station == null || station.sealed ? null : new Site(level, station);
    }

    static boolean hull(String block) {
        return switch (block) {
            case "immersiveastra:s0_casing", "immersiveastra:s0_rib", "immersiveastra:s0_window",
                 "immersiveastra:s0_shield", "immersiveastra:s0_thermal" -> true;
            default -> false;
        };
    }

    record Site(ServerLevel level, StationService station) {
        UUID id() { return station.id; }
        String body() { return station.orbitalBody(); }
        StationRisk.State state() { return station.risk; }
        BlockPos anchor() { return station.anchor(); }
        BlockPos console() { return station.stacked() ? StationWing.anchor(station).offset(1, 1, 0) : station.core(); }
        boolean owns(UUID player) { return station.owns(player); }
        boolean build(UUID player) { return station.canBuild(player); }
        boolean visit(UUID player) { return station.visit(player); }
        double energy() { return station.energy; }
        void draw(int eu) { station.energy -= eu; }
        void dirty() { station.index.setDirty(); }

        boolean operating() { return !station.sealed && !station.orbit.moving() && station.cabins.job == null; }

        boolean incidentsReady() {
            return station.online && StationSystems.intact(level, anchor()) && (!station.stacked() || station.backbone);
        }

        boolean iv() {
            if (station.stacked()) return StationWing.has(station, StationModule.ASSEMBLY)
                    && StationMachines.at(level, station, StationModule.ASSEMBLY) != null;
            return StationModules.Bay.ASSEMBLY.active(station)
                    && StationModules.sealed(level, station, StationModules.Bay.ASSEMBLY.center(station));
        }

        boolean busy() {
            var server = level.getServer();
            return StationBerths.get(server).blocksTransfer(id()) || FreightData.get(server).stationBusy(server, id());
        }

        boolean near(Vec3 point) {
            if (StationRisk.workArea(point, anchor().offset(-4, 0, 0), 19, 12, 16)) return true;
            if (!station.stacked()) {
                for (var bay : StationModules.Bay.values())
                    if (bay.active(station) && StationRisk.workArea(point, bay.center(station), 15, 12, 15)) return true;
                return false;
            }
            BlockPos root = StationWing.anchor(station);
            if (StationRisk.workArea(point, root.offset(2, 3, 10), 18, 17, 24)) return true;
            for (StationModule module : StationModule.values()) {
                if (StationWing.has(station, module)
                        && StationRisk.workArea(point, module.position(root, StationLayout.PHASED), 17, 13, 17)) return true;
            }
            for (var annex : station.annexes) {
                if (StationRisk.workArea(point, root.offset(annex.entrance().lower()), 20, 14, 20)) return true;
            }
            return false;
        }

        boolean interior(BlockPos pos) {
            return level.hasChunkAt(pos) && (StationSystems.interior(anchor(), pos)
                    || StationWing.room(station, pos) || StationSystems.breathable(level, pos));
        }

        List<StationRisk.Surface> surfaces() {
            List<StationRisk.Surface> result = new ArrayList<>();
            for (int elevation : new int[] {0, 1, 2, 3}) {
                for (int along = -3; along <= 3; along++) {
                    for (int side : new int[] {-3, 3}) {
                        result.add(new StationRisk.Surface(new BlockPos(side, elevation, along), StationRisk.Material.HULL));
                        if (Math.abs(along) != 3)
                            result.add(new StationRisk.Surface(new BlockPos(along, elevation, side), StationRisk.Material.HULL));
                    }
                }
            }
            if (!station.stacked()) return result;
            BlockPos offset = StationWing.anchor(station).subtract(anchor());
            for (int deck = 0; deck <= station.deck; deck++) addPlan(result, StationPlan.deck(station, deck).walls(), offset);
            for (var module : StationModule.values())
                if (StationWing.has(station, module)) addPlan(result, StationPlan.MODULES.get(module).walls(), offset);
            for (var annex : station.annexes) {
                addPlan(result, annex.plan().walls(), offset);
                if (annex.design == null || !annex.operational || annex.battery == 0) continue;
                annex.design.fittings(annex.parent(), annex.roll, 0).forEach((pos, fitting) -> {
                    if (fitting == 'V') result.add(new StationRisk.Surface(offset.offset(pos), StationRisk.Material.ARRAY));
                });
            }
            return result;
        }
    }

    private static void addPlan(List<StationRisk.Surface> result, Map<BlockPos, Character> plan, BlockPos offset) {
        plan.forEach((pos, kind) -> {
            if (kind == 'V') result.add(new StationRisk.Surface(offset.offset(pos), StationRisk.Material.ARRAY));
            if (kind == 'W' || kind == 'C' || kind == 'R' || kind == 'B' || kind == 'T' || kind == 'Z')
                result.add(new StationRisk.Surface(offset.offset(pos), StationRisk.Material.HULL));
        });
    }

    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        StationRisk.tick(event.getServer());
    }

    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        StationRisk.stop(event.getServer());
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        StationRisk.commands(event.getDispatcher());
    }

    @SubscribeEvent public static void use(PlayerInteractEvent.RightClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer player && StationRisk.useDiagnostic(player, event.getPos(), event.getHand())) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }
}
