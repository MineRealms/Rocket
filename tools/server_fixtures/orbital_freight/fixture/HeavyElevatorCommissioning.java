package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.freight.HeavyElevatorCargoProbe;
import cn.minerealms.ImmersiveAstra.freight.LoopFacility;
import cn.minerealms.ImmersiveAstra.hv.HvMissionPurpose;
import cn.minerealms.ImmersiveAstra.hv.HvProgramData;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.rocket.S50CommissioningPad;
import cn.minerealms.ImmersiveAstra.station.LoopStation;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = IA.MODID)
public final class HeavyElevatorCommissioning {
    private static final UUID OWNER = UUID.nameUUIDFromBytes(new byte[]{45, 21, 13});
    private static final BlockPos GROUND = new BlockPos(512, 81, 512);
    private static final long EU_PER_TRIP = 16_777_216;
    private static final long MK1_BRAKING_RECOVERY = EU_PER_TRIP / 10;
    private static final int POWERED_LANE = 7;
    private static final String TEST = System.getProperty("astra.loop.stage", "");
    private static StationData.Station route;
    private static BlockPos inputHatch;
    private static S50CommissioningPad constructionFlight;
    private static HeavyElevatorCargoProbe cargo;
    private static int stage, startedAt;
    private static boolean done;

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (done || event.phase != TickEvent.Phase.END || !TEST.startsWith("commissioning")) return;
        var server = event.getServer();
        int now = server.getTickCount();
        if (now < 45) return;
        var ground = server.overworld();
        var orbit = server.getLevel(StationService.host(server));
        try {
            if (now > 13500) throw new IllegalStateException("Commissioning timeout at stage " + stage);
            switch (stage) {
                case 0 -> {
                    verifyS50Recipes(server);
                    if (TEST.equals("commissioningresume")) {
                        resumeDownbound(ground, orbit);
                        stage = 4;
                        return;
                    }
                    verifyBerthLocks(server, orbit);
                    LogUtils.getLogger().info("ASTRA_COMMISSIONING verified LuV recipes and H40 lock predicates");
                    var terminal = buildTerminal(ground);
                    var builder = builder(ground);
                    builder.setPos(GROUND.getX() + .5, GROUND.getY(), GROUND.getZ() - 1.5);
                    check(terminal.activate(builder), "formed ground terminal registered by survival owner");
                    route = terminal.route();
                    constructionFlight = new S50CommissioningPad(ground, builder);
                    inputHatch = buildDrive(ground);
                    LogUtils.getLogger().info("ASTRA_COMMISSIONING ground terminal and Mk I drive formed");
                    stage++;
                }
                case 1 -> {
                    if (constructionFlight != null) {
                        if (!constructionFlight.tick(route, orbit)) return;
                        constructionFlight = null;
                    }
                    if (!HeavyElevatorConstruction.complete(orbit, route)) return;
                    BlockPos target = ElevatorTerminalLayout.orbitalController(route.anchor(), true);
                    check(MetaMachine.getMachine(orbit, target) instanceof ElevatorTerminalMachine terminal && terminal.relayActive(),
                            "automatic builder produced a formed orbital terminal");
                    cargo = new HeavyElevatorCargoProbe(ground, GROUND.north(3), orbit, target.north(3), GROUND, OWNER);
                    LogUtils.getLogger().info("ASTRA_COMMISSIONING orbital terminal formed and upbound freight ordered");
                    startedAt = now;
                    stage++;
                }
                case 2 -> {
                    check(ElevatorTrips.get(server).snapshot(route).stream().allMatch(lane -> lane.remaining() == 0),
                            "unpowered drive may not dispatch");
                    if (now - startedAt < 120) return;
                    long fare = EU_PER_TRIP * 3;
                    check(energyHatch(ground).energyContainer.addEnergy(fare) == fare,
                            "charged for positioning plus two freight trips");
                    LogUtils.getLogger().info("ASTRA_COMMISSIONING confirmed unpowered hold; charged the Mk I drive");
                    stage++;
                }
                case 3 -> {
                    traceCargo(now, ground);
                    if (!cargo.arrived()) return;
                    check(energyHatch(ground).energyContainer.getEnergyStored() == EU_PER_TRIP + MK1_BRAKING_RECOVERY,
                            "empty positioning and first cargo trip debit two fares with one braking recovery");
                    LogUtils.getLogger().info("ASTRA_COMMISSIONING upbound receipt signed and eight items extracted");
                    BlockPos target = ElevatorTerminalLayout.orbitalController(route.anchor(), true);
                    cargo = new HeavyElevatorCargoProbe(orbit, target.north(4), ground, GROUND.north(4), GROUND, OWNER);
                    stage++;
                }
                case 4 -> {
                    traceCargo(now, ground);
                    if (!cargo.arrived()) return;
                    startedAt = now;
                    stage++;
                }
                case 5 -> {
                    long stored = energyHatch(ground).energyContainer.getEnergyStored();
                    if (stored == MK1_BRAKING_RECOVERY && now - startedAt < 200) return;
                    check(stored == 2 * MK1_BRAKING_RECOVERY,
                            "all three fares paid and both descents recovered energy");
                    done = true;
                    LogUtils.getLogger().info("ASTRA_COMMISSIONING PASS LuV recipes, H40 locks, paid UHV construction and native cargo 8 up / 8 down");
                    server.halt(false);
                }
                default -> throw new IllegalStateException("Unknown test stage");
            }
        } catch (Exception error) {
            done = true;
            LogUtils.getLogger().error("ASTRA_COMMISSIONING FAIL stage " + stage, error);
            server.halt(false);
        }
    }

    private static void resumeDownbound(ServerLevel ground, ServerLevel orbit) {
        ground.getChunkAt(GROUND);
        if (!(MetaMachine.getMachine(ground, GROUND) instanceof ElevatorTerminalMachine terminal))
            throw new IllegalStateException("Missing commissioned ground terminal in saved world");
        route = terminal.route();
        check(route != null && HeavyElevatorConstruction.complete(orbit, route)
                        && HeavyElevatorConstruction.delivered(ground, route) == HeavyElevatorConstruction.PRICE,
                "reloaded the completed S50 construction");
        BlockPos target = ElevatorTerminalLayout.orbitalController(route.anchor(), true);
        orbit.getChunkAt(target.north(3));
        check(HeavyElevatorCargoProbe.signedUpbound(orbit, target.north(3), OWNER), "reloaded eight signed upbound items");
        var well = tractionWell();
        for (var pos : BlockPos.betweenClosed(well.offset(-15, 0, -15), well.offset(15, 19, 15))) {
            if (MetaMachine.getMachine(ground, pos) instanceof EnergyHatchPartMachine) {
                inputHatch = pos.immutable();
                break;
            }
        }
        check(inputHatch != null && energyHatch(ground).energyContainer.getEnergyStored() == EU_PER_TRIP + MK1_BRAKING_RECOVERY,
                "reloaded two paid fares and one braking recovery");
        cargo = new HeavyElevatorCargoProbe(orbit, target.north(4), ground, GROUND.north(4), GROUND, OWNER);
        startedAt = ground.getServer().getTickCount();
        LogUtils.getLogger().info("ASTRA_COMMISSIONING reloaded upper receipt and began downbound freight");
    }

    private static void traceCargo(int now, ServerLevel ground) {
        if ((now - startedAt) % 400 != 0) return;
        var lane = ElevatorTrips.get(ground.getServer()).snapshot(route).get(POWERED_LANE);
        LogUtils.getLogger().info("ASTRA_COMMISSIONING stage={} poweredLane={} storedEU={} shipment={}",
                stage, lane, energyHatch(ground).energyContainer.getEnergyStored(), cargo.status());
    }

    private static EnergyHatchPartMachine energyHatch(ServerLevel ground) {
        ground.getChunk(inputHatch);
        return (EnergyHatchPartMachine) MetaMachine.getMachine(ground, inputHatch);
    }

    private static void verifyS50Recipes(MinecraftServer server) {
        for (String path : List.of("assembler/industry/luv/launch_complex", "assembler/industry/luv/s50_kit")) {
            var recipe = server.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath(IA.MODID, path));
            check(recipe.orElse(null) instanceof GTRecipe gt && gt.getInputEUt().voltage() == GTValues.VA[GTValues.LuV],
                    "runtime LuV recipe " + path);
        }
        check(server.getRecipeManager().byKey(ResourceLocation.parse("immersiveastra:assembler/industry/ev/launch_complex")).isEmpty(),
                "old EV controller recipe disabled");
        check(server.getRecipeManager().byKey(ResourceLocation.parse("immersiveastra:launch_vehicle_kit")).isEmpty(),
                "old kit crafting shortcut disabled");
    }

    private static void verifyBerthLocks(MinecraftServer server, ServerLevel orbit) throws Exception {
        var data = HvProgramData.get(server);
        var motherShip = StationData.get(server).reserve(OWNER, "H40 berth regression");
        LoopStation.build(orbit, motherShip);
        motherShip.fuel = 100_000;
        motherShip.oxidizer = 180_000;
        var station = motherShip.id;
        var heavy = data.create(OWNER, UUID.randomUUID(), HvVehicle.H40, server.overworld().dimension(), GROUND);
        heavy.station = station;
        heavy.purpose = HvMissionPurpose.FREIGHT;
        heavy.phase = "COUNTDOWN";
        check(StationService.hasServiceFlight(server, station, null), "station departure sees inbound heavy freight");
        check(!StationService.depart(motherShip, OWNER, "moon", orbit)
                        && motherShip.failure.equals("Wait for the uncrewed service flight to return"),
                "actual station departure rejected the active H40 flight");
        check(!StationService.hasStandardServiceFlight(server, station, null), "ordinary service berth still independent");
        var berths = cn.minerealms.ImmersiveAstra.station.StationBerths.get(server);
        var heavyPort = cn.minerealms.ImmersiveAstra.station.StationBerths.Port.H1;
        var standardPort = cn.minerealms.ImmersiveAstra.station.StationBerths.Port.F1;
        var waiting = UUID.randomUUID();
        check(berths.reserve(station, heavy.entity, heavyPort) == heavyPort
                        && berths.reserve(station, waiting, heavyPort) == null,
                "second H40 must wait for the same physical berth");
        check(berths.reserve(station, waiting, standardPort) == standardPort, "ordinary freight has an independent berth");
        berths.release(station, waiting);
        berths.release(station, heavy.entity);
        check(berths.reserve(station, waiting, heavyPort) == heavyPort, "next ship can reserve after release");
        berths.release(station, waiting);
        heavy.phase = "PAD";
        check(!StationService.hasServiceFlight(server, station, null), "hold releases the lock");
        check(StationService.depart(motherShip, OWNER, "moon", orbit), "station may depart after hold");
        heavy.active = false;
        data.setDirty();
    }

    private static ElevatorTerminalMachine buildTerminal(ServerLevel ground) {
        var layout = ElevatorTerminalLayout.HEAVY_GROUND;
        var controller = LoopFacility.block("immersiveastra:heavy_space_elevator_ground_terminal");
        for (int z = 0; z < layout.depth; z++) for (int y = 0; y < layout.height; y++) for (int x = 0; x < layout.width; x++) {
            var block = switch (layout.symbol(x, y, z)) {
                case 'S' -> controller;
                case 'C' -> ElevatorTerminals.heavyShell();
                case 'P', 'R' -> ElevatorTerminals.heavyFrame();
                default -> null;
            };
            if (block != null) ground.setBlockAndUpdate(GROUND.offset(x - layout.controllerX(), y - 1, z), block.defaultBlockState());
        }
        var machine = (ElevatorTerminalMachine) MetaMachine.getMachine(ground, GROUND);
        LoopFacility.facing(machine, Direction.NORTH);
        LoopFacility.form(machine);
        check(machine.isFormed(), "heavy ground multiblock formed");
        return machine;
    }

    private static BlockPos buildDrive(ServerLevel level) throws ReflectiveOperationException {
        var well = tractionWell();
        var casing = addon("space_elevator_base_casing", GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get());
        var brace = addon("space_elevator_internal_structure", GTBlocks.CASING_STEEL_SOLID.get());
        var motor = addon("space_elevator_motor_mk_1", GTBlocks.CASING_TUNGSTENSTEEL_GEARBOX.get());
        var foundation = addon("ultra_high_strength_concrete_floor", GTBlocks.CASING_HSSE_STURDY.get());
        BlockPos input = null;
        var cells = HeavyElevatorModules.class.getDeclaredMethod("driveCell", int.class, int.class, int.class);
        cells.setAccessible(true);
        for (int z = 0; z < 31; z++) for (int y = 0; y < 20; y++)
            for (int x = 0; x < 31; x++) {
                var pos = well.offset(x - 15, y, z - 15);
                var cell = (Character) cells.invoke(null, x, y, z);
                Block block = switch (cell) {
                    case 'S' -> LoopFacility.block("immersiveastra:heavy_elevator_drive_mk_1");
                    case 'F' -> foundation;
                    case 'C', 'P' -> casing;
                    case 'B' -> brace;
                    case 'M' -> motor;
                    default -> null;
                };
                if (cell == 'P' && input == null) {
                    input = pos;
                    block = GTMachines.ENERGY_INPUT_HATCH[GTValues.UHV].getBlock();
                }
                if (block != null) level.setBlockAndUpdate(pos, block.defaultBlockState());
            }
        var drive = (HeavyElevatorModuleMachine.Drive) MetaMachine.getMachine(level, HeavyElevatorModules.driveController(well));
        LoopFacility.facing(drive, Direction.NORTH);
        LoopFacility.form(drive);
        check(drive.isFormed(), "native GT traction well formed");
        return input;
    }

    private static BlockPos tractionWell() {
        var lane = ElevatorTrips.laneOffset(true, POWERED_LANE);
        return ElevatorTerminalLayout.heavyGroundDatum(GROUND)
                .offset(Integer.signum(lane.getX()) * 58, 8, Integer.signum(lane.getZ()) * 58);
    }

    private static Block addon(String path, Block fallback) {
        Block block = ForgeRegistries.BLOCKS.getValue(ResourceLocation.fromNamespaceAndPath("gtca", path));
        return block == null || block == Blocks.AIR ? fallback : block;
    }

    private static ServerPlayer builder(ServerLevel level) {
        return new ServerPlayer(level.getServer(), level, new GameProfile(OWNER, "Astra elevator verifier")) {
            @Override public void displayClientMessage(Component message, boolean overlay) {}
        };
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
