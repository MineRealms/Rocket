package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitPower;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.Vec3;
import cn.minerealms.ImmersiveAstra.hv.HvProgramData;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.LinkedHashMap;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = IA.MODID)
public final class ElevatorRegression {
    private static final UUID OWNER = UUID.nameUUIDFromBytes("Astra elevator regression".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private static final BlockPos STANDARD = new BlockPos(2048, 81, 2048);
    private static final BlockPos HEAVY = new BlockPos(2048, 81, 4096);
    private static StationData.Station standard, heavy;
    private static BlockPos obstruction;
    private static int stage, repairAt;
    private static final UUID GUEST = UUID.nameUUIDFromBytes("Astra elevator guest".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private static ServerPlayer rider, guest;
    private static boolean checkedBooking;
    private static long departureEnergy = -1, energyAfterDeparture = -1;
    private static int departureCountdownTick;
    private static UUID returnOrder;
    private static int returnLane;
    private static int journey, journeyStarted, samples, crossings;
    private static boolean lastGround;
    private static double lastDistance;
    private static UUID vehicle;
    private static boolean rideDeparted;
    private static boolean completed, cargoDone, checkedTraction, checkedExit, checkedDispatch;
    private static EnergyHatchPartMachine traction;
    private static final long JOURNEY_ENERGY = 16_777_216;

    private static boolean crewStage() { return "elevatorcrew".equals(System.getProperty("astra.loop.stage")); }

    public static boolean done() { return crewStage() ? completed : stage >= 3; }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        var server = event.getServer();
        if (!server.isDedicatedServer() || !(crewStage() || "faults".equals(System.getProperty("astra.loop.stage"))) || event.phase != TickEvent.Phase.END
                || done() || server.getTickCount() < 320) return;
        try {
            var ground = server.overworld();
            var orbit = server.getLevel(StationService.host(server));
            if (orbit == null) throw new IllegalStateException("No station dimension");
            if (stage == 0) {
                setup(server, ground, orbit);
                stage = 1;
            } else if (stage == 1 && obstruction.equals(HeavyElevatorConstruction.obstruction(orbit, heavy))) {
                check(!HeavyElevatorConstruction.complete(orbit, heavy), "mismatched block was not counted as built");
                check(orbit.getBlockState(obstruction).is(Blocks.DIAMOND_BLOCK), "builder did not replace the obstruction");
                ground.removeBlock(HEAVY, false);
                orbit.removeBlock(obstruction, false);
                repairAt = server.getTickCount() + 40;
                stage = 2;
                LogUtils.getLogger().info("ASTRA_ELEVATOR_REGRESSION BLOCKED {}", obstruction);
            } else if (stage == 2 && server.getTickCount() >= repairAt) {
                check(HeavyElevatorConstruction.delivered(ground, heavy) == HeavyElevatorConstruction.PRICE, "construction funding survived removed ground controller");
                if (server.getTickCount() == repairAt) placeController(ground, HEAVY, true);
                check(StationData.get(server).reserveElevator(OWNER, HEAVY, true).id.equals(heavy.id), "rebuild retained route identity");
                if (HeavyElevatorConstruction.complete(orbit, standard) && HeavyElevatorConstruction.complete(orbit, heavy)) {
                    check(standard.status == StationData.Status.READY && heavy.status == StationData.Status.READY, "both routes auto-commissioned");
                    var heavyTerminal = (ElevatorTerminalMachine) MetaMachine.getMachine(orbit,
                            ElevatorTerminalLayout.orbitalController(heavy.anchor(), true));
                    check(heavyTerminal.relayActive(), "native GT orbital terminal is formed and enabled");
                    check(!orbit.getBlockState(obstruction).isAir(), "cleared pressure deck cell was built");
                    stage = 3;
                    if (crewStage()) {
                        assembleGround(ground, STANDARD, ElevatorTerminalLayout.GROUND);
                        assembleGround(ground, HEAVY, ElevatorTerminalLayout.HEAVY_GROUND);
                        buildTractionWell(ground);
                        check(StationData.get(server).setElevatorAccess(standard, OWNER, GUEST, true)
                                && StationData.get(server).setElevatorAccess(heavy, OWNER, GUEST, true), "grant both stations to the guest");
                        rider = passenger(server, ground, OWNER, "AstraElevatorQA");
                        guest = passenger(server, ground, GUEST, "AstraLiftGuest");
                    }
                    LogUtils.getLogger().info("ASTRA_ELEVATOR_REGRESSION PASS UV+heavy formed, casings retained, obstruction repaired");
                }
            }
            if (stage == 3 && crewStage()) {
                if (!cargoDone) cargoDone = cn.minerealms.ImmersiveAstra.freight.ElevatorFreightRegression.tick(ground, orbit, rider, standard);
                tickJourneys(server, ground, orbit);
            }
            check(server.getTickCount() < (crewStage() ? 15_000 : 9_000), "elevator regression timed out: " + stage + " standard="
                    + HeavyElevatorConstruction.progress(orbit, standard) + " heavy=" + HeavyElevatorConstruction.progress(orbit, heavy));
        } catch (Throwable error) {
            LogUtils.getLogger().error("ASTRA_ELEVATOR_REGRESSION FAIL", error);
            server.halt(false);
        }
    }

    private static void tickJourneys(MinecraftServer server, ServerLevel ground, ServerLevel orbit) {
        var route = journey < 2 || journey >= 4 ? standard : heavy;
        boolean up = journey % 2 == 0;
        var origin = up ? ground : orbit;
        var destination = up ? orbit : ground;
        var control = up ? route.elevatorGround() : ElevatorTerminalLayout.orbitalController(route.anchor(), route.isHeavyElevator());
        if (!rideDeparted) {
            if (rider.getVehicle() instanceof ElevatorCabinEntity active && active.moving()) {
                check(guest.getVehicle() == active, "departure moved both passengers");
                check(server.getTickCount() - departureCountdownTick >= 59, "a full passenger boarding countdown elapsed");
                if (route == heavy) {
                    energyAfterDeparture = traction.energyContainer.getEnergyStored();
                    long difference = departureEnergy - energyAfterDeparture;
                    check(difference >= JOURNEY_ENERGY * 9 / 10 && difference <= JOURNEY_ENERGY,
                            "departure debited one journey accounting for any pending empty-cabin regeneration");
                }
                rideDeparted = true;
                journeyStarted = server.getTickCount();
                lastGround = active.ground();
                lastDistance = active.distanceUp(active.getY());
                vehicle = active.getUUID();
                crossings = samples = 0;
                return;
            }
            check(rider.serverLevel() == origin && guest.serverLevel() == origin, "both riders wait in the departure dimension");
            // Put the test player next to the same terminal button a normal player uses.
            if (up && !rider.isPassenger()) rider.moveTo(Vec3.atBottomCenterOf(control.south(3)).add(0, 0, 2));
            if (up && !guest.isPassenger()) guest.moveTo(Vec3.atBottomCenterOf(control.south(3)).add(2, 0, 1));
            var terminal = (ElevatorTerminalMachine) MetaMachine.getMachine(origin, control);
            if (!terminal.isFormed() && terminal.checkPatternWithTryLock() && !terminal.isFormed()) terminal.onStructureFormed();
            if (!terminal.isFormed()) return;
            var trips = ElevatorTrips.get(server);
            if (!checkedBooking) {
                ElevatorTrips.scheduleAction(guest, terminal, 0, 0);
                var booking = ElevatorTrips.schedule(guest, terminal).get(0);
                check(booking.reserved() == 1 && booking.seats() == 2, "guest booked a UV passenger seat");
                checkedBooking = true;
            }
            if (route == heavy) {
                // The well can unload during the UV ride or the empty return.
                // Resolve the live GT hatch instead of modifying its detached old instance.
                var well = ElevatorTerminalLayout.heavyGroundDatum(HEAVY).offset(58, 8, -58);
                var pos = HeavyElevatorModules.driveController(well).offset(-6, 1, 0);
                ElevatorTrips.keep(ground, heavy.id, well);
                if (!ground.hasChunkAt(pos)) return;
                var current = (EnergyHatchPartMachine) MetaMachine.getMachine(ground, pos);
                if (traction != current) LogUtils.getLogger().info("ASTRA_ELEVATOR_CREW reloaded traction hatch");
                traction = current;
                check(traction != null, "live drive energy input");
            }
            if (route == heavy && !checkedTraction) {
                var probe = UUID.randomUUID();
                long initial = traction.energyContainer.getEnergyStored();
                int lane = trips.reserveFreight(server, heavy, probe, ElevatorTrips.Dock.GROUND);
                if (lane < 0) return; // The traction chunks or the GT drive may still be loading.
                check(lane == 7, "freight skipped all unpowered wells, including the closer preferred dock");
                check(traction.energyContainer.getEnergyStored() == initial, "reservation did not debit the hatch");
                trips.releaseFreight(heavy, lane, probe);
                checkedTraction = true;
            }
            if (route == heavy && !up && !checkedDispatch) {
                long charge = traction.energyContainer.getEnergyStored();
                UUID order = UUID.randomUUID();
                int lane = trips.reserveFreight(server, route, order, ElevatorTrips.Dock.ORBIT);
                if (lane < 0) return;
                if (!trips.moveFreight(server, route, lane, order, ElevatorTrips.Dock.ORBIT)) {
                    trips.releaseFreight(route,lane,order);
                    return;
                }
                returnOrder=order;
                returnLane=lane;
                check(traction.energyContainer.getEnergyStored() == charge - JOURNEY_ENERGY, "one debit for queued freight dispatch");
                checkedDispatch = true;
            }
            if (!(rider.getVehicle() instanceof ElevatorCabinEntity)) {
                if (!(up ? ElevatorTrips.board(rider, terminal, route == heavy ? -1 : 0) : ElevatorTrips.boardAtPlatform(rider))) return;
                if (!rider.isPassenger()) return; // Wait for the powered cabin summoned from orbit.
            }
            check(rider.getVehicle() instanceof ElevatorCabinEntity, "physical cabin attached at the platform");
            var car = (ElevatorCabinEntity) rider.getVehicle();
            if (route == heavy) {
                check(car.lane() == 6, "automatic boarding selected the only powered passenger well");
                if (!checkedExit) {
                    long charge = traction.energyContainer.getEnergyStored();
                    check(traction.energyContainer.removeEnergy(charge) == charge
                            && traction.energyContainer.getEnergyStored() == 0, "drained current hatch");
                    check(!HeavyElevatorModules.canDrawDriveEnergy(ground,
                            ElevatorTerminalLayout.heavyGroundDatum(HEAVY).offset(58, 8, -58), JOURNEY_ENERGY),
                            "depleted traction well rejects one journey");
                    check(car.countdown() == 0 && !car.moving(), "test cabin is stationary before boarding countdown");
                    rider.setShiftKeyDown(true);
                    car.useControls(rider);
                    rider.setShiftKeyDown(false);
                    check(!rider.isPassenger() && !trips.busy(heavy.id), "parked passenger safely exited after loss of power");
                    traction.energyContainer.addEnergy(charge);
                    checkedExit = true;
                    return;
                }
            }
            if (!guest.isPassenger() && !(up ? ElevatorTrips.board(guest, terminal, car.lane()) : ElevatorTrips.boardAtPlatform(guest))) return;
            check(guest.getVehicle() == car && car.seatIndex(rider.getUUID()) != car.seatIndex(guest.getUUID()),
                    "both players share a capsule with different seat numbers");
            if (journey == 0 && car.countdown() == 0) {
                var boarded = ElevatorTrips.schedule(rider, terminal).get(0);
                check(boarded.occupied() == 2 && boarded.reserved() == 0
                        && boarded.names().contains("AstraElevatorQA") && boarded.names().contains("AstraLiftGuest"),
                        "the panel reads both boarded names and consumed the booking");
            }
            if (car.countdown() == 0) {
                departureEnergy = route == heavy ? traction.energyContainer.getEnergyStored() : -1;
                departureCountdownTick = server.getTickCount();
                car.useControls(rider);
                check(car.countdown() == 60, "passenger service uses a three-second boarding countdown");
            }
            return;
        }
        if (journey == 4 && samples == 60) {
            if (rider.getVehicle() instanceof ElevatorCabinEntity car) car.discard();
            else {
                check(server.getTickCount() - journeyStarted < 250, "missing cabin recovered promptly");
                if (ElevatorTrips.get(server).busy(route.id)) return;
                check(rider.serverLevel() == ground && !rider.isPassenger() && rider.getY() < ground.getMaxBuildHeight()
                                && guest.serverLevel() == ground && !guest.isPassenger() && guest.getY() < ground.getMaxBuildHeight(),
                        "missing cabin recovered to the ground without leaving the player in the sky");
                if (!cargoDone) return;
                check(!ElevatorTrips.get(server).busy(route.id), "cabin loss cleared the saved lane claim");
                completed = true;
                LogUtils.getLogger().info("ASTRA_ELEVATOR_CREW PASS UV and heavy round trips, continuous mounts and emergency recovery");
                server.halt(false);
            }
            return;
        }
        check(rider.getVehicle() instanceof ElevatorCabinEntity, "passenger remained mounted throughout the ride");
        var car = (ElevatorCabinEntity) rider.getVehicle();
        check(vehicle.equals(car.getUUID()), "the same cabin UUID continued across dimensions");
        check(car.level() == rider.level(), "player and cabin share the same dimension");
        var expected = car.position().add(car.riderOffset(car.getYRot(), rider.getUUID()));
        var guestSeat = car.position().add(car.riderOffset(car.getYRot(), guest.getUUID()));
        check(rider.position().distanceToSqr(expected) < .04 && guest.getVehicle() == car
                        && guest.position().distanceToSqr(guestSeat) < .04 && expected.distanceToSqr(guestSeat) > .5,
                "both players stay at distinct interior positions through the crossing");
        double distance = car.distanceUp(car.getY());
        check(up ? distance >= lastDistance - .001 : distance <= lastDistance + .001, "monotonic cable position");
        check(Math.abs(lastDistance - distance) <= (route.isHeavyElevator() ? 14 : 25), "bounded cable movement each server tick");
        if (car.ground() != lastGround) crossings++;
        lastGround = car.ground();
        lastDistance = distance;
        samples++;
        if (car.moving()) {
            check(server.getTickCount() - journeyStarted < 1_100, "ride did not remain stuck waiting for a client handshake");
            return;
        }
        if (route == heavy && !up) {
            var well = ElevatorTerminalLayout.heavyGroundDatum(HEAVY).offset(58, 8, -58);
            var input = HeavyElevatorModules.driveController(well).offset(-6, 1, 0);
            ElevatorTrips.keep(ground, heavy.id, well);
            if (!ground.hasChunkAt(input)) return;
            var current = (EnergyHatchPartMachine)MetaMachine.getMachine(ground, input);
            long recovered = current.energyContainer.getEnergyStored() - energyAfterDeparture;
            long expectedRecovery = 2 * (JOURNEY_ENERGY / 10);
            if (recovered < expectedRecovery) {
                check(server.getTickCount() - journeyStarted < 1_150, "downhill cabin regeneration applied promptly");
                return;
            }
            ElevatorTrips.get(server).releaseFreight(route,returnLane,returnOrder);
            check(recovered == expectedRecovery, "passenger and empty cargo returns each credit exactly ten percent to their own well");
        }
        check(rider.serverLevel() == destination && crossings == 1, "one actual dimension handoff per journey");
        check(Math.abs(distance - (up ? ElevatorCabinEntity.LENGTH : 0)) < .01, "cabin arrived at the correct platform");
        check(samples >= (route.isHeavyElevator() ? 880 : 480), "entire ride used physical travel ticks");
        car.useControls(rider);
        check(!rider.isPassenger() && rider.serverLevel() == destination && car.isAlive(), "first exit leaves the guest's cabin intact");
        car.useControls(guest);
        check(!guest.isPassenger() && guest.serverLevel() == destination && !car.isAlive()
                        && rider.position().distanceToSqr(guest.position()) > .25,
                "last egress removes the cabin after using a distinct safe platform position");
        LogUtils.getLogger().info("ASTRA_ELEVATOR_CREW LEG {} {} ticks={}", route.isHeavyElevator() ? "heavy" : "UV", up ? "up" : "down", samples);
        journey++;
        rideDeparted = false;
    }

    private static ServerPlayer passenger(MinecraftServer server, ServerLevel level, UUID id, String name) {
        var actor = new ServerPlayer(server, level, new GameProfile(id, name));
        actor.connection = new ServerGamePacketListenerImpl(server, new Connection(PacketFlow.SERVERBOUND) {
            private final EmbeddedChannel channel = new EmbeddedChannel();
            @Override public io.netty.channel.Channel channel() { return channel; }
            @Override public void send(Packet<?> packet, PacketSendListener listener) { }
        }, actor) {
            @Override public void send(Packet<?> packet, PacketSendListener listener) { }
        };
        var suit = new ItemStack(LunarContent.COLD_EVA_SUIT.get());
        EvaSuitPower.receive(suit, EvaSuitPower.CAPACITY, false);
        actor.setItemSlot(EquipmentSlot.CHEST, suit);
        check(cn.minerealms.ImmersiveAstra.lunar.LunarEVA.protectedEntity(actor), "rider has charged breathing equipment");
        var start = STANDARD.offset(0, 0, 3);
        actor.moveTo(Vec3.atBottomCenterOf(start));
        level.getChunkAt(start);
        level.addNewPlayer(actor);
        return actor;
    }

    private static void assembleGround(ServerLevel level, BlockPos controller, ElevatorTerminalLayout layout) {
        for (int z = 0; z < layout.depth; z++) for (int y = 0; y < layout.height; y++) for (int x = 0; x < layout.width; x++) {
            char kind = layout.symbol(x, y, z);
            var block = switch (kind) {
                case 'C' -> layout.heavy ? ElevatorTerminals.heavyShell() : GTBlocks.CASING_STEEL_SOLID.get();
                case 'P', 'R' -> layout.heavy ? ElevatorTerminals.heavyFrame() : GTBlocks.CASING_STAINLESS_CLEAN.get();
                default -> Blocks.AIR;
            };
            if (block != Blocks.AIR) place(level, controller.offset(x - layout.controllerX(), y - 1, z), block);
        }
    }

    private static void buildTractionWell(ServerLevel level) throws Exception {
        var well = ElevatorTerminalLayout.heavyGroundDatum(HEAVY).offset(58, 8, -58);
        var controller = HeavyElevatorModules.driveController(well);
        var cells = HeavyElevatorModules.class.getDeclaredMethod("driveCell", int.class, int.class, int.class);
        cells.setAccessible(true);
        var hatchBlock = GTMachines.ENERGY_INPUT_HATCH_4A[GTValues.UHV].getBlock();
        for (int z = 0; z < 31; z++) for (int y = 0; y < 20; y++) for (int x = 0; x < 31; x++) {
            char kind = (Character) cells.invoke(null, x, y, z);
            var block = switch (kind) {
                case 'S' -> registeredBlock("immersiveastra:heavy_elevator_drive_mk_1", Blocks.AIR);
                case 'F' -> registeredBlock("gtca:ultra_high_strength_concrete_floor", GTBlocks.CASING_HSSE_STURDY.get());
                case 'B' -> registeredBlock("gtca:space_elevator_internal_structure", GTBlocks.CASING_STEEL_SOLID.get());
                case 'M' -> registeredBlock("gtca:space_elevator_motor_mk_1", GTBlocks.CASING_TUNGSTENSTEEL_GEARBOX.get());
                case 'C' -> registeredBlock("gtca:space_elevator_base_casing", GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get());
                case 'P' -> x == 9 && z == 0 ? hatchBlock
                        : registeredBlock("gtca:space_elevator_base_casing", GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get());
                default -> Blocks.AIR;
            };
            if (block != Blocks.AIR) place(level, controller.offset(x - 15, y - 1, z), block);
        }
        MetaMachine.getMachine(level, controller).setFrontFacing(Direction.NORTH);
        var hatchPos = controller.offset(-6, 1, 0);
        traction = (EnergyHatchPartMachine) MetaMachine.getMachine(level, hatchPos);
        traction.setFrontFacing(Direction.NORTH);
        traction.energyContainer.addEnergy(traction.energyContainer.getEnergyCapacity());
        check(traction.energyContainer.getEnergyStored() >= 4 * JOURNEY_ENERGY, "one powered well can fund four journeys");
    }

    private static Block registeredBlock(String key, Block fallback) {
        var block = ForgeRegistries.BLOCKS.getValue(net.minecraft.resources.ResourceLocation.parse(key));
        return block == null || block == Blocks.AIR ? fallback : block;
    }

    private static void place(ServerLevel level, BlockPos pos, Block block) {
        if (!level.hasChunkAt(pos)) level.getChunkAt(pos);
        level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private static void setup(MinecraftServer server, ServerLevel ground, ServerLevel orbit) throws Exception {
        placeController(ground, STANDARD, false);
        placeController(ground, HEAVY, true);
        var routes = StationData.get(server);
        standard = routes.reserveElevator(OWNER, STANDARD, false);
        heavy = routes.reserveElevator(OWNER, HEAVY, true);
        var standardPlayer = actor(server, ground);
        var layout = ElevatorTerminalLayout.ORBIT;
        var counts = new LinkedHashMap<Item, Integer>();
        for (int z = 0; z < layout.depth; z++) for (int y = 0; y < layout.height; y++) for (int x = 0; x < layout.width; x++) {
            var material = switch (layout.symbol(x, y, z)) {
                case 'S' -> ElevatorTerminals.orbitalControllerBlock(false);
                case 'C' -> GTBlocks.CASING_STEEL_SOLID.get();
                case 'P', 'R' -> GTBlocks.CASING_STAINLESS_CLEAN.get();
                default -> Blocks.AIR;
            };
            if (material != Blocks.AIR) counts.merge(material.asItem(), 1, Integer::sum);
        }
        for (var entry : counts.entrySet()) stock(standardPlayer, entry.getKey(), entry.getValue());
        check(HeavyElevatorConstruction.commissionStandard(ground, standard, standardPlayer), "paid UV commissioning");
        check(standardPlayer.getInventory().items.stream().allMatch(ItemStack::isEmpty), "standard blueprint materials consumed once");
        var heavyPlayer = actor(server, orbit);
        stock(heavyPlayer, HeavyElevatorConstruction.casingItem(), HeavyElevatorConstruction.PRICE);
        check(HeavyElevatorConstruction.request(orbit, heavy, heavyPlayer), "paid assembly of heavy route");
        var plan = Class.forName(HeavyElevatorConstruction.class.getName() + "$Plans").getDeclaredField("ORBITAL");
        plan.setAccessible(true);
        var first = ((java.util.List<?>) plan.get(null)).get(0);
        var placements = first.getClass().getDeclaredField("placements");
        placements.setAccessible(true);
        int cell = ((int[]) placements.get(first))[0];
        obstruction = heavy.anchor().offset((byte)cell, (byte)(cell >>> 8), (byte)(cell >>> 16));
        orbit.getChunkAt(obstruction);
        orbit.setBlockAndUpdate(obstruction, Blocks.DIAMOND_BLOCK.defaultBlockState());

        var history = HvProgramData.get(server);
        for (int index = 0; index < 4100; index++) {
            history.create(OWNER, UUID.randomUUID(), HvVehicle.P01, ground.dimension(), STANDARD).active = false;
        }
        check(history.capacity() && history.missions().size() >= 4100, "historical flights no longer occupy active capacity");
        LogUtils.getLogger().info("ASTRA_ELEVATOR_REGRESSION PASS active capacity with 4100 historical flights");
    }

    private static ServerPlayer actor(MinecraftServer server, ServerLevel level) {
        return new ServerPlayer(server, level, new GameProfile(OWNER, "Astra elevator verifier")) {
            @Override public void displayClientMessage(Component component, boolean overlay) { }
        };
    }

    private static void stock(ServerPlayer player, Item item, int count) {
        while (count > 0) {
            int amount = Math.min(item.getMaxStackSize(), count);
            check(player.getInventory().add(new ItemStack(item, amount)), "inventory room for terminal materials");
            count -= amount;
        }
    }

    private static void placeController(ServerLevel level, BlockPos pos, boolean heavy) {
        level.getChunkAt(pos);
        var key = net.minecraft.resources.ResourceLocation.parse("immersiveastra:"
                + (heavy ? "heavy_" : "") + "space_elevator_ground_terminal");
        Block block = ForgeRegistries.BLOCKS.getValue(key);
        check(block != null && block != Blocks.AIR, "loaded GT elevator controller " + key);
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        var machine = MetaMachine.getMachine(level, pos);
        check(machine instanceof ElevatorTerminalMachine, "native GT ground controller placed");
        machine.setFrontFacing(Direction.NORTH);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
