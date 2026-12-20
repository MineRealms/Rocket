package test;

import cn.minerealms.ImmersiveAstra.hv.*;
import cn.minerealms.ImmersiveAstra.ground.GroundSystems;
import cn.minerealms.ImmersiveAstra.crew.CrewSystems;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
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
    private static final java.util.List<Throwable> failures = new java.util.ArrayList<>();
    private static void checkModule(Runnable test) {
        try { test.run(); }
        catch (AssertionError | RuntimeException error) {
            failures.add(error);
            error.printStackTrace();
        }
    }
    private static ServerPlayer neighbor;
    private static BlockPos neighborHome;
    private static int guardTicks;
    private static boolean testedNeighbors;

    /** Use native server players with a network sink. IDs and regions must survive duplicate display names. */
    private static boolean checkNeighbors(ServerLevel space) throws Exception {
        if (neighbor != null) {
            if (++guardTicks < 3) return false;
            if (!neighbor.blockPosition().equals(neighborHome))
                throw new AssertionError("Private station did not return visitor home: "+neighbor.position());
            System.out.println("ASTRA_MULTISTATION_OK two owners, three claims, Unicode, target, isolation");
            return true;
        }
        var server = space.getServer();
        neighbor = new ServerPlayer(server,space,new GameProfile(java.util.UUID.randomUUID(),"AstraNeighbor"),
                ClientInformation.createDefault());
        neighbor.connection = new ServerGamePacketListenerImpl(server, new Connection(PacketFlow.SERVERBOUND) {
            private final io.netty.channel.Channel local = new io.netty.channel.embedded.EmbeddedChannel();
            @Override public io.netty.channel.Channel channel() { return local; }
        },neighbor,CommonListenerCookie.createInitial(neighbor.getGameProfile(),false)) {
            @Override public void send(Packet<?> packet) {}
        };
        neighbor.setPos(8.5,140,8.5);
        space.addNewPlayer(neighbor);
        neighbor.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        var flags = new net.minecraft.nbt.CompoundTag();
        flags.putBoolean("immersiveastra:orbital",true);
        neighbor.getPersistentData().put(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG,flags);
        var source = neighbor.createCommandSourceStack().withPermission(0);
        var dispatcher = server.getCommands().getDispatcher();
        var existing = StationSystems.ownedStation(pilot,space);
        var other = StationSystems.stationAt(space,existing);
        var ids = new java.util.HashSet<java.util.UUID>();
        var hand = InteractionHand.MAIN_HAND;
        for (int i=0; i<2; i++) {
            var kit = StationSystems.CORE.get();
            neighbor.setItemInHand(hand,new ItemStack(kit));
            if (!kit.use(space,neighbor,hand).getResult().consumesAction()) throw new AssertionError("Additional S-0");
            var pos = StationSystems.ownedStation(neighbor,space);
            var station = StationSystems.stationAt(space,pos);
            if (!ids.add(station.id) || pos.closerThan(existing,32768)
                    || neighborHome!=null && neighborHome.closerThan(pos,32768)) throw new AssertionError("Overlapping S-0");
            if (dispatcher.execute("ia station "+station.id+" rename 广寒 货运港",source)!=1
                    || !station.name().equals("广寒 货运港")) throw new AssertionError("Unicode duplicate name");
            neighborHome = pos;
        }
        if (dispatcher.execute("ia station directory",source)!=1 || dispatcher.execute("ia station "+other.id+" select",source)!=0
                || dispatcher.execute("ia station "+other.id+" rename 拒绝",source)!=0
                || !StationSystems.station(neighbor,space).equals(neighborHome))
            throw new AssertionError("Foreign station command or wrong target");
        neighbor.teleportTo(existing.getX()+.5,existing.getY(),existing.getZ()+.5);
        return false;
    }

    private static int deployed;
    private static int timeout;
    private static net.minecraft.server.level.ServerPlayer pilot;
    @SubscribeEvent
    public static void run(ServerTickEvent.Post event) {
        if (done || Boolean.getBoolean("astra.liftFreightProbe") || Boolean.getBoolean("astra.elevatorProbe") || Boolean.getBoolean("astra.crewProbe") || Boolean.getBoolean("astra.shuttleProbe")) return;
        try {
            var server = event.getServer();
            var level = server.overworld();
            var space = server.getLevel(SpaceRuntime.SPACE);
            if (++timeout > 20000) throw new AssertionError("Probe timed out on flight " + i);
            // NeoForge FakePlayer refuses startRiding. Use the native player logic with no network peer.
            if (pilot == null) {
                server.tickRateManager().setTickRate(65F);
                pilot = new ServerPlayer(server, level, new GameProfile(java.util.UUID.randomUUID(),"AstraProbe"),
                        ClientInformation.createDefault()) {
                    @Override public void displayClientMessage(net.minecraft.network.chat.Component message, boolean action) {
                        if (!action && message.toString().contains("ia.expedition")) System.out.println("ASTRA_NAV "+message);
                        super.displayClientMessage(message, action);
                    }
                };
                pilot.connection = new ServerGamePacketListenerImpl(server, new Connection(PacketFlow.SERVERBOUND) {
                    private final io.netty.channel.Channel local = new io.netty.channel.embedded.EmbeddedChannel();
                    @Override public io.netty.channel.Channel channel() { return local; }
                }, pilot,
                        CommonListenerCookie.createInitial(pilot.getGameProfile(), false)) {
                    @Override public void send(Packet<?> packet) {}
                };
                level.addNewPlayer(pilot);
                checkModule(() -> FreightProbe.test(level,pilot));
                checkModule(() -> WorkflowProbe.test(level,pilot));
                checkModule(() -> TelemetryProbe.test(level,pilot));
                var root = server.getCommands().getDispatcher().getRoot().getChild("ia");
                var source = pilot.createCommandSourceStack().withPermission(0);
                if (!root.canUse(source) || !root.getChild("flight").getChild("return").canUse(source)
                        || root.getChild("op").canUse(source) || root.getChild("op").getChild("integration") == null)
                    throw new AssertionError("Incorrect command permissions");
            }
            var pad = new BlockPos(8, 228, 8);

            var hand = InteractionHand.MAIN_HAND;
            var hit = new BlockHitResult(Vec3.atCenterOf(pad), Direction.UP, pad, false);
            if (i <= 7) {
                var vehicle = i < 0 ? HvVehicle.P01 : i < 5 ? HvVehicle.L10 : i == 7 ? HvVehicle.H40 : HvVehicle.C20;
                var profile = i < 0 || i >= 5 ? HvPropulsion.CHEMICAL : HvPropulsion.values()[i];
                var kit = Propulsion.flightKit(vehicle, profile);
                if (id == null) {
                    if (i == -1 || i == 0 || i == 5 || i == 7) {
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
                    if (i == 5 || i == 6) {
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
                            if (!StationSystems.breathable(space,pilot.blockPosition())) {
                                var base = StationSystems.ownedStation(pilot,space);
                                var local = StationSystems.stationAt(space,pilot.blockPosition());
                                throw new AssertionError("Airlock pos=" + pilot.position() + " base=" + base
                                        + " loaded=" + space.hasChunkAt(base) + " found=" + (local!=null)
                                        + " intact=" + StationSystems.station(pilot,space)
                                        + " oxygen=" + (local == null ? -1 : local.oxygen()) + " stage=" + wingStage);
                            }
                            if (!industrialStation(space)) return;
                            if (!MissionControl.returnToEarth(pilot)) throw new AssertionError("Departure");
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
                if (i == 7 && pilot.getInventory().countItem(Propulsion.H40_RECOVERED.get()) != 1)
                    throw new AssertionError("H-40 capsule recovery");
                System.out.println("ASTRA_RECOVERED " + vehicle + " " + profile + " transfers=" + changes);
                if (AlfheimTravel.qualified(pilot) != (i >= HvPropulsion.values().length-1))
                    throw new AssertionError("Unexpected permits " + profile);
                i++;
                id = null;
                return;
            }
            if (i==8) {
                if (!ExpeditionProbe.test(pilot,space)) return;
                pilot.teleportTo(level,8.5,228,8.5,0,0);
                pilot.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                i++;
            }
            if (neighbor == null && !FreightProbe.testFlights(level,pilot)) return;
            if (!testedNeighbors) {
                if (!checkNeighbors(space)) return;
                testedNeighbors=true;
                checkModule(() -> { try { ShuttleProbe.test(space,pilot,neighbor); } catch(Exception e) { throw new IllegalStateException(e); } });
                checkModule(() -> { try { PartyProbe.run(pilot,neighbor); } catch(Exception e) { throw new IllegalStateException(e); } });
            }
            done = true;
            for (var registry : java.util.List.of(net.minecraft.core.registries.BuiltInRegistries.ITEM,
                    net.minecraft.core.registries.BuiltInRegistries.BLOCK, net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE)) {
                registry.keySet().stream().filter(id -> id.getNamespace().equals("immersiveastra")).sorted()
                        .forEach(id -> System.out.println("REGISTRY " + registry.key().location().getPath() + " " + id.getPath()));
            }
            server.getRecipeManager().getRecipes().stream().map(recipe -> recipe.id().toString())
                    .filter(name -> name.startsWith("immersiveastra:")).sorted()
                    .forEach(name -> System.out.println("ASTRA_RECIPE " + name));
            if (!failures.isEmpty()) throw new AssertionError("Subsystem failures: " + failures);
            System.out.println("ASTRA_PROBE_PASS");
        } catch (Throwable error) {
            done = true;
            error.printStackTrace();
            System.out.println("ASTRA_PROBE_FAIL");
        }
    }

    private static int wingStage;
    private static long waitUntil;
    private static final String[] KITS = {"s0_station_kit", "station_hv_workshop", "station_ev_workshop",
            "station_iv_orbital_assembly", "station_iv_gravity_chamber", "station_iv_orbital_smeltery",
            "upper_deck_kit", "station_luv_vacuum_chamber", "station_luv_orbital_materials",
            "station_luv_gravity_control", "lower_deck_kit", "station_zpm_cleanroom", "station_zpm_precision_assembly"};
    private static final int[][] CONTROLLERS = {{1,1,0},{9,1,26},{9,1,26},{-5,1,24},{0,1,32},{-23,1,24},
            null,{9,15,26},{0,15,32},{3,15,18},null,{-5,-13,24},{0,-13,32}};

    private static void click(BlockPos pos) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(
                        pilot,InteractionHand.MAIN_HAND,pos,hit));
    }

    private static boolean industrialStation(ServerLevel space) {
        if (space.getGameTime() < waitUntil) return false;
        var center = StationSystems.ownedStation(pilot,space);
        var root = center.offset(-2,-1,7);
        for (int x = -48; x <= 32; x += 16) for (int z = 0; z <= 64; z += 16)
            space.getChunkAt(center.offset(x,0,z));
        if (wingStage == 0) pilot.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        while (wingStage < KITS.length) {
            var kit = KITS[wingStage];
            var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(
                    net.minecraft.resources.ResourceLocation.parse("immersiveastra:" + kit)).orElseThrow();
            pilot.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(item));
            click(center.below());
            var xyz = CONTROLLERS[wingStage];
            if (xyz != null) {
                var pos = root.offset(xyz[0],xyz[1],xyz[2]);
                var controller = com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(space,pos);
                if (!(controller instanceof com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine machine)
                        || !machine.checkPatternWithLock()) throw new AssertionError("Controller " + kit + " " + space.getBlockState(pos));
                if (!machine.isFormed()) machine.onStructureFormed();
                if (!machine.isFormed()) throw new AssertionError("Not formed " + kit);
            } else if (!space.getBlockState(root.offset(2,wingStage == 6 ? 16 : -12,25)).is(Blocks.LADDER))
                throw new AssertionError("Deck " + kit);
            System.out.println("ASTRA_STATION_FORMED " + kit);
            if (++wingStage == 1) {
                waitUntil = space.getGameTime() + 21;
                return false;
            }
        }
        pilot.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        testAnnexes(space,root);
        testAirlock(space,center.north(12));
        click(center.south(3));
        if (!pilot.blockPosition().equals(root.offset(2,1,2))
                || !StationSystems.breathable(space,pilot.blockPosition())) throw new AssertionError("Spine pressure");
        click(root.offset(2,1,0));
        if (!pilot.blockPosition().equals(center)) throw new AssertionError("Dock return");
        pilot.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var scope = center.east();
        var bucket = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("astralsorcery:liquid_starlight_bucket")).orElseThrow();
        var cell = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("immersiveastra:orbital_star_cell")).orElseThrow();
        var observatory = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("immersiveastra:orbital_observatory")).orElseThrow();
        var light = StationSystems.viewAt(space,center);
        System.out.println("ASTRA_SUN " + light.light().visibleFraction());
        space.setBlockAndUpdate(scope,observatory.defaultBlockState());
        var held = new ItemStack(bucket);
        pilot.setItemInHand(InteractionHand.MAIN_HAND, held);
        var result = space.getBlockState(scope).useItemOn(held,space,pilot,InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(scope),Direction.UP,scope,false));
        if (light.light().visibleFraction() >= .25) {
            if (!pilot.getMainHandItem().is(net.minecraft.world.item.Items.BUCKET)
                    || pilot.getInventory().countItem(cell) != 2) throw new AssertionError("Observatory " + result);
        } else if (pilot.getMainHandItem() != held || pilot.getInventory().countItem(cell) != 0)
            throw new AssertionError("Observatory shadow");
        space.removeBlock(scope,false);
        pilot.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        testOrbit(space,center);
        System.out.println("ASTRA_STATION_FULL_OK");
        return true;
    }

    private static void testAnnexes(ServerLevel space, BlockPos root) {
        for (int i = 0; i < 2; i++) {
            var socket = root.offset(-8 * i,15,25);
            var entrance = socket.west(4);
            var kit = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(
                    "immersiveastra:" + (i == 0 ? "station_node_kit" : "station_cargo_kit"))).orElseThrow();
            pilot.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(kit));
            click(socket);
            if (!space.getBlockState(entrance).is(StationSystems.BULKHEAD_ITEM.get().getBlock()))
                throw new AssertionError("Annex construction " + kit);
            pilot.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
            click(socket);
            if (!pilot.blockPosition().equals(entrance.west()) || !StationSystems.breathable(space,pilot.blockPosition()))
                throw new AssertionError("Annex oxygen or transfer " + kit + " " + pilot.blockPosition());
            click(entrance);
            if (!pilot.blockPosition().equals(socket.east())) throw new AssertionError("Annex return " + kit);
        }
        System.out.println("ASTRA_STATION_ANNEX_OK");
    }

    private static void testAirlock(ServerLevel space, BlockPos origin) {
        var frame = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("immersiveastra:airlock_frame")).orElseThrow();
        var panel = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("immersiveastra:airlock_panel")).orElseThrow();
        var control = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("immersiveastra:airlock_controller")).orElseThrow();
        var property = net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN;
        for (int d=0;d<=3;d++) for (int u=0;u<=3;u++) for (int v=0;v<=3;v++) {
            if (u>0 && u<3 && v>0 && v<3) continue;
            var pos = origin.offset(u,v,-d);
            space.setBlock(pos, (u==0 && v==0 && (d==0 || d==3) ? control : frame).defaultBlockState(),2);
        }
        var state = space.getBlockState(origin);
        var hit = new BlockHitResult(Vec3.atCenterOf(origin),Direction.UP,origin,false);
        state.useWithoutItem(space,pilot,hit);
        for (int depth : new int[]{0,3}) {
            var pos = origin.offset(1,1,-depth);
            if (!space.getBlockState(pos).is(panel) || space.getBlockState(pos).getValue(property))
                throw new AssertionError("Airlock frame " + pos);
            if (!cn.minerealms.ImmersiveAstra.station.airlock.PressureSeal.seals(space,pos,Direction.NORTH))
                throw new AssertionError("Panel leakage");
        }
        state.useWithoutItem(space,pilot,hit);
        if (space.getBlockState(origin.offset(1,1,0)).getValue(property))
            throw new AssertionError("Pressure delay bypassed");
        space.removeBlock(origin,false);
        if (!space.isEmptyBlock(origin.offset(1,1,0)) || !space.isEmptyBlock(origin.offset(1,1,-3)))
            throw new AssertionError("Orphaned panels");
        System.out.println("ASTRA_STATION_AIRLOCK_OK");
    }

    private static void testOrbit(ServerLevel space, BlockPos center) {
        var tank = space.getCapability(net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.BLOCK,
                center.below(), Direction.DOWN);
        if (tank == null) throw new AssertionError("No station ports");
        for (String name : java.util.List.of("light_fuel","liquid_oxygen")) {
            var fluid = BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse("gtceu:" + name)).orElseThrow();
            var stack = new net.neoforged.neoforge.fluids.FluidStack(fluid, name.equals("light_fuel") ? 120000 : 216000);
            if (tank.fill(stack, net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE) != stack.getAmount())
                throw new AssertionError("Station rejected " + name);
        }
        var source = pilot.createCommandSourceStack().withPermission(0);
        var dispatcher = space.getServer().getCommands().getDispatcher();
        try {
            for (String action : java.util.List.of("commission","supply")) {
                String item = action.equals("commission") ? "lunar_transfer_stage" : "eva_life_support_cartridge";
                pilot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BuiltInRegistries.ITEM
                        .getOptional(ResourceLocation.parse("immersiveastra:" + item)).orElseThrow()));
                if (dispatcher.execute("ia station " + action,source) != 1 || !pilot.getMainHandItem().isEmpty())
                    throw new AssertionError("Station " + action);
            }
            // Only accelerate the station clock. Use the same per-second burn and cost logic as the server.
            var field = tank.getClass().getDeclaredField("orbit");
            field.setAccessible(true);
            var orbit = field.get(tank);
            var tick = orbit.getClass().getDeclaredMethod("tick",tank.getClass());
            tick.setAccessible(true);
            for (String body : java.util.List.of("moon","earth")) {
                if (dispatcher.execute("ia station " + body,source) != 1) throw new AssertionError("Course " + body);
                if (MissionControl.returnToEarth(pilot)) throw new AssertionError("Undocked while moving");
                for (int step = 0; step < 265; step++) {
                    tick.invoke(orbit,tank);
                    if (step == 100 && StationSystems.viewAt(space,center) == null)
                        throw new AssertionError("Transfer ephemeris");
                }
                if (!StationSystems.orbiting(space,center,body)) throw new AssertionError("Capture " + body);
                if (body.equals("moon") && MissionControl.returnToEarth(pilot))
                    throw new AssertionError("Undocked at Moon");
                System.out.println("ASTRA_ORBIT_OK " + body);
            }
        } catch (ReflectiveOperationException | com.mojang.brigadier.exceptions.CommandSyntaxException failure) {
            throw new AssertionError(failure);
        }
    }
}
