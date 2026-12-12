package test;

import cn.minerealms.ImmersiveAstra.hv.*;
import cn.minerealms.ImmersiveAstra.ground.GroundSystems;
import cn.minerealms.ImmersiveAstra.crew.CrewSystems;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.Packet;
import com.mojang.authlib.GameProfile;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

// Isolated GCYR development server only. Never part of the released mod.
@EventBusSubscriber(modid="gcyr")
public class FlightProbe {
    private static int i = -1;
    private static int changes;
    private static int waiting;
    private static java.util.UUID id;
    private static boolean done;
    private static int deployed;
    private static int timeout;
    private static net.minecraft.server.level.ServerPlayer pilot;
    @SubscribeEvent
    public static void run(ServerTickEvent.Post event) {
        if (done) return;
        try {
            var server = event.getServer();
            var level = server.overworld();
            var space = server.getLevel(SpaceRuntime.SPACE);
            if (++timeout > 1200) throw new AssertionError("Probe timed out on flight " + i);
            // NeoForge FakePlayer refuses startRiding. Use the native player logic with no network peer.
            if (pilot == null) {
                pilot = new ServerPlayer(server, level, new GameProfile(java.util.UUID.randomUUID(),"AstraProbe"),
                        ClientInformation.createDefault());
                pilot.connection = new ServerGamePacketListenerImpl(server, new Connection(PacketFlow.SERVERBOUND) {
                    private final io.netty.channel.Channel local = new io.netty.channel.embedded.EmbeddedChannel();
                    @Override public io.netty.channel.Channel channel() { return local; }
                }, pilot,
                        CommonListenerCookie.createInitial(pilot.getGameProfile(), false)) {
                    @Override public void send(Packet<?> packet) {}
                };
                level.addNewPlayer(pilot);
            }
            var pad = new BlockPos(8, 228, 8);

            var hand = InteractionHand.MAIN_HAND;
            var hit = new BlockHitResult(Vec3.atCenterOf(pad), Direction.UP, pad, false);
            if (i <= 6) {
                var vehicle = i < 0 ? HvVehicle.P01 : i < 5 ? HvVehicle.L10 : HvVehicle.C20;
                var profile = i < 0 || i >= 5 ? HvPropulsion.CHEMICAL : HvPropulsion.values()[i];
                var kit = Propulsion.flightKit(vehicle, profile);
                if (id == null) {
                    if (i == -1 || i == 0 || i == 5) {
                        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.getChunk(x,z);
                        var front = i == 0 ? Direction.EAST : Direction.NORTH;
                        GroundSystems.layout(pad, vehicle, front).forEach((pos, block) ->
                                level.setBlock(pos, block.defaultBlockState(), 3));
                        if (!GroundSystems.ready(level, pad, vehicle)) throw new AssertionError("Layout " + vehicle);
                        level.setBlockAndUpdate(pad.below(), Blocks.AIR.defaultBlockState());
                        if (GroundSystems.ready(level, pad, vehicle)) throw new AssertionError("Missing support");
                        level.setBlockAndUpdate(pad.below(), GroundSystems.layout(pad,vehicle,front).get(pad.below()).defaultBlockState());
                    }
                    var console = GroundSystems.console(level, pad, vehicle);
                    pilot.setPos(console.getCenter().add(0, 2, 0));
                    if (i >= 5) {
                        var card = i == 5 ? CrewSystems.VACUUM_CERTIFICATE.get() : CrewSystems.CREW_CERTIFICATE.get();
                        pilot.setItemInHand(hand, new ItemStack(card));
                        if (!card.use(level,pilot,hand).getResult().consumesAction()) throw new AssertionError("Certificate");
                    }
                    pilot.setItemInHand(hand, new ItemStack(kit));
                    if (!kit.useOn(new UseOnContext(pilot, hand, hit)).consumesAction())
                        throw new AssertionError("Rejected " + vehicle + profile);
                    id = level.getEntitiesOfClass(FlightRocket.class, new AABB(pad).inflate(6)).getFirst().getUUID();
                    int rid = level.getEntity(id).getId();
                    level.setBlockAndUpdate(pad.above(10), Blocks.IRON_BLOCK.defaultBlockState());
                    if (MissionControl.execute(pilot, console, rid, MissionControl.TEST)) throw new AssertionError("Obstruction");
                    level.setBlockAndUpdate(pad.above(10), Blocks.AIR.defaultBlockState());
                    if (MissionControl.execute(pilot, console, rid, MissionControl.CREW)) throw new AssertionError("No supply");
                    if (i == 6) pilot.setItemInHand(hand, new ItemStack(CrewSystems.LIFE_SUPPORT.get()));
                    if (!MissionControl.execute(pilot, console, rid, i == 6 ? MissionControl.CREW : MissionControl.TEST))
                        throw new AssertionError("Start " + vehicle);
                    if (i == 6 && !CrewSystems.supplied(pilot)) throw new AssertionError("Missing cabin oxygen");
                    changes = 0;
                }
                var target = changes == 1 ? space : level;
                if (!(target.getEntity(id) instanceof FlightRocket rocket)) {
                    if (++waiting > 160) throw new AssertionError("Missing " + id + " after transfer " + changes);
                    return;
                }
                waiting = 0;
                for (int t = 0; t < 120 && !rocket.landed(); t++) {
                    if (i == 6 && changes == 1 && rocket.isPickable() && deployed != 2) {
                        if (deployed == 0) {
                            if (pilot.level() != space || pilot.getVehicle() != rocket) throw new AssertionError("Lost passenger");
                            var core = StationSystems.CORE.get();
                            pilot.setItemInHand(hand,new ItemStack(core));
                            if (!core.use(space,pilot,hand).getResult().consumesAction()) throw new AssertionError("Deploy");
                            deployed++;
                        } else if (!pilot.isPassenger()) {
                            if (!StationSystems.breathable(space,pilot.blockPosition())) throw new AssertionError("Airlock");
                            if (!rocket.interact(pilot,hand).consumesAction()) throw new AssertionError("Departure");
                            deployed++;
                            System.out.println("ASTRA_DOCK_OK");
                        }
                    }
                    rocket.tick();
                    if (pilot.getVehicle() == rocket) rocket.positionRider(pilot);
                    if (rocket.isRemoved()) {
                        System.out.println("ASTRA_CROSS " + rocket.getRemovalReason() + " " + rocket.position());
                        changes++;
                        return;
                    }
                }
                if (!rocket.landed()) return;
                if (changes != 2 || !rocket.interact(pilot,hand).consumesAction() || !rocket.isRemoved()
                        || rocket.interact(pilot,hand).consumesAction())
                    throw new AssertionError("Recovery " + vehicle + profile);
                System.out.println("ASTRA_RECOVERED " + vehicle + " " + profile + " transfers=" + changes);
                if (AlfheimTravel.qualified(pilot) != (i >= HvPropulsion.values().length-1))
                    throw new AssertionError("Unexpected permits " + profile);
                i++;
                id = null;
                return;
            }
            done = true;
            server.getRecipeManager().getRecipes().stream().map(recipe -> recipe.id().toString())
                    .filter(name -> name.startsWith("immersiveastra:")).sorted()
                    .forEach(name -> System.out.println("ASTRA_RECIPE " + name));
            System.out.println("ASTRA_PROBE_PASS");
        } catch (Throwable error) {
            done = true;
            error.printStackTrace();
            System.out.println("ASTRA_PROBE_FAIL");
        }
    }
}
