package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.elevator.ElevatorTrips;
import cn.minerealms.ImmersiveAstra.freight.FreightData;
import cn.minerealms.ImmersiveAstra.lunar.LunarEVA;
import cn.minerealms.ImmersiveAstra.station.airlock.StationPressure;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = "immersiveastra")
public final class StationRiskHooks {
    private StationRiskHooks() {}

    static boolean real(ServerPlayer player) { return !(player instanceof FakePlayer) && !ElevatorTrips.assignedRider(player); }
    static boolean eva(ServerPlayer player) { return player.isCreative() || LunarEVA.protectedEntity(player); }

    static Site current(ServerPlayer player) {
        var station = StationService.current(player);
        return station == null || station.isElevator() || station.archived ? null : new Site(player.serverLevel(), station);
    }

    static Site byId(ServerLevel level, UUID id) {
        if (!level.dimension().equals(StationService.host(level.getServer()))) return null;
        var station = StationData.get(level.getServer()).station(id);
        return station == null || station.isElevator() || station.archived ? null : new Site(level, station);
    }

    static boolean hull(String block) {
        return switch (block) {
            case "immersiveastra:s0_casing", "immersiveastra:s0_rib", "immersiveastra:s0_floor",
                 "immersiveastra:s0_window", "immersiveastra:s0_shield", "immersiveastra:s0_thermal" -> true;
            default -> false;
        };
    }

    record Site(ServerLevel level, StationData.Station station) {
        UUID id() { return station.id; }
        String body() { return station.body; }
        StationRisk.State state() { return station.risk; }
        BlockPos anchor() { return station.anchor(); }
        BlockPos console() { return station.core(); }
        boolean owns(UUID player) { return station.owns(player); }
        boolean build(UUID player) { return station.canBuild(player); }
        boolean visit(UUID player) { return station.accessible(player); }
        double energy() { return station.energy; }
        void draw(int eu) { station.energy -= eu; }
        void dirty() { StationData.get(level.getServer()).setDirty(); }

        boolean operating() {
            return (station.status == StationData.Status.READY || station.status == StationData.Status.DAMAGED)
                    && station.travel == StationData.Travel.IDLE && station.expansionJob == 0 && station.cabins.job == null;
        }

        boolean incidentsReady() { return station.status == StationData.Status.READY && level.hasChunkAt(console()); }
        boolean iv() { return StationModules.formedAtPort(level, station, StationModule.ASSEMBLY); }

        boolean busy() {
            var server = level.getServer();
            return StationBerths.get(server).blocksTransfer(id()) || FreightData.get(server).stationBusy(server, id())
                    || StationService.hasCrewFlight(server, id(), null) || StationService.hasServiceFlight(server, id(), null);
        }

        boolean near(Vec3 point) {
            if (StationRisk.workArea(point, anchor().offset(2, 2, 5), 24, 15, 25)) return true;
            for (StationModule module : StationModule.values()) {
                if (module.supported(station.layout()) && station.hasDeck(module.requiredDeck())
                        && StationRisk.workArea(point, module.position(anchor(), station.layout()), 17, 12, 17)) return true;
            }
            for (var annex : station.annexes) {
                if (StationRisk.workArea(point, anchor().offset(annex.entrance().lower()), 20, 14, 20)) return true;
            }
            return false;
        }

        boolean interior(BlockPos pos) {
            if (!level.hasChunkAt(pos)) return false;
            return StationPressure.habitable(level, station, Vec3.atCenterOf(pos));
        }

        List<StationRisk.Surface> surfaces() {
            List<StationRisk.Surface> result = new ArrayList<>();
            for (StationTemplate.Cell cell : StationTemplate.cells(station)) {
                if (hull(BuiltInRegistries.BLOCK.getKey(cell.state().getBlock()).toString()))
                    result.add(new StationRisk.Surface(cell.local(), StationRisk.Material.HULL));
            }
            for (var annex : station.annexes) {
                for (StationTemplate.Cell cell : annex.blocks()) {
                    if (hull(BuiltInRegistries.BLOCK.getKey(cell.state().getBlock()).toString()))
                        result.add(new StationRisk.Surface(cell.local(), StationRisk.Material.HULL));
                }
                if (annex.design == null || !annex.operational || annex.battery == 0) continue;
                annex.design.fittings(annex.parent(), annex.roll, 0).forEach((pos, fitting) -> {
                    if (fitting == 'V') result.add(new StationRisk.Surface(pos, StationRisk.Material.ARRAY));
                });
            }
            return result;
        }
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) StationRisk.tick(event.getServer());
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
