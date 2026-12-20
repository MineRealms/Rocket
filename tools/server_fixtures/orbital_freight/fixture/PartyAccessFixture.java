package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.hv.HvEntities;
import cn.minerealms.ImmersiveAstra.hv.HvMissionPurpose;
import cn.minerealms.ImmersiveAstra.hv.HvRocketEntity;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.station.StationBerths;
import cn.minerealms.ImmersiveAstra.station.StationBlocks;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationPassengerPorts;
import cn.minerealms.ImmersiveAstra.station.StationService;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Uses the real optional FTB provider and the station's production selection and berth APIs. */
@Mod.EventBusSubscriber(modid = IA.MODID)
public final class PartyAccessFixture {
    private static final String API = "dev.ftb.mods.ftbteams.api.FTBTeamsAPI";
    private static final BlockPos PAD = new BlockPos(112, 81, 144);
    private static boolean finished;

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (finished || event.phase != TickEvent.Phase.END || event.getServer().getTickCount() < 45
                || !"accessparty".equals(System.getProperty("astra.access.stage"))) return;
        var server = event.getServer();
        finished = true;
        try {
            run(server);
            LogUtils.getLogger().info("ASTRA PARTY ACCESS PASS real FTB leave, per-station role checks, two teams and three berth contenders");
        } catch (Throwable error) {
            LogUtils.getLogger().error("ASTRA PARTY ACCESS FAIL", error);
        }
        server.halt(false);
    }

    private static void run(MinecraftServer server) throws ReflectiveOperationException {
        check(ModList.get().isLoaded("ftbteams"), "accessparty requires the supported FTB Teams runtime");
        var ground = server.overworld();
        var orbit = server.getLevel(StationService.host(server));
        check(orbit != null, "orbit dimension present");
        var captain = AccessFixturePlayers.create(server, ground, UUID.randomUUID(), "CargoCaptain");
        var departing = AccessFixturePlayers.create(server, ground, UUID.randomUUID(), "PartyDeparture");
        var rival = AccessFixturePlayers.create(server, ground, UUID.randomUUID(), "OtherCaptain");
        var data = StationData.get(server);

        var api = Class.forName(API).getMethod("api");
        var access = api.invoke(null);
        check(Boolean.TRUE.equals(api.getReturnType().getMethod("isManagerLoaded").invoke(access)), "FTB team manager active");
        var manager = api.getReturnType().getMethod("getManager").invoke(access);
        var register = manager.getClass().getMethod("playerLoggedIn", ServerPlayer.class, UUID.class, String.class);
        for (var actor : List.of(captain, departing, rival)) {
            register.invoke(manager, actor, actor.getUUID(), actor.getGameProfile().getName());
        }
        var createParty = manager.getClass().getMethod("createParty", ServerPlayer.class, String.class);
        var alpha = createParty.invoke(manager, captain, "Astra Access Alpha");
        var bravo = createParty.invoke(manager, rival, "Astra Access Bravo");
        try {
            var alphaType = alpha.getClass();
            alphaType.getMethod("invite", ServerPlayer.class, Collection.class)
                    .invoke(alpha, captain, List.of(departing.getGameProfile()));
            alphaType.getMethod("join", ServerPlayer.class).invoke(alpha, departing);

            var shared = data.reserve(captain.getUUID(), "Parallel station");
            var privateSite = data.reserve(rival.getUUID(), "Parallel station");
            shared.status = privateSite.status = StationData.Status.READY;
            shared.berthGuide = true;
            var p2 = StationPassengerPorts.secondMarker(shared);
            for (var pos : List.of(p2.west(), p2, p2.east())) {
                orbit.getChunk(pos);
                orbit.setBlockAndUpdate(pos, StationBlocks.CASING.get().defaultBlockState());
            }
            check(data.setTeamSharing(shared, captain.getUUID(), true)
                            && data.setTeamSharing(privateSite, rival.getUUID(), true), "two distinct FTB parties share separate stations");
            check(data.select(departing.getUUID(), shared) && !data.select(departing.getUUID(), privateSite)
                            && !shared.canAccessCargo(departing.getUUID()), "inherited crew applies only to its station and grants no cargo");
            check(!shared.canDock(rival.getUUID()) && data.setRole(shared, captain.getUUID(), rival.getUUID(), StationData.Role.CREW, true),
                    "the second party captain requires an explicit cross-station grant");
            check(data.setRole(shared, captain.getUUID(), departing.getUUID(), StationData.Role.CARGO, true),
                    "independent cargo grant to the crew member");

            var first = carrier(ground, captain);
            var second = carrier(ground, departing);
            var third = carrier(ground, rival);
            for (var craft : List.of(first, second, third)) {
                check(craft.configureStation(craft.owner(), shared.id, HvMissionPurpose.CREW), "three permitted flight assignments");
            }
            check(StationPassengerPorts.reserve(ground, shared, first) == StationBerths.Port.P1
                            && StationPassengerPorts.reserve(ground, shared, second) == StationBerths.Port.P2
                            && StationPassengerPorts.reserve(ground, shared, third) == null,
                    "three carriers competing for the station's two physical passenger ports do not double-book");
            var berths = StationBerths.get(server);
            berths.release(shared.id, third.getUUID());
            check(berths.claim(shared.id, StationBerths.Port.P1).ship().equals(first.getUUID())
                            && berths.claim(shared.id, StationBerths.Port.P2).ship().equals(second.getUUID()),
                    "a losing carrier cannot release the other two berths");

            alphaType.getMethod("leave", UUID.class).invoke(alpha, departing.getUUID());
            check(data.selected(departing.getUUID()) == null && !shared.canDock(departing.getUUID())
                            && shared.canAccessCargo(departing.getUUID())
                            && !second.configureStation(second.owner(), shared.id, HvMissionPurpose.CREW),
                    "real FTB departure revokes previously selected crew access without revoking explicit cargo access");
            check(!privateSite.accessible(departing.getUUID()) && shared.canDock(rival.getUUID())
                            && privateSite.canDock(rival.getUUID()),
                    "departure does not revoke another crew operator or grant access to the namesake station");
            check(data.setRole(shared, captain.getUUID(), rival.getUUID(), StationData.Role.CREW, false)
                            && !third.configureStation(third.owner(), shared.id, HvMissionPurpose.CREW)
                            && third.configureStation(third.owner(), privateSite.id, HvMissionPurpose.CREW),
                    "cross-station manual revocation preserves the other team's own flight permissions");
        } finally {
            for (var team : List.of(alpha, bravo)) {
                team.getClass().getMethod("forceDisband", CommandSourceStack.class).invoke(team, server.createCommandSourceStack());
            }
        }
    }

    private static HvRocketEntity carrier(ServerLevel ground, ServerPlayer pilot) {
        var rocket = HvEntities.ROCKET.get().create(ground);
        check(rocket != null, "registered C-20 test entity");
        rocket.initialize(HvVehicle.C20, pilot.getUUID(), PAD, Vec3.atBottomCenterOf(PAD), 0);
        return rocket;
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
