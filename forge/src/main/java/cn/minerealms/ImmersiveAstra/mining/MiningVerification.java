package cn.minerealms.ImmersiveAstra.mining;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.worldgen.bedrockfluid.BedrockFluidVeinSavedData;
import com.gregtechceu.gtceu.api.data.worldgen.bedrockore.BedrockOreVeinSavedData;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Arrays;

/** Space mining acceptance fixture for an isolated dedicated test world. */
final class MiningVerification {
    private static final Direction FRONT = Direction.NORTH;
    private static final BlockPos EV = new BlockPos(0, 128, 0);

    private MiningVerification() {}

    static void commands(RegisterCommandsEvent event) {
        var root = Commands.literal("mining").requires(source -> source.hasPermission(2));
        for (String stage : java.util.List.of("build", "dry", "ore", "fluid", "inspect", "showcase", "photo")) {
            root.then(Commands.literal(stage).executes(context -> run(context.getSource(), stage)));
        }
        IaCommands.mount(event.getDispatcher(), IaCommands.admin().then(root));
    }

    private static int run(CommandSourceStack source, String stage) {
        var key = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("gcyr:luna"));
        var level = source.getServer().getLevel(key);
        try {
            check(level != null, "GCyR Moon unavailable");
            switch (stage) {
                case "build" -> {
                    for (var rig : MiningRig.values()) build(level, rig, EV.east(rig.ordinal() * 56));
                    checkPhysicalOre(level);
                }
                case "dry" -> mineOre(level, false);
                case "ore" -> mineOre(level, true);
                case "fluid" -> mineFluid(level);
                case "inspect" -> inspect(level);
                case "showcase" -> {
                    build(level, MiningRig.ZPM, new BlockPos(168, 221, 0));
                    build(level, MiningRig.EV, new BlockPos(145, 221, 0));
                }
                case "photo" -> {
                    var player = source.getPlayerOrException();
                    player.setGameMode(GameType.SPECTATOR);
                    player.teleportTo(level, 189, 248, -26, 40, 28);
                }
                default -> throw new IllegalArgumentException(stage);
            }
            source.sendSuccess(() -> Component.literal("ASTRA_MINING PASS " + stage), false);
            return 1;
        } catch (Exception error) {
            com.mojang.logging.LogUtils.getLogger().error("Space mining fixture failed in {}", stage, error);
            source.sendFailure(Component.literal("ASTRA_MINING FAIL " + stage + " " + error.getMessage()));
            return 0;
        }
    }

    private static void build(ServerLevel level, MiningRig rig, BlockPos controller) {
        var min = new ChunkPos(rig.cell(controller, FRONT, 0, 0, 0));
        var max = new ChunkPos(rig.cell(controller, FRONT, rig.width - 1, 0, rig.width - 1));
        for (int x = min.x; x <= max.x; x++) for (int z = min.z; z <= max.z; z++) {
            level.setChunkForced(x, z, true);
            level.getChunk(x, z);
        }
        for (int z = 0; z < rig.width; z++) for (int y = 0; y < rig.height; y++) for (int x = 0; x < rig.width; x++) {
            char symbol = rig.symbol(x, y, z);
            if (symbol == ' ') continue;
            var pos = rig.cell(controller, FRONT, x, y, z);
            var block = symbol == 'S' ? SpaceMining.machine(rig).getBlock() : rig.block(symbol);
            level.setBlock(pos, block.defaultBlockState(), 2);
            var part = MetaMachine.getMachine(level, pos);
            if (part != null) part.setFrontFacing(FRONT);
        }
        var machine = (SpaceMiningMachine)MetaMachine.getMachine(level, controller);
        check(machine != null && machine.checkPatternWithLock(), rig + " physical pattern");
        if (!machine.isFormed() || machine.getParts().isEmpty()) machine.onStructureFormed();
        check(machine.isFormed() && machine.getParts().size() == 4, rig + " required four hatches");
    }

    private static void checkPhysicalOre(ServerLevel level) {
        var ilmenite = ForgeRegistries.BLOCKS.getValue(ResourceLocation.parse("gtceu:ilmenite_ore"));
        var cassiterite = ForgeRegistries.BLOCKS.getValue(ResourceLocation.parse("gtceu:cassiterite_ore"));
        check(ilmenite != null && cassiterite != null, "GT Moon ore blocks registered");
        for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) {
            var chunk = level.getChunk(x, z);
            for (var section : chunk.getSections()) {
                if (section.maybeHas(state -> state.is(ilmenite) || state.is(cassiterite))) return;
            }
        }
        throw new IllegalStateException("no physical Moon ore found in fresh chunks");
    }

    private static void mineOre(ServerLevel level, boolean supplyMud) {
        var machine = (SpaceMiningMachine)MetaMachine.getMachine(level, EV);
        var entry = BedrockOreVeinSavedData.getOrCreate(level).getOreVeinWorldEntry(0, 0);
        check(entry.getDefinition() != null, "registered Moon ore not found in native storage");
        int reserve = entry.getOperationsRemaining();
        if (supplyMud) fillMud(level);
        power(level);
        machine.recipeLogic.findAndHandleRecipe();
        if (!supplyMud) {
            check(machine.recipeLogic.isIdle() && entry.getOperationsRemaining() == reserve, "no mud blocked reserve use");
            return;
        }
        check(machine.recipeLogic.isWorking(), "ore batch started");
        check(entry.getOperationsRemaining() == reserve - entry.getDefinition().depletionAmount(), "native ore reserve debited once");
        finish(level, machine);
        var output = (ItemBusPartMachine)MetaMachine.getMachine(level, EV.east(1));
        check(!output.getInventory().getStackInSlot(0).isEmpty(), "raw or crushed ore produced");
        check(level.getBlockState(EV.south().below()).is(MiningRig.EV.block('C')), "physical drill floor unchanged");
    }

    private static void mineFluid(ServerLevel level) {
        var machine = (SpaceMiningMachine)MetaMachine.getMachine(level, EV);
        var player = FakePlayerFactory.getMinecraft(level);
        machine.onScrewdriverClick(player, InteractionHand.MAIN_HAND, FRONT,
                new BlockHitResult(Vec3.atCenterOf(EV), FRONT, EV, false));
        check(machine.isPumping(), "screwdriver selected virtual fluids");
        var entry = BedrockFluidVeinSavedData.getOrCreate(level).getFluidVeinWorldEntry(0, 0);
        check(entry.getDefinition() != null, "registered Moon fluid not found in native storage");
        int reserve = entry.getOperationsRemaining();
        fillMud(level);
        power(level);
        machine.recipeLogic.findAndHandleRecipe();
        check(machine.recipeLogic.isWorking(), "fluid batch started for yield " + entry.getFluidYield()
                + ", failures " + machine.recipeLogic.getFailureReasonMap());
        check(entry.getOperationsRemaining() == reserve - entry.getDefinition().getDepletionAmount(), "native fluid reserve debited once");
        finish(level, machine);
        var output = (FluidHatchPartMachine)MetaMachine.getMachine(level, EV.east(2));
        check(output.tank.getFluidInTank(0).getAmount() == entry.getFluidYield(), "fluid reached the export hatch");
    }

    private static void fillMud(ServerLevel level) {
        var input = (FluidHatchPartMachine)MetaMachine.getMachine(level, EV.west(1));
        check(input.tank.fill(GTMaterials.DrillingFluid.getFluid(MiningRig.EV.mud), FluidAction.EXECUTE) == MiningRig.EV.mud,
                "drilling fluid accepted");
    }

    private static void inspect(ServerLevel level) {
        level.getChunk(new ChunkPos(EV).x, new ChunkPos(EV).z);
        var rig = (SpaceMiningMachine)MetaMachine.getMachine(level, EV);
        check(rig != null && rig.isFormed() && rig.isPumping(), "formed rig and fluid mode restored");
        var ore = BedrockOreVeinSavedData.getOrCreate(level).getOreVeinWorldEntry(0, 0);
        var fluid = BedrockFluidVeinSavedData.getOrCreate(level).getFluidVeinWorldEntry(0, 0);
        check(ore.getOperationsRemaining() < BedrockOreVeinSavedData.MAXIMUM_VEIN_OPERATIONS
                && fluid.getOperationsRemaining() < BedrockFluidVeinSavedData.MAXIMUM_VEIN_OPERATIONS, "both depleted reserves restored");
        var bus = (ItemBusPartMachine)MetaMachine.getMachine(level, EV.east(1));
        var tank = (FluidHatchPartMachine)MetaMachine.getMachine(level, EV.east(2));
        check(!bus.getInventory().getStackInSlot(0).isEmpty() && !tank.tank.getFluidInTank(0).isEmpty(), "both outputs restored");

        var shieldingId = ResourceLocation.parse("gtnn:radiation_proof_machine_casing");
        if (ForgeRegistries.ITEMS.containsKey(shieldingId)) {
            var shielding = ForgeRegistries.ITEMS.getValue(shieldingId);
            var recipe = level.getRecipeManager().byKey(SpaceMining.id("assembly_line/space_mining/gtnn_zpm_radiation_shield")).orElse(null);
            check(recipe instanceof GTRecipe gt && RecipeHelper.getInputContents(gt, ItemRecipeCapability.CAP).stream()
                    .flatMap(ingredient -> Arrays.stream(ingredient.getItems()))
                    .anyMatch(stack -> stack.is(shielding) && stack.getCount() == 8), "GTNN recipe consumes eight radiation-proof casings");
        }
    }

    private static void power(ServerLevel level) {
        var hatch = (EnergyHatchPartMachine)MetaMachine.getMachine(level, EV.west(2));
        hatch.energyContainer.addEnergy(hatch.energyContainer.getEnergyCapacity());
    }

    private static void finish(ServerLevel level, SpaceMiningMachine rig) {
        var logic = rig.recipeLogic;
        int duration = logic.getDuration();
        for (int tick = 0; tick <= duration + 2 && !logic.isIdle(); tick++) {
            power(level);
            logic.serverTick();
        }
        check(logic.isIdle(), "batch finished once");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
    }
}
