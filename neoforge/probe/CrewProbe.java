package test;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.crew.CrewSystems;
import cn.minerealms.ImmersiveAstra.hv.FlightRocket;
import cn.minerealms.ImmersiveAstra.hv.HvFlightComputer;
import cn.minerealms.ImmersiveAstra.hv.HvPropulsion;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.hv.MissionControl;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import cn.minerealms.ImmersiveAstra.station.StationBerths;
import cn.minerealms.ImmersiveAstra.station.StationPassengerPorts;
import cn.minerealms.ImmersiveAstra.station.StationService;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.UUID;

/** Run on a fresh isolated NeoForge server with only this probe subscriber installed. */
@EventBusSubscriber(modid = "gcyr")
public final class CrewProbe {
    private static final BlockPos PAD = new BlockPos(8, 229, 8);
    private static ServerPlayer pilot, guest;
    private static UUID shipId;
    private static StationService station;
    private static int stage, ticks;
    private static boolean observedAscent, observedReturn, done;

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (done || !Boolean.getBoolean("astra.crewProbe")) return;
        var server = event.getServer();
        var earth = server.overworld();
        var space = server.getLevel(SpaceRuntime.SPACE);
        try {
            check(space != null && ++ticks < 5_000, "time limit at stage " + stage);
            if (stage == 0) {
                prepare(earth, space);
                stage = 1;
            } else if (stage == 1 && space.getEntity(shipId) instanceof FlightRocket ship) {
                if (pilot.getVehicle() == ship && guest.getVehicle() == ship
                        && pilot.position().distanceToSqr(guest.position()) > .25) observedAscent = true;
                if (!ship.docked()) return;
                check(observedAscent, "both players crossed into orbit aboard the same vehicle");
                check(pilot.level() == space && guest.level() == space && !pilot.isPassenger() && !guest.isPassenger(),
                        "both players disembarked at the station");
                check(!pilot.blockPosition().equals(guest.blockPosition()), "separate station exits");
                var claim = StationBerths.get(server).claim(station.id, StationBerths.Port.P1);
                check(claim != null && shipId.equals(claim.ship()) && claim.moored(), "docked claim survives disembarkation");
                check(ship.boardCrew(guest), "visitor boards for return");
                check(MissionControl.returnToEarth(pilot), "pilot departs station with the visitor");
                check(StationBerths.get(server).claim(station.id, StationBerths.Port.P1) == null, "departure releases berth");
                stage = 2;
            } else if (stage == 2 && earth.getEntity(shipId) instanceof FlightRocket ship) {
                if (pilot.getVehicle() == ship && guest.getVehicle() == ship) observedReturn = true;
                if (!ship.landed()) return;
                check(observedReturn, "both players crossed to Earth aboard the same vehicle");
                check(pilot.level() == earth && guest.level() == earth && !pilot.isPassenger() && !guest.isPassenger(),
                        "both players landed and disembarked");
                check(ship.manageLuggage(pilot, false) && pilot.getInventory().countItem(Items.COPPER_INGOT) == 31,
                        "luggage returned with no duplication or loss");
                done = true;
                System.out.println("ASTRA_PROBE_PASS C20 dual seats both directions, separate exits, persistent berth and 300 kg luggage");
            }
        } catch (Throwable failure) {
            done = true;
            failure.printStackTrace();
            System.out.println("ASTRA_PROBE_FAIL CrewProbe stage=" + stage + " ticks=" + ticks);
        }
    }

    private static void prepare(ServerLevel earth, ServerLevel space) throws Exception {
        var server = earth.getServer();
        pilot = player(space, "AstraCrewPilot");
        pilot.setPos(8.5, 140, 8.5);
        pilot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(StationSystems.CORE.get()));
        check(StationSystems.CORE.get().use(space, pilot, InteractionHand.MAIN_HAND).getResult().consumesAction(), "build S-0");
        station = StationSystems.stationAt(space, StationSystems.ownedStation(pilot, space));
        check(station != null, "registered station");
        pilot.teleportTo(earth, PAD.getX() + .5, PAD.getY(), PAD.getZ() + .5, 0, 0);
        guest = player(earth, "AstraCrewGuest");
        guest.setPos(PAD.getX() + 2.5, PAD.getY(), PAD.getZ() + .5);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) earth.getChunk(x, z);
        for (var block : BlockPos.betweenClosed(PAD.offset(-3, -1, -3), PAD.offset(3, -1, 3)))
            earth.setBlockAndUpdate(block, Blocks.IRON_BLOCK.defaultBlockState());

        var ship = new FlightRocket(Astra.ROCKET.get(), earth);
        ship.prepare(pilot, PAD, HvVehicle.C20, HvPropulsion.CHEMICAL);
        check(earth.addFreshEntity(ship), "stage rocket");
        shipId = ship.getUUID();
        check(!ship.invitePassenger(pilot, guest.getUUID()) && !ship.boardCrew(guest), "ungranted visitor denied");
        var dispatcher = server.getCommands().getDispatcher();
        check(dispatcher.execute("ia station " + station.id + " grant visitor " + guest.getGameProfile().getName(),
                pilot.createCommandSourceStack().withPermission(0)) == 1, "grant visitor access");
        check(station.visit(guest.getUUID()) && !station.dock(guest.getUUID()), "guest has cabin access without docking rights");
        check(ship.invitePassenger(pilot, guest.getUUID()) && ship.boardCrew(guest), "accept invitation and board");
        pilot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COPPER_INGOT, 31));
        check(ship.manageLuggage(pilot, true) && pilot.getMainHandItem().getCount() == 1, "cap luggage at 30 items");
        pilot.getInventory().add(new ItemStack(CrewSystems.LIFE_SUPPORT.get()));
        guest.getInventory().add(new ItemStack(CrewSystems.LIFE_SUPPORT.get()));
        check(ship.start(pilot, true) && ship.getPassengers().size() == 2, "launch with both seats occupied");
        var ledger = StationBerths.get(server);
        check(ledger.port(station.id, shipId) == StationBerths.Port.P1, "reserve P1 before ignition");
        var competing = new FlightRocket(Astra.ROCKET.get(), earth);
        competing.prepare(pilot, PAD, HvVehicle.C20, HvPropulsion.CHEMICAL);
        check(StationPassengerPorts.reserve(space, station, competing, false) == null, "second C20 denied when the only compatible port is reserved");
        check(ship.computer().phase() == HvFlightComputer.Phase.COUNTDOWN, "launch remains in countdown");
    }

    private static ServerPlayer player(ServerLevel level, String name) {
        var server = level.getServer();
        var profile = new GameProfile(UUID.randomUUID(), name);
        var player = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
        server.getProfileCache().add(profile);
        player.connection = new ServerGamePacketListenerImpl(server, new Connection(PacketFlow.SERVERBOUND) {
            private final EmbeddedChannel local = new EmbeddedChannel();
            @Override public io.netty.channel.Channel channel() { return local; }
        }, player, CommonListenerCookie.createInitial(profile, false)) {
            @Override public void send(Packet<?> packet) {}
        };
        level.addNewPlayer(player);
        player.setGameMode(GameType.CREATIVE);
        var progress = new CompoundTag();
        progress.putBoolean("immersiveastra:orbital", true);
        progress.putUUID("immersiveastra:vacuum_proof", UUID.randomUUID());
        if (name.equals("AstraCrewPilot")) {
            progress.putUUID("immersiveastra:crew_proof", UUID.randomUUID());
            progress.putBoolean("immersiveastra:c20_uncrewed", true);
        }
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, progress);
        return player;
    }

    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError("Crew: " + detail);
    }
}
