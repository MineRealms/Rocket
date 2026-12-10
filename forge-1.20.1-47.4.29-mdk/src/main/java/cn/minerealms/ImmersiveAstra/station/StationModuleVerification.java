package cn.minerealms.ImmersiveAstra.station;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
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
        event.getDispatcher().register(Commands.literal("astra").then(Commands.literal("station_fixture")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("build").executes(context -> execute(context.getSource(), "build")))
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
            if (action.equals("build")) {
                check(station == null, "fixture already exists for this player");
                station = data.reserve(owner, NAME);
                build(level, station);
                data.setDirty();
            } else {
                check(station != null, "fixture missing");
                if (action.equals("hold")) hold(level, station.anchor());
                else if (action.equals("verify")) verify(level, station);
                else if (action.equals("inspect")) inspect(level, station);
                else {
                    var player = source.getPlayerOrException();
                    var anchor = station.anchor();
                    player.setGameMode(GameType.SPECTATOR);
                    player.teleportTo(level, anchor.getX() + 43.5, anchor.getY() + 30, anchor.getZ() - 33, 46, 30);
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

    private static void build(ServerLevel level, StationData.Station station) {
        var anchor = station.anchor();
        hold(level, anchor);
        for (var cell : StationTemplate.cells()) level.setBlock(anchor.offset(cell.local()), cell.state(), 2);
        var core = (StationMachine)MetaMachine.getMachine(level, station.core());
        core.setFrontFacing(Direction.NORTH);
        form(core);
        station.cursor = StationTemplate.cells().size();
        station.energy = 400_000;
        station.oxygen = station.absorber = 3600;
        station.status = StationData.Status.READY;
        for (var module : StationModule.values()) for (var offset : module.links) {
            level.setBlock(anchor.offset(offset), StationBlocks.FLOOR.get().defaultBlockState(), 3);
        }
        finishFixture(level, station, anchor);
    }

    private static void hold(ServerLevel level, BlockPos anchor) {
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            int cx = (anchor.getX() >> 4) + x;
            int cz = (anchor.getZ() >> 4) + z;
            level.setChunkForced(cx, cz, true);
            level.getChunk(cx, cz);
        }
    }

    private static void finishFixture(ServerLevel level, StationData.Station station, BlockPos anchor) {
        // Widen the corridor for walking and give the viewport a readable T-shaped silhouette.
        for (int x = 0; x <= 27; x++) for (int z = -9; z <= -7; z++) deck(level, anchor, x, z);
        for (int z = -6; z <= 8; z++) for (int x = 25; x <= 27; x++) deck(level, anchor, x, z);
        for (int x = 8; x <= 27; x++) for (int z = 7; z <= 8; z++) deck(level, anchor, x, z);
        buildModule(level, anchor, HV_WORKSHOP);
        check(StationModules.upgraded(level, station, HV_WORKSHOP, true), "HV workshop connected");
        check(!StationModules.canRunNativeMultiblock(level, anchor), "HV blocked industrial processing");
        buildModule(level, anchor, EV_WORKSHOP);
        check(StationModules.upgraded(level, station, EV_WORKSHOP, true), "EV workshop connected");
        check(!StationModules.canRunNativeMultiblock(level, anchor), "EV blocked industrial processing");
        for (var module : StationModule.values()) if (!module.workshop()) buildModule(level, anchor, module);
        check(StationModules.canRunNativeMultiblock(level, anchor), "IV unlocked industrial processing");
        for (int x : new int[]{-1, 7, 14, 21, 27}) {
            for (int y = 1; y <= 3; y++) level.setBlock(anchor.offset(x, y, -8), Blocks.IRON_BARS.defaultBlockState(), 3);
            level.setBlock(anchor.offset(x, 4, -8), Blocks.SEA_LANTERN.defaultBlockState(), 3);
        }
        for (int x = -2; x <= 6; x += 8) {
            for (int z = -6; z <= -1; z++) level.setBlock(anchor.offset(x, 0, z), Blocks.SEA_LANTERN.defaultBlockState(), 3);
        }
        StationService.keep(level.getServer(), station, true);
    }

    private static void deck(ServerLevel level, BlockPos anchor, int x, int z) {
        level.setBlock(anchor.offset(x, 0, z), StationBlocks.FLOOR.get().defaultBlockState(), 3);
    }

    private static void buildModule(ServerLevel level, BlockPos anchor, StationModule module) {
        for (int depth = 0; depth < 5; depth++) for (int y = 0; y < 5; y++) for (int column = 0; column < 5; column++) {
            char cell = module.symbol(column, y, depth);
            var state = switch (cell) {
                case 'S' -> StationModules.machine(module).getBlock().defaultBlockState();
                case 'C' -> StationBlocks.CASING.get().defaultBlockState();
                case 'F' -> StationBlocks.FLOOR.get().defaultBlockState();
                case 'W' -> StationBlocks.WINDOW.get().defaultBlockState();
                case 'D' -> Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, module.facing())
                        .setValue(DoorBlock.HALF, y == 1 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER);
                case 'E', 'I', 'O', 'L' -> StationModules.part(module, cell).defaultBlockState();
                default -> Blocks.AIR.defaultBlockState();
            };
            var pos = module.cell(anchor, column, y, depth);
            level.setBlock(pos, state, 2);
            var machine = MetaMachine.getMachine(level, pos);
            if (machine != null) machine.setFrontFacing(module.facing());
            if (machine instanceof EnergyHatchPartMachine hatch) hatch.energyContainer.addEnergy(hatch.energyContainer.getEnergyCapacity());
        }
        form((MultiblockControllerMachine)MetaMachine.getMachine(level, module.position(anchor)));
    }

    private static void form(MultiblockControllerMachine controller) {
        check(controller != null && controller.checkPatternWithLock(), "pattern did not match");
        if (!controller.isFormed() || controller.getParts().isEmpty()) controller.onStructureFormed();
        check(controller.isFormed(), "controller not formed");
    }

    private static Item item(String id) { return ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("immersiveastra:" + id)); }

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
        var link = anchor.offset(ASSEMBLY.links.get(ASSEMBLY.links.size() - 1));
        level.setBlock(link, Blocks.AIR.defaultBlockState(), 3);
        check("link".equals(bay.connectionIssue(true)), "missing link blocked");
        level.setBlock(link, StationBlocks.FLOOR.get().defaultBlockState(), 3);
        GTRecipe recipe = recipe(level, ASSEMBLY, "calibrated_rail");
        var input = (ItemBusPartMachine)MetaMachine.getMachine(level, ASSEMBLY.cell(anchor, 1, 1, 0));
        var output = (ItemBusPartMachine)MetaMachine.getMachine(level, ASSEMBLY.cell(anchor, 4, 1, 0));
        input.getInventory().insertItemInternal(0, new ItemStack(item("orbital_mount"), 2), false);
        input.getInventory().insertItemInternal(1, com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper.get(plate, GTMaterials.Titanium, 4), false);
        var door = GRAVITY.cell(anchor, 3, 1, 0);
        var closed = level.getBlockState(door);
        level.setBlock(door, closed.setValue(DoorBlock.OPEN, true), 2);
        check(!bay.beforeWorking(recipe) && input.getInventory().getStackInSlot(0).getCount() == 2, "invalid start preserved inputs");
        level.setBlock(door, closed, 2);
        bay.recipeLogic.setupRecipe(recipe);
        check(bay.recipeLogic.getLastRecipe() != null && input.getInventory().getStackInSlot(0).isEmpty(), "started exactly one batch");
        for (int i = 0; i < 10; i++) poweredTick(bay);
        int progress = bay.recipeLogic.getProgress();
        check(progress > 0, "active batch advanced");
        level.setBlock(door, closed.setValue(DoorBlock.OPEN, true), 2);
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
    }

    private static GTRecipe recipe(ServerLevel level, StationModule module, String name) {
        var id = ResourceLocation.parse("immersiveastra:" + module.id + "/station_modules/" + name);
        return (GTRecipe)level.getRecipeManager().byKey(id).orElseThrow();
    }

    private static void verifyMaterials(ServerLevel level, StationData.Station station) {
        var anchor = station.anchor();
        var bay = StationModules.at(level, station, MATERIALS, StationIndustrialBay.class);
        var input = (ItemBusPartMachine)MetaMachine.getMachine(level, MATERIALS.cell(anchor, 1, 1, 0));
        var output = (ItemBusPartMachine)MetaMachine.getMachine(level, MATERIALS.cell(anchor, 4, 1, 0));
        var hatch = (FluidHatchPartMachine)MetaMachine.getMachine(level, MATERIALS.cell(anchor, 1, 2, 0));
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

    private static void poweredTick(StationIndustrialBay bay) {
        bay.getEnergyContainer().addEnergy(bay.getEnergyContainer().getEnergyCapacity());
        bay.recipeLogic.serverTick();
    }

    private static void inspect(ServerLevel level, StationData.Station station) {
        check(StationModules.coreReady(level, station), "saved S-0 core was not restored");
        for (var module : new StationModule[]{ASSEMBLY, MATERIALS, PRECISION}) {
            check(StationModules.processorConnected(level, station, module, true), "saved module missing: " + module.id);
        }
        var bus = (ItemBusPartMachine)MetaMachine.getMachine(level, ASSEMBLY.cell(station.anchor(), 4, 1, 0));
        var result = bus.getInventory().getStackInSlot(0);
        check(result.is(item("orbital_calibrated_rail")) && result.getCount() == 4, "saved single output batch not restored");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
    }
}
