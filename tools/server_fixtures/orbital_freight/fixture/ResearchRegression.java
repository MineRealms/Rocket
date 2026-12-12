package cn.minerealms.ImmersiveAstra.telemetry;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.freight.LoopFacility;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.machines.GTResearchMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.DataAccessHatchMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.utils.ResearchManager;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class ResearchRegression {
    private static final BlockPos CORE = new BlockPos(180, 81, 111);
    private static TelemetryCenterMachine core;
    private static DataAccessHatchMachine data;
    private static EnergyHatchPartMachine power;
    private static long energy;
    private static int step, nextTick;

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        var server = event.getServer();
        if (!"faults".equals(System.getProperty("astra.loop.stage")) || event.phase != TickEvent.Phase.END
                || step == 3 || server.getTickCount() < Math.max(400, nextTick)) return;
        try {
            if (step == 0) {
                build(server.overworld());
                energy = power.energyContainer.getEnergyStored();
                check(core.isFormed() && core.workflowTier() == GTValues.LuV && core.localComputation(), "LuV local array formed");
            } else if (step == 1) {
                check(!core.powered() && !core.hasTargetResearch() && power.energyContainer.getEnergyStored() == energy
                        && core.serviceStatus().equals("research_required"), "dry data hatch withheld operation and EU draw");
                var disk = ResearchManager.getDefaultScannerItem().copy();
                ResearchManager.writeResearchToNBT(disk.getOrCreateTag(), TelemetryCenter.targetResearchId(GTValues.LuV),
                        GTRecipeTypes.ASSEMBLY_LINE_RECIPES);
                data.importItems.setStackInSlot(0, disk);
            } else {
                check(core.hasTargetResearch() && core.powered() && power.energyContainer.getEnergyStored() < energy,
                        "registered GT blueprint restored operation");
                LogUtils.getLogger().info("ASTRA_RESEARCH_REGRESSION PASS LuV empty data hatch rejected, valid research powered core");
            }
            step++;
            nextTick = server.getTickCount() + 15;
        } catch (Throwable error) {
            LogUtils.getLogger().error("ASTRA_RESEARCH_REGRESSION FAIL", error);
            server.halt(false);
        }
    }

    private static void build(ServerLevel level) {
        String[][] shape = {{"TTCCC", "TTDSK", "TTCLC"}, {"TTCCC", "RRRAR", "TTCCC"}, {"TTCCC", "TTBEQ", "TTCCC"}};
        for (int z=0; z<shape.length; z++) for (int y=0; y<shape[z].length; y++) for (int x=0; x<shape[z][y].length(); x++) {
            var pos = CORE.offset(x-3,y-1,z);
            level.getChunkAt(pos);
            var block = switch (shape[z][y].charAt(x)) {
                case 'S' -> TelemetryCenter.compact.getBlock();
                case 'T' -> TelemetryCenter.extensionCasing(GTValues.LuV);
                case 'D' -> TelemetryCenter.DESK.get();
                case 'K' -> TelemetryCenter.PROCESSORS.get(GTValues.LuV - GTValues.IV).get();
                case 'L' -> TelemetryCenter.LIGHT.get();
                case 'R' -> TelemetryCenter.RACK.get();
                case 'B' -> GTResearchMachines.DATA_ACCESS_HATCH.getBlock();
                case 'E' -> GTMachines.ENERGY_INPUT_HATCH[GTValues.LuV].getBlock();
                case 'Q' -> TelemetryCenter.LOCAL_COMPUTER.get();
                case 'A' -> Blocks.AIR;
                default -> TelemetryCenter.SHELL.get();
            };
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            var machine = MetaMachine.getMachine(level, pos);
            if (machine != null) machine.setFrontFacing(Direction.NORTH);
        }
        core = (TelemetryCenterMachine) MetaMachine.getMachine(level, CORE);
        power = (EnergyHatchPartMachine) MetaMachine.getMachine(level, CORE.south(2));
        data = (DataAccessHatchMachine) MetaMachine.getMachine(level, CORE.south(2).west());
        power.energyContainer.addEnergy(power.energyContainer.getEnergyCapacity());
        LoopFacility.form(core);
    }

    private static void check(boolean result, String reason) {
        if (!result) throw new IllegalStateException(reason);
    }
}
