package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import cn.minerealms.ImmersiveAstra.environment.settlement.HabitatCivic;
import net.minecraft.world.entity.player.Player;
import cn.minerealms.ImmersiveAstra.platform.forge.UniverseClockSavedData;
import cn.minerealms.ImmersiveAstra.station.airlock.StationPressure;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.registries.ForgeRegistries;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static cn.minerealms.ImmersiveAstra.station.StationModule.*;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;

/** Opt-in fixture for an isolated test world. Uses real GT controllers, inventories and recipe ticks. */
final class StationModuleVerification {
    private static final String NAME = "S-0 Modular Verification";
    private static final UUID ACTOR = UUID.nameUUIDFromBytes("OfflinePlayer:Dev".getBytes(StandardCharsets.UTF_8));

    private StationModuleVerification() {}

    static void commands(RegisterCommandsEvent event) {
        IaCommands.mount(event.getDispatcher(), IaCommands.admin().then(Commands.literal("station")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("build").executes(context -> execute(context.getSource(), "build")))
                .then(Commands.literal("respawn").executes(context -> execute(context.getSource(), "respawn")))
                .then(Commands.literal("hold").executes(context -> execute(context.getSource(), "hold")))
                .then(Commands.literal("verify").executes(context -> execute(context.getSource(), "verify")))
                .then(Commands.literal("inspect").executes(context -> execute(context.getSource(), "inspect")))
                .then(Commands.literal("photo").executes(context -> execute(context.getSource(), "photo")))));
    }

    private static int execute(CommandSourceStack source, String action) {
        var server = source.getServer();
        var level = server.getLevel(StationService.host(server));
        try {
            check(level != null, "station dimension unavailable");
            var data = StationData.get(server);
            var owner = source.getPlayer() == null ? ACTOR : source.getPlayer().getUUID();
            var station = data.owned(owner).stream().filter(found -> found.name.equals(NAME)).findFirst().orElse(null);
            if (action.equals("build") || action.equals("respawn")) {
                check(station == null, "fixture already exists for this player");
                station = data.reserve(owner, NAME);
                buildCore(level, station);
                if (action.equals("respawn")) verifyRespawnAnchors(level, station);
                else finishFixture(level, station);
                data.setDirty();
            } else {
                check(station != null, "fixture missing");
                if (action.equals("hold")) hold(level, station);
                else if (action.equals("verify")) verify(level, station);
                else if (action.equals("inspect")) inspect(level, station);
                else {
                    var player = source.getPlayerOrException();
                    var anchor = station.anchor();
                    StationVisibility.publish(server);
                    player.setGameMode(GameType.SPECTATOR);
                    double distance = station.layout() == StationLayout.EXTENDED ? 56 : 32;
                    player.teleportTo(level, anchor.getX() + distance + .5, anchor.getY() + distance * .65,
                            anchor.getZ() + station.layout().nodeZ - distance, 45, 25);
                }
            }
            source.sendSuccess(() -> Component.literal("ASTRA_STATION_MODULES PASS " + action), false);
            return 1;
        } catch (Exception error) {
            com.mojang.logging.LogUtils.getLogger().error("Station module fixture failed in {}", action, error);
            source.sendFailure(Component.literal("ASTRA_STATION_MODULES FAIL " + action + " " + error.getMessage()));
            return 0;
        }
    }

    private static void buildCore(ServerLevel level, StationData.Station station) {
        var anchor = station.anchor();
        hold(level, station);
        for (var cell : StationTemplate.cells(station)) level.setBlock(anchor.offset(cell.local()), cell.state(), 2);
        var core = (StationMachine)MetaMachine.getMachine(level, station.core());
        core.setFrontFacing(Direction.NORTH);
        form(core);
        station.cursor = StationTemplate.cells(station).size();
        station.energy = 400_000;
        station.oxygen = station.absorber = 3600;
        station.status = StationData.Status.READY;
    }

    private static void verifyRespawnAnchors(ServerLevel level, StationData.Station station) {
        var crew = fixtureCrew(level, station);
        var earth = level.getServer().overworld();
        BlockPos earthSpawn = earth.getSharedSpawnPos();
        crew.setRespawnPosition(earth.dimension(), earthSpawn, 0, false, false);
        buildModule(level, station, HV_WORKSHOP);
        BlockPos a = placementForRespawnTest(level, station);
        placeAndUseAnchor(level, crew, a);
        check(earthSpawn.equals(crew.getRespawnPosition()) && earth.dimension().equals(crew.getRespawnDimension()),
                "HV station must leave the existing spawn alone");
        level.removeBlock(a, false);

        buildModule(level, station, EV_WORKSHOP);
        placeAndUseAnchor(level, crew, a);
        check(a.equals(crew.getRespawnPosition()) && level.dimension().equals(crew.getRespawnDimension()),
                "EV station must bind its anchor");
        check(Player.findRespawnPositionAndUseSpawnBlock(level, a, 0, false, false).isPresent(),
                "Vanilla death respawn must resolve a safe landing beside the EV anchor");

        BlockPos b = placementForRespawnTest(level, station);
        placeAndUseAnchor(level, crew, b);
        check(!a.equals(b) && b.equals(crew.getRespawnPosition()), "The latest activated anchor must replace the first one");
        check(Player.findRespawnPositionAndUseSpawnBlock(level, b, 0, false, false).isPresent(),
                "Latest anchor must resolve to a landing");
        level.removeBlock(b, false);
        check(Player.findRespawnPositionAndUseSpawnBlock(level, b, 0, false, false).isEmpty(),
                "A broken anchor must fall back to vanilla world spawn");
        level.removeBlock(a, false);
    }

    private static BlockPos placementForRespawnTest(ServerLevel level, StationData.Station station) {
        for (BlockPos pos : BlockPos.betweenClosed(station.anchor().offset(-2, 1, -7), station.anchor().offset(5, 1, 8))) {
            if (!level.isEmptyBlock(pos) || !Habitats.sample(level, pos).breathable()) continue;
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos feet = pos.relative(direction);
                if (level.isEmptyBlock(feet) && level.isEmptyBlock(feet.above())
                        && level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                        && Habitats.sample(level, feet).breathable() && Habitats.sample(level, feet.above()).breathable()) {
                    return pos.immutable();
                }
            }
        }
        throw new IllegalStateException("No sealed respawn anchor site in verification station");
    }

    private static void placeAndUseAnchor(ServerLevel level, net.minecraftforge.common.util.FakePlayer actor, BlockPos pos) {
        var state = HabitatCivic.RESPAWN_ANCHOR.get().defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        state.use(level, actor, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    private static void hold(ServerLevel level, StationData.Station station) {
        StationService.stationChunks(station).forEach(chunk -> {
            level.setChunkForced(chunk.x, chunk.z, true);
            level.getChunk(chunk.x, chunk.z);
        });
    }

    private static void finishFixture(ServerLevel level, StationData.Station station) {
        var anchor = station.anchor();
        buildModule(level, station, HV_WORKSHOP);
        check(StationModules.upgraded(level, station, HV_WORKSHOP, true), "HV workshop connected");
        check(StationModules.installedStage(level, station).equals("hv"), "HV stage reported at starter station");
        check(!StationModules.canRunNativeMultiblock(level, anchor), "HV blocked industrial processing");
        buildModule(level, station, EV_WORKSHOP);
        check(StationModules.upgraded(level, station, EV_WORKSHOP, true), "EV workshop connected");
        check(StationModules.installedStage(level, station).equals("ev"), "EV stage requires the upgraded workshop");
        check(!StationModules.canRunNativeMultiblock(level, anchor), "EV blocked industrial processing");
        buildModule(level, station, ASSEMBLY);
        check(StationModules.canRunNativeMultiblock(level, anchor), "IV unlocked industrial processing");
        check(StationModules.installedStage(level, station).equals("iv"), "IV stage requires the assembly bay");
        buildModule(level, station, GRAVITY);
        buildModule(level, station, SMELTERY);
        var crew = fixtureCrew(level, station);
        check(!station.hasDeck(1) && StationModules.at(level, station, VACUUM, StationServiceModule.class) == null,
                "starter reserves the upper deck for commissioning");
        check(StationTemplate.cells(station).size() < 856, "HV starter must ship fewer blocks than the complete legacy station");
        com.mojang.logging.LogUtils.getLogger().info("ASTRA_STATION_STARTER cells={} upper={} lower={}",
                StationTemplate.cells(station).size(), StationTemplate.expansionCells(1).size(), StationTemplate.expansionCells(2).size());
        commission(level, station, crew, 1);
        for (var module : new StationModule[]{VACUUM, MATERIALS, GRAVITY_CONTROL}) buildModule(level, station, module);
        commission(level, station, crew, 2);
        for (var module : new StationModule[]{PRECISION, CLEANROOM}) buildModule(level, station, module);
        verifySharing(level, station);
        StationFlightAccessVerification.verify(level, station);
        level.setBlock(anchor.offset(-1, 1, 9), StationEquipment.POWER_COUPLER.get().defaultBlockState(), 2);
        level.setBlock(anchor.offset(5, 1, 9), StationEquipment.POWER_COUPLER.get().defaultBlockState(), 2);
        level.setBlock(anchor.offset(8, 2, 9), StationEquipment.RADIATOR.get().defaultBlockState(), 2);
        level.setBlock(anchor.offset(9, 2, 9), StationEquipment.RADIATOR.get().defaultBlockState(), 2);
        StationUtilities.measure(level, station);
        check(station.busCount == 2 && station.radiatorCount == 2, "connected auxiliary grid and radiator chain detected");
        station.energy = 2_000_000;
        StationService.keep(level.getServer(), station, true);
    }

    private static net.minecraftforge.common.util.FakePlayer fixtureCrew(ServerLevel level, StationData.Station station) {
        return net.minecraftforge.common.util.FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(station.owner, "StationCrew"));
    }

    private static void verifySharing(ServerLevel level, StationData.Station station) {
        var data = StationData.get(level.getServer());
        UUID guest = UUID.randomUUID();
        check(!station.accessible(guest), "new station is private");
        check(!data.setRole(station, guest, guest, StationData.Role.CREW, true), "only owner can grant a role");
        check(data.setRole(station, station.owner, guest, StationData.Role.VISITOR, true), "guest admitted");
        check(station.accessible(guest) && !station.canAdjustLighting(guest) && !station.canDock(guest),
                "passenger access does not grant lighting or pilot access");
        check(data.setRole(station, station.owner, guest, StationData.Role.CREW, true), "crew role granted");
        check(station.canAdjustLighting(guest) && station.canDock(guest) && !station.canBuild(guest)
                && !station.canAccessCargo(guest), "crew can dock and adjust lights");
        check(data.setRole(station, station.owner, guest, StationData.Role.CARGO, true), "cargo role granted");
        var restored = StationData.Station.load(station.save());
        check(restored.canAccessCargo(guest) && !restored.canBuild(guest), "cargo grant persists independently");
        check(data.setRole(station, station.owner, guest, StationData.Role.CARGO, false), "cargo grant revoked");
        check(data.setRole(station, station.owner, guest, StationData.Role.CREW, false), "crew role revoked");
        check(station.accessible(guest) && !station.canAdjustLighting(guest) && !station.canAccessCargo(guest),
                "visitor retains passage alone");
        check(data.setRole(station, station.owner, guest, StationData.Role.VISITOR, false)
                && !station.accessible(guest), "final grant revoked");
    }

    private static void commission(ServerLevel level, StationData.Station station, net.minecraftforge.common.util.FakePlayer crew, int deck) {
        crew.setGameMode(GameType.CREATIVE);
        StationExpansion.order(level, station, crew, deck);
        check(station.expansionJob == deck, "deck " + deck + " order accepted");
        var first = station.anchor().offset(StationTemplate.expansionCells(deck).get(0).local());
        var lampBack = StationTemplate.expansionCells(deck).stream()
                .filter(cell -> cell.state().is(StationBlocks.CASING.get()))
                .map(cell -> station.anchor().offset(cell.local())).findFirst().orElseThrow();
        check(!StationTemplate.isLightingMount(level, station, lampBack), "unbuilt deck cannot supply lighting");
        level.setBlock(first, Blocks.STONE.defaultBlockState(), 2);
        StationExpansion.tick(level, station);
        check(station.expansionCursor == 0 && !station.hasDeck(deck), "expansion waits for an obstructed site");
        level.removeBlock(first, false);
        int ticks = StationTemplate.expansionCells(deck).size() / 8 + 1;
        for (int tick = 0; tick < ticks; tick++) StationExpansion.tick(level, station);
        check(station.expansionJob == 0 && station.hasDeck(deck), "deck " + deck + " construction completed");
        check(StationTemplate.isLightingMount(level, station, lampBack), "completed deck can supply lighting");
    }

    private static void buildModule(ServerLevel level, StationData.Station station, StationModule module) {
        var layout = station.layout();
        for (int depth = module.startDepth(layout); depth < module.length(layout); depth++) {
            for (int y = module.min(layout); y <= module.max(layout); y++) {
                for (int column = module.min(layout); column <= module.max(layout); column++) {
                    placeModuleCell(level, station, module, depth, y, column);
                }
            }
        }
        form((MultiblockControllerMachine)MetaMachine.getMachine(level, module.position(station.anchor(), layout)));
    }

    private static void placeModuleCell(ServerLevel level, StationData.Station station, StationModule module, int depth, int y, int column) {
        var layout = station.layout();
        char cell = module.symbol(column, y, depth, layout);
        if (cell == ' ' || cell == 'A') return;
        var state = switch (cell) {
            case 'S' -> StationModules.machine(module).getBlock().defaultBlockState();
            case 'C' -> StationBlocks.CASING.get().defaultBlockState();
            case 'F' -> StationBlocks.CASING.get().defaultBlockState();
            case 'R' -> StationBlocks.RIB.get().defaultBlockState();
            case 'P', 'D' -> StationBulkhead.panel(module.facing(layout).getAxis());
            case 'W' -> StationBlocks.WINDOW.get().defaultBlockState();
            case 'G' -> StationEquipment.FIELD_PANEL.get().defaultBlockState();
            case 'E', 'I', 'O', 'L' -> StationModules.part(module, cell).defaultBlockState();
            default -> throw new IllegalArgumentException("Unexpected station module cell " + cell);
        };
        var pos = module.cell(station.anchor(), column, y, depth, layout);
        level.setBlock(pos, state, 2);
        var machine = MetaMachine.getMachine(level, pos);
        if (machine != null) machine.setFrontFacing(module.facing(layout));
        if (machine instanceof EnergyHatchPartMachine hatch) hatch.energyContainer.addEnergy(hatch.energyContainer.getEnergyCapacity());
    }

    private static void form(MultiblockControllerMachine controller) {
        check(controller != null && controller.checkPatternWithLock(), "pattern did not match");
        if (!controller.isFormed() || controller.getParts().isEmpty()) controller.onStructureFormed();
        check(controller.isFormed(), "controller not formed");
    }

    private static Item item(String id) { return ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("immersiveastra:" + id)); }

    private static void verifyVerticalTransfer(ServerLevel level, StationData.Station station, Player crew) {
        var anchor = station.anchor();
        var layout = station.layout();
        check(StationTemplate.matches(level, station), "starter remains intact after all industrial modules are installed");
        for (var direction : Direction.values()) {
            var local = StationTopology.port(layout, StationTopology.CENTER_Y, direction).lower();
            if (station.openPassages && (direction == Direction.NORTH || direction.getAxis().isVertical())) {
                check(level.isEmptyBlock(anchor.offset(local)), "connected ports open directly into the network");
            } else {
                check(level.getBlockState(anchor.offset(local)).is(StationBlocks.BULKHEAD.get()), "unused or modular ports retain their seals");
            }
        }
        check(StationModule.VACUUM.position(anchor, layout).getY() > station.core().getY()
                && StationModule.CLEANROOM.position(anchor, layout).getY() < station.core().getY(), "industrial decks occupy three elevations");
        for (var direction : java.util.List.of(Direction.UP, Direction.DOWN)) {
            var opening = anchor.offset(StationTopology.port(layout, StationTopology.CENTER_Y, direction).lower());
            var gate = StationTopology.gate(station, opening);
            check(gate != null && gate.axis() == Direction.Axis.Y && gate.panels().size() == 2, "paired vertical hatches");
            if (!station.openPassages)
                check(StationTopology.cycle(level, station, gate, true), "legacy shaft opens without breaching pressure");
            check(StationTopology.pressure(level, station).habitable().containsAll(gate.panels()), "shaft stays pressurized");
            if (!station.openPassages)
                check(StationTopology.cycle(level, station, gate, false), "legacy vertical bulkhead closes");
        }
        for (var module : StationModule.values()) {
            if (module == EV_WORKSHOP) continue;
            var port = StationTopology.port(layout, module);
            var gate = StationTopology.gate(station, anchor.offset(port.lower()));
            check(gate != null && StationModules.formedAtPort(level, station, module), module + " is formed at its berth");
            var opened = StationTopology.pressure(level, station, gate);
            check(opened.habitable().containsAll(gate.panels()), module + " would leak at "
                    + opened.breaches().stream().map(pos -> pos.subtract(anchor)).toList());
            check(StationTopology.cycle(level, station, gate, true), module + " opens onto its pressurized node");
            check(StationTopology.pressure(level, station).habitable().containsAll(gate.panels()),
                    module + " stays pressurized with both bulkheads open");
            var passage = port.lower().relative(port.outward(), layout.moduleOffset / 2);
            var aft = module.cell(BlockPos.ZERO, 3, 2, module.length(layout) - 2, layout);
            var pressure = StationTopology.pressure(level, station).habitable();
            check(pressure.contains(passage) && pressure.contains(aft), module + " is sealed from the corridor to the aft compartment");
            check(StationTopology.cycle(level, station, gate, false), module + " bulkhead isolates the machine room");
        }
        for (var cell : StationTemplate.cells(station)) {
            check(!(cell.state().getBlock() instanceof DoorBlock) && !cell.state().is(Blocks.IRON_TRAPDOOR)
                    && (!station.openPassages || !cell.state().is(Blocks.LADDER)), "starter uses clear passages and external pressure seals");
        }
        if (station.openPassages) {
            var layoutStart = layout.serviceLength - 1;
            for (int z = layoutStart; z <= layout.nodeZ - 2; z++) {
                var local = new BlockPos(2, 1, z);
                check(level.isEmptyBlock(anchor.offset(local)) && !level.isEmptyBlock(anchor.offset(local.above())),
                        "service tunnel keeps a straight one-block airway");
                check(StationTopology.pressure(level, station).habitable().contains(local), "service tunnel retains pressure");
                var feet = Vec3.atBottomCenterOf(anchor.offset(local));
                var low = crew.getDimensions(Pose.SWIMMING);
                check(level.noCollision(crew, low.makeBoundingBox(feet).deflate(1e-7))
                                && level.noCollision(crew, low.makeBoundingBox(feet.add(0, 0, .5)).deflate(1e-7)),
                        "the swimming player fits both inside the airway and across its cell boundary");
                check(!level.noCollision(crew, crew.getDimensions(Pose.STANDING).makeBoundingBox(feet).deflate(1e-7)),
                        "the airway requires a low pose");
            }
        }
        var blank = StationTopology.gate(station,
                anchor.offset(StationTopology.port(layout, StationTopology.CENTER_Y + layout.levelSpacing, Direction.WEST).lower()));
        check(blank != null && !StationTopology.cycle(level, station, blank, true), "unused port cannot open into space");
    }

    private static void verify(ServerLevel level, StationData.Station station) {
        var bay = StationModules.at(level, station, ASSEMBLY, StationIndustrialBay.class);
        var gravity = StationModules.at(level, station, GRAVITY, StationServiceModule.class);
        check(bay != null && gravity != null, "assembly and gravity controllers required");
        check(gravity.available(true), "powered gravity required: " + gravity.serviceIssue(true) + "; parts=" + gravity.getParts().size());
        check(StationModules.processorConnected(level, station, MATERIALS, true), "LuV bay formed");
        check(StationModules.processorConnected(level, station, PRECISION, true), "ZPM bay formed");
        check(StationModules.at(level, station, VACUUM, StationServiceModule.class).available(true), "vacuum ready");
        check(StationModules.at(level, station, CLEANROOM, StationServiceModule.class).available(true), "cleanroom ready");
        var anchor = station.anchor();
        check(level.getBlockState(anchor.offset(5, 5, 3)).isAir(), "core corner lies outside the hull");
        var inside = net.minecraft.world.phys.Vec3.atCenterOf(anchor.offset(2, 2, 3));
        var window = anchor.offset(5, 2, 3);
        check(StationPressure.habitable(level, station, inside), "cylindrical core sealed");
        var glass = level.getBlockState(window);
        level.setBlock(window, Blocks.AIR.defaultBlockState(), 2);
        StationPressure.invalidate(level, station);
        check(!StationPressure.habitable(level, station, inside), "curved sidewall breach detected");
        level.setBlock(window, glass, 2);
        StationPressure.invalidate(level, station);
        check(StationPressure.habitable(level, station, inside), "closed breach restores pressure");
        var crew = fixtureCrew(level, station);
        check(StationTemplate.dockTransfer(level, station, crew) != null, "moored crew can arrive inside the service module");
        verifyVerticalTransfer(level, station, crew);
        var link = anchor.offset(StationTopology.port(station.layout(), ASSEMBLY).lower());
        var cap = level.getBlockState(link);
        level.setBlock(link, Blocks.AIR.defaultBlockState(), 3);
        check("link".equals(bay.connectionIssue(true)), "missing link blocked");
        level.setBlock(link, cap, 3);
        GTRecipe recipe = recipe(level, ASSEMBLY, "calibrated_rail");
        var input = (ItemBusPartMachine)MetaMachine.getMachine(level, ASSEMBLY.cell(anchor, 1, 1, 0, station.layout()));
        var output = (ItemBusPartMachine)MetaMachine.getMachine(level, ASSEMBLY.cell(anchor, 4, 1, 0, station.layout()));
        input.getInventory().insertItemInternal(0, new ItemStack(item("orbital_mount"), 2), false);
        input.getInventory().insertItemInternal(1, com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper.get(plate, GTMaterials.Titanium, 4), false);
        var door = GRAVITY.cell(anchor, 3, 1, 0, station.layout());
        var closed = level.getBlockState(door);
        level.setBlock(door, closed.setValue(BlockStateProperties.OPEN, true), 2);
        check(!bay.beforeWorking(recipe) && input.getInventory().getStackInSlot(0).getCount() == 2, "invalid start preserved inputs");
        level.setBlock(door, closed, 2);
        bay.recipeLogic.setupRecipe(recipe);
        check(bay.recipeLogic.getLastRecipe() != null && input.getInventory().getStackInSlot(0).isEmpty(), "started exactly one batch");
        for (int i = 0; i < 10; i++) poweredTick(bay);
        int progress = bay.recipeLogic.getProgress();
        check(progress > 0, "active batch advanced");
        level.setBlock(door, closed.setValue(BlockStateProperties.OPEN, true), 2);
        for (int i = 0; i < 10; i++) poweredTick(bay);
        check(bay.recipeLogic.getProgress() == progress && output.getInventory().getStackInSlot(0).isEmpty(), "open hatch froze batch");
        level.setBlock(door, closed, 2);
        bay.getEnergyContainer().removeEnergy(bay.getEnergyContainer().getEnergyStored());
        for (int i = 0; i < 10; i++) bay.recipeLogic.serverTick();
        check(bay.recipeLogic.getProgress() == progress, "power loss froze batch");
        for (int i = 0; i < recipe.duration + 100; i++) poweredTick(bay);
        var result = output.getInventory().getStackInSlot(0);
        check(result.is(item("orbital_calibrated_rail")) && result.getCount() == 4, "one resumed output batch");
        verifyMaterials(level, station);
        verifyOrbitalProduction(level, station, bay, input, output, door);
        verifyEngineering(level, station);
        verifyGravityAndAnnex(level, station, crew);
        verifyScience(level, station);
        verifySampling(level, station);
    }

    private static GTRecipe recipe(ServerLevel level, StationModule module, String name) {
        var id = ResourceLocation.parse("immersiveastra:" + module.id + "/station_modules/" + name);
        return (GTRecipe)level.getRecipeManager().byKey(id).orElseThrow();
    }

    private static void verifyMaterials(ServerLevel level, StationData.Station station) {
        var anchor = station.anchor();
        var bay = StationModules.at(level, station, MATERIALS, StationIndustrialBay.class);
        var input = (ItemBusPartMachine)MetaMachine.getMachine(level, MATERIALS.cell(anchor, 1, 1, 0, station.layout()));
        var output = (ItemBusPartMachine)MetaMachine.getMachine(level, MATERIALS.cell(anchor, 4, 1, 0, station.layout()));
        var hatch = (FluidHatchPartMachine)MetaMachine.getMachine(level, MATERIALS.cell(anchor, 1, 2, 0, station.layout()));
        input.getInventory().insertItemInternal(0, new ItemStack(item("orbital_calibrated_rail"), 2), false);
        input.getInventory().insertItemInternal(1, com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper.get(plate, GTMaterials.NiobiumTitanium, 4), false);
        check(hatch.tank.fill(GTMaterials.Polybenzimidazole.getFluid(576), FluidAction.EXECUTE) == 576, "LuV hatch accepted fluid");
        var recipe = recipe(level, MATERIALS, "microgravity_substrate");
        bay.recipeLogic.setupRecipe(recipe);
        check(hatch.tank.getFluidInTank(0).isEmpty(), "LuV batch consumed fluid");
        for (int i = 0; i < recipe.duration + 100; i++) poweredTick(bay);
        var result = output.getInventory().getStackInSlot(0);
        check(result.is(item("orbital_microgravity_substrate")) && result.getCount() == 4, "LuV vacuum processed one batch");
    }

    private static void verifyOrbitalProduction(ServerLevel level, StationData.Station station, StationIndustrialBay assembly,
                                                ItemBusPartMachine input, ItemBusPartMachine output, BlockPos gravityDoor) {
        var laminate = AstraIndustryRecipes.PRESSURE_LAMINATE.get();
        var ring = AstraIndustryRecipes.ORBITAL_LOAD_RING.get();
        var panel = AstraIndustryRecipes.ORBITAL_THERMAL_PANEL.get();
        var ringRecipe = recipe(level, ASSEMBLY, "load_ring");
        var closed = level.getBlockState(gravityDoor);
        level.setBlock(gravityDoor, closed.setValue(BlockStateProperties.OPEN, true), 2);
        check(!assembly.beforeWorking(ringRecipe), "new load-ring recipe requires gravity through GT recipe data");
        level.setBlock(gravityDoor, closed, 2);

        feed(input, new ItemStack(item("orbital_mount"), 2), new ItemStack(laminate, 2),
                com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper.get(plate, GTMaterials.Titanium, 4));
        runBatch(assembly, ringRecipe);
        var rings = take(output, ring, 2);

        feed(input, new ItemStack(laminate, 2),
                com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper.get(plate, GTMaterials.Copper, 4),
                com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper.get(plate, GTMaterials.Aluminium, 4));
        runBatch(assembly, recipe(level, ASSEMBLY, "thermal_panel"));
        var panels = take(output, panel, 4);

        feed(input, rings.split(1), new ItemStack(StationBlocks.CASING_ITEM.get(), 4),
                com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper.get(plate, GTMaterials.Rubber, 4));
        runBatch(assembly, recipe(level, ASSEMBLY, "bulkhead_batch"));
        take(output, StationBlocks.BULKHEAD_ITEM.get(), 8);

        var anchor = station.anchor();
        var materials = StationModules.at(level, station, MATERIALS, StationIndustrialBay.class);
        var materialsInput = (ItemBusPartMachine)MetaMachine.getMachine(level, MATERIALS.cell(anchor, 1, 1, 0, station.layout()));
        var materialsOutput = (ItemBusPartMachine)MetaMachine.getMachine(level, MATERIALS.cell(anchor, 4, 1, 0, station.layout()));
        var fluids = (FluidHatchPartMachine)MetaMachine.getMachine(level, MATERIALS.cell(anchor, 1, 2, 0, station.layout()));
        feed(materialsInput, rings, panels.split(2), com.gregtechceu.gtceu.common.data.GTItems.ELECTRIC_PUMP_LuV.asStack(2),
                com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper.get(plate, GTMaterials.NiobiumTitanium, 2));
        check(fluids.tank.fill(GTMaterials.Polybenzimidazole.getFluid(576), FluidAction.EXECUTE) == 576, "filled manifold inputs");
        runBatch(materials, recipe(level, MATERIALS, "cryogenic_manifolds"));
        check(fluids.tank.getFluidInTank(0).isEmpty(), "manifold process consumed polymer");
        take(materialsOutput, AstraIndustryRecipes.CRYOGENIC_MANIFOLD.get(), 2);
    }

    private static void feed(ItemBusPartMachine input, ItemStack... stacks) {
        for (int slot = 0; slot < stacks.length; slot++) {
            check(input.getInventory().insertItemInternal(slot, stacks[slot], false).isEmpty(), "process input accepted");
        }
    }

    private static ItemStack take(ItemBusPartMachine output, Item item, int count) {
        var inventory = output.getInventory();
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            if (inventory.getStackInSlot(slot).is(item)) {
                check(inventory.getStackInSlot(slot).getCount() == count, "unexpected production yield for " + item);
                return inventory.extractItemInternal(slot, count, false);
            }
        }
        throw new IllegalStateException("Production yielded no " + item);
    }

    private static void runBatch(StationIndustrialBay bay, GTRecipe recipe) {
        check(bay.beforeWorking(recipe), "required station services available for " + recipe.getId());
        bay.recipeLogic.setupRecipe(recipe);
        for (int tick = 0; tick < recipe.duration + 20; tick++) poweredTick(bay);
    }

    private static GTRecipe engineeringRecipe(ServerLevel level, StationModule module, String name) {
        var id = ResourceLocation.parse("immersiveastra:" + module.id + "/station_engineering/" + name);
        return (GTRecipe)level.getRecipeManager().byKey(id).orElseThrow(() -> new IllegalStateException("Missing " + id));
    }

    private static void verifyEngineering(ServerLevel level, StationData.Station station) {
        var anchor = station.anchor();
        var layout = station.layout();
        var smelter = StationModules.at(level, station, SMELTERY, StationIndustrialBay.class);
        var smeltInput = (ItemBusPartMachine)MetaMachine.getMachine(level, SMELTERY.cell(anchor, 1, 1, 0, layout));
        var smeltOutput = (ItemBusPartMachine)MetaMachine.getMachine(level, SMELTERY.cell(anchor, 4, 1, 0, layout));
        feed(smeltInput, new ItemStack(StationEquipment.CONCENTRATE.get(), 2),
                com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper.get(plate, GTMaterials.Titanium, 2),
                com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper.get(plate, GTMaterials.Molybdenum, 2));
        var recipe = engineeringRecipe(level, SMELTERY, "refined_alloy");
        check(smelter.beforeWorking(recipe), "smeltery admitted a batch");
        smelter.recipeLogic.setupRecipe(recipe);
        for (int i = 0; i < 10; i++) poweredTick(smelter);
        int progress = smelter.recipeLogic.getProgress();
        check(progress > 0, "smeltery advanced with working utilities");
        station.industrialHeat = StationUtilities.HEAT_LIMIT;
        smelter.recipeLogic.serverTick();
        check(smelter.recipeLogic.getProgress() == progress, "thermal interlock retained smelting progress");
        StationUtilities.cycle(station);
        station.busDraw = StationUtilities.busLimit(station);
        smelter.recipeLogic.serverTick();
        check(smelter.recipeLogic.getProgress() == progress, "auxiliary power interlock retained smelting progress");
        for (int i = 0; i < recipe.duration + 20; i++) poweredTick(smelter);
        var alloy = take(smeltOutput, StationEquipment.ORBITAL_ALLOY.get(), 2);

        var materials = StationModules.at(level, station, MATERIALS, StationIndustrialBay.class);
        var materialInput = (ItemBusPartMachine)MetaMachine.getMachine(level, MATERIALS.cell(anchor, 1, 1, 0, layout));
        var materialOutput = (ItemBusPartMachine)MetaMachine.getMachine(level, MATERIALS.cell(anchor, 4, 1, 0, layout));
        var fluids = (FluidHatchPartMachine)MetaMachine.getMachine(level, MATERIALS.cell(anchor, 1, 2, 0, layout));
        feed(materialInput, alloy, new ItemStack(AstraIndustryRecipes.ORBITAL_THERMAL_PANEL.get(), 2));
        check(fluids.tank.fill(GTMaterials.Polybenzimidazole.getFluid(288), FluidAction.EXECUTE) == 288, "brazing accepted polymer");
        runBatch(materials, engineeringRecipe(level, MATERIALS, "brazed_blank"));
        var blanks = take(materialOutput, StationEquipment.VACUUM_BLANK.get(), 2);
        var precision = StationModules.at(level, station, PRECISION, StationIndustrialBay.class);
        var precisionInput = (ItemBusPartMachine)MetaMachine.getMachine(level, PRECISION.cell(anchor, 1, 1, 0, layout));
        var precisionOutput = (ItemBusPartMachine)MetaMachine.getMachine(level, PRECISION.cell(anchor, 4, 1, 0, layout));
        feed(precisionInput, blanks, new ItemStack(AstraIndustryRecipes.LINEAR_DRIVE.get()),
                com.gregtechceu.gtceu.common.data.GTItems.SENSOR_ZPM.asStack());
        runBatch(precision, engineeringRecipe(level, PRECISION, "berth_guide"));
        var guide = take(precisionOutput, StationEquipment.BERTH_GUIDE.get(), 1);
        var crew = fixtureCrew(level, station);
        check(useAt(crew, station.core(), guide) && station.berthGuide, "guide installed at station core");
    }

    private static boolean useAt(net.minecraftforge.common.util.FakePlayer crew, BlockPos pos, ItemStack stack) {
        crew.setItemInHand(InteractionHand.MAIN_HAND, stack);
        return stack.onItemUseFirst(new UseOnContext(crew, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false))).consumesAction();
    }

    private static void verifyGravityAndAnnex(ServerLevel level, StationData.Station station,
                                             net.minecraftforge.common.util.FakePlayer crew) {
        var anchor = station.anchor();
        var layout = station.layout();
        crew.setGameMode(GameType.SURVIVAL);
        var inside = Vec3.atBottomCenterOf(GRAVITY_CONTROL.cell(anchor, 2, 1, 6, layout));
        crew.setPos(inside.x, inside.y, inside.z);
        station.gravityMode = 2;
        StationUtilities.cycle(station);
        StationGravity.tick(crew);
        check(StationGravity.hasField(crew) && StationGravity.scale(crew) == 1 && !crew.isNoGravity(), "local gravity is active");
        crew.setPos(inside.x, inside.y + 30, inside.z);
        StationGravity.tick(crew);
        check(!StationGravity.hasField(crew) && crew.isNoGravity(), "leaving the chamber restores orbital zero gravity");

        crew.setGameMode(GameType.CREATIVE);
        var rear = StationTopology.rearPort(layout, SMELTERY);
        check(StationTopology.freePort(level, station, anchor.offset(rear.lower())) != null, "smelter aft socket is available");
        check(useAt(crew, anchor.offset(rear.lower()), new ItemStack(StationEquipment.NODE_KIT.get())),
                "six-way node attached behind the smelter");
        var node = station.annexes.get(0);
        check(node.exits().size() == 5, "six-way node has one inlet and five exits");
        var exit = node.exits().stream().filter(port -> port.outward() == rear.outward()).findFirst().orElseThrow();
        check(useAt(crew, anchor.offset(exit.lower()), new ItemStack(StationEquipment.CARGO_KIT.get())),
                "empty cargo bay attached beyond the node");
        for (var port : java.util.List.of(rear, exit)) {
            var gate = StationTopology.gate(station, anchor.offset(port.lower()));
            check(gate != null && StationTopology.cycle(level, station, gate, true), "built annex connects through safe bulkheads");
        }
        var cargo = station.annexes.get(1);
        var pressure = StationTopology.pressure(level, station);
        check(pressure.habitable().containsAll(cargo.interior()), "cargo bay is pressurized");
        var top = node.exits().stream().filter(port -> port.outward() == Direction.UP).findFirst().orElseThrow();
        check(useAt(crew, anchor.offset(top.lower()), new ItemStack(StationEquipment.NODE_KIT.get())),
                "a second node attaches vertically");
        var vertical = StationTopology.gate(station, anchor.offset(top.lower()));
        check(vertical != null && StationTopology.cycle(level, station, vertical, true), "vertical annex has safe through-access");
        var restored = StationData.Station.load(station.save());
        check(restored.hasDeck(2) && restored.annexes.size() == 3 && restored.gravityMode == 2 && restored.berthGuide,
                "stages, extensions, gravity and guidance survive a station save");
    }

    private static void verifyScience(ServerLevel level, StationData.Station station) {
        var crew = new net.minecraftforge.common.util.FakePlayer(level, new com.mojang.authlib.GameProfile(station.owner, "StationScience")) {
            @Override public void teleportTo(double x, double y, double z) {
                // Forge's dummy connection discards teleport packets. Apply the requested move in this fixture.
                setPos(x, y, z);
            }
        };
        var pos = station.anchor().offset(2, 1, 4);
        var standing = Vec3.atBottomCenterOf(pos.south());
        crew.setGameMode(GameType.SURVIVAL);
        crew.setPos(standing.x, standing.y, standing.z);
        if (net.minecraftforge.fml.ModList.get().isLoaded("astralsorcery")) {
            var clock = UniverseClockSavedData.get(level.getServer());
            double seconds = clock.clock().seconds();
            try {
                for (int i = 1; i <= 24 && StationService.view(station).light().visibleFraction() < .25; i++) {
                    clock.setSeconds(seconds + i * 300);
                }
                var bucket = ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("astralsorcery:liquid_starlight_bucket"));
                var instrument = StationEquipment.OBSERVATORY.get().defaultBlockState();
                level.setBlock(pos, instrument, 2);
                crew.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(bucket));
                var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
                var result = instrument.use(level, crew, InteractionHand.MAIN_HAND, hit);
                check(result.consumesAction() && crew.getMainHandItem().is(net.minecraft.world.item.Items.BUCKET),
                        "observatory consumed a real bucket of starlight");
                var cell = crew.getInventory().items.stream().filter(stack -> stack.is(StationEquipment.STAR_CELL.get()))
                        .findFirst().orElseThrow();
                check(cell.getCount() == 2, "vacuum doubled starlight cell yield");
                crew.setItemInHand(InteractionHand.MAIN_HAND, cell.split(1));
                check(StationEquipment.STAR_CELL.get().use(level, crew, InteractionHand.MAIN_HAND).getResult().consumesAction()
                        && crew.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION), "starlight cell grants night vision");
            } finally {
                if (clock.clock().seconds() != seconds) clock.setSeconds(seconds);
                level.removeBlock(pos, false);
            }
        }
        if (net.minecraftforge.fml.ModList.get().isLoaded("thaumcraft")) {
            var instrument = StationEquipment.ESSENTIA_LAB.get().defaultBlockState();
            level.setBlock(pos, instrument, 2);
            crew.setItemInHand(InteractionHand.MAIN_HAND, filledJar());
            var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
            check(instrument.use(level, crew, InteractionHand.MAIN_HAND, hit).consumesAction(),
                    "retort distilled a real Praecantatio jar");
            var flask = crew.getInventory().items.stream().filter(stack -> stack.is(StationEquipment.ESSENTIA_FLASK.get()))
                    .findFirst().orElseThrow();
            check(flask.getOrCreateTag().hasUUID("Station") && flask.getTag().getUUID("Station").equals(station.id),
                    "return flask binds to this station");
            crew.setItemInHand(InteractionHand.MAIN_HAND, flask.split(1));
            var returnPoint = StationTemplate.dockTransfer(level, station, crew);
            check(returnPoint != null, "pressurized berth safe for return flask");
            var recall = StationEquipment.ESSENTIA_FLASK.get().use(level, crew, InteractionHand.MAIN_HAND);
            check(recall.getResult().consumesAction() && crew.position().distanceToSqr(returnPoint) < .01,
                    "return flask transfer " + recall.getResult() + " at " + crew.position() + ", expected " + returnPoint);
            level.removeBlock(pos, false);
        }
    }

    private static ItemStack filledJar() {
        try {
            var stack = new ItemStack(ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("thaumcraft:warded_jar")));
            var aspect = Class.forName("dev.tc4port.thaumcraft.api.aspect.AspectId")
                    .getMethod("parse", String.class).invoke(null, "thaumcraft:praecantatio");
            var key = Class.forName("dev.tc4port.thaumcraft.state.TCItemState").getField("ASPECTS").get(null);
            var data = Class.forName("dev.tc4port.thaumcraft.data.AspectStackData")
                    .getConstructor(java.util.Map.class).newInstance(java.util.Map.of(aspect, 4));
            Class.forName("dev.tc4port.thaumcraft.api.item.ItemStatePlatform")
                    .getMethod("set", ItemStack.class, Class.forName("dev.tc4port.thaumcraft.api.data.ItemStateKey"), Object.class)
                    .invoke(null, stack, key, data);
            return stack;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Unable to prepare a test Praecantatio jar", error);
        }
    }

    private static void verifySampling(ServerLevel host, StationData.Station station) {
        var server = host.getServer();
        var moon = server.getLevel(StationService.moon(server));
        var regolith = ForgeRegistries.BLOCKS.getValue(ResourceLocation.parse("gcyr:lunar_sand"));
        if (moon == null || regolith == null) return;
        var crew = fixtureCrew(moon, station);
        var site = new BlockPos(64, 200, 64);
        moon.getChunkAt(site);
        moon.setBlock(site, regolith.defaultBlockState(), 2);
        crew.setGameMode(GameType.SURVIVAL);
        var canister = new ItemStack(StationEquipment.SAMPLE_CANISTER.get());
        check(!useAt(crew, site, canister) && moon.getBlockState(site).is(regolith), "sampling requires a nearby landed craft");
        var lander = cn.minerealms.ImmersiveAstra.lunar.LunarEntities.LANDER.get().create(moon);
        check(lander != null, "test lander available");
        var landed = lander.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        landed.putUUID("Station", station.id);
        landed.putUUID("Owner", station.owner);
        landed.putString("Phase", "LANDED");
        landed.putDouble("GroundY", site.getY());
        lander.load(landed);
        lander.setPos(Vec3.atBottomCenterOf(site.east(8)));
        check(moon.addFreshEntity(lander), "parked test craft exists on the Moon");
        try {
            check(useAt(crew, site, canister) && moon.isEmptyBlock(site) && crew.getMainHandItem().is(StationEquipment.LUNAR_CORE.get()),
                    "native lunar block collected as a sealed regolith core");
        } finally {
            lander.discard();
        }
    }

    private static void poweredTick(StationIndustrialBay bay) {
        var level = (ServerLevel)bay.getLevel();
        StationUtilities.cycle(StationModules.station(level, bay.getPos()));
        bay.getEnergyContainer().addEnergy(bay.getEnergyContainer().getEnergyCapacity());
        bay.recipeLogic.serverTick();
    }

    private static void inspect(ServerLevel level, StationData.Station station) {
        check(StationModules.coreReady(level, station), "saved S-0 core was not restored");
        for (var module : new StationModule[]{ASSEMBLY, MATERIALS, PRECISION}) {
            check(StationModules.processorConnected(level, station, module, true), "saved module missing: " + module.id);
        }
        var bus = (ItemBusPartMachine)MetaMachine.getMachine(level, ASSEMBLY.cell(station.anchor(), 4, 1, 0, station.layout()));
        var result = bus.getInventory().getStackInSlot(0);
        check(result.is(item("orbital_calibrated_rail")) && result.getCount() == 4, "saved single output batch not restored");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
    }
}
