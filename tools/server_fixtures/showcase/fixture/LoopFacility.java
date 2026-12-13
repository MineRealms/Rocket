package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenter;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenterMachine;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.common.data.GTMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Map;

public final class LoopFacility {
    private static final String[][] CENTER = {{"CCC","DSK","CLC"},{"CCC","RAR","CCC"},{"CCC","BEQ","CCC"}};
    public static final BlockPos CORE = new BlockPos(105, 81, 111);

    public static void build(ServerLevel level, ServerPlayer owner) throws Exception {
        for (int z=0; z<CENTER.length; z++) {
            for (int y=0; y<CENTER[z].length; y++) {
                for (int x=0; x<CENTER[z][y].length(); x++) {
                    char symbol = CENTER[z][y].charAt(x);
                    var block = switch (symbol) {
                        case 'S' -> block("immersiveastra:telemetry_core");
                        case 'A' -> Blocks.AIR;
                        case 'D' -> TelemetryCenter.DESK.get();
                        case 'R' -> TelemetryCenter.RACK.get();
                        case 'L' -> TelemetryCenter.LIGHT.get();
                        case 'E' -> GTMachines.ENERGY_INPUT_HATCH[GTValues.EV].getBlock();
                        default -> TelemetryCenter.SHELL.get();
                    };
                    var pos = CORE.offset(x-1,y-1,z);
                    level.setBlockAndUpdate(pos, block.defaultBlockState());
                    var machine = MetaMachine.getMachine(level,pos);
                    if (machine != null) facing(machine,symbol == 'E' ? Direction.SOUTH : Direction.NORTH);
                }
            }
        }
        energy(level, CORE.south(3), Direction.NORTH, GTValues.EV, 1);
        claim(level, CORE, owner);
    }

    public static void claim(ServerLevel level, BlockPos pos, ServerPlayer owner) {
        TelemetryAssets.placed(new BlockEvent.EntityPlaceEvent(BlockSnapshot.create(level.dimension(), level, pos),
                level.getBlockState(pos.below()), owner));
    }

    public static TelemetryCenterMachine center(ServerLevel level) {
        return (TelemetryCenterMachine) MetaMachine.getMachine(level, CORE);
    }

    public static void facing(MetaMachine machine, Direction face) {
        if (machine.getFrontFacing()==face) return;
        if (machine instanceof MultiblockControllerMachine controller) {
            var lock=controller.getPatternLock();
            lock.lock();
            try { machine.setFrontFacing(face); }
            finally { lock.unlock(); }
        } else {
            machine.setFrontFacing(face);
        }
    }

    public static void form(MultiblockControllerMachine controller) {
        if (!controller.isFormed() && controller.checkPatternWithLock()) controller.onStructureFormed();
    }

    public static void hopper(ServerLevel level, BlockPos pos, Direction facing) {
        level.setBlockAndUpdate(pos, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, facing));
    }

    public static Block block(String id) {
        return ForgeRegistries.BLOCKS.getValue(ResourceLocation.parse(id));
    }

    public static void sign(ServerLevel level, BlockPos pos, String... text) {
        if (!level.isEmptyBlock(pos)) return;
        level.setBlockAndUpdate(pos, Blocks.OAK_SIGN.defaultBlockState());
        if (level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.SignBlockEntity sign) {
            for (int row=0;row<text.length;row++) {
                sign.setText(sign.getFrontText().setMessage(row, net.minecraft.network.chat.Component.literal(text[row])), true);
            }
            sign.setChanged();
        }
    }

    public static void tank(ServerLevel level, BlockPos pos, Direction facing, String fluid) throws Exception {
        level.setBlockAndUpdate(pos,block("gtceu:creative_tank").defaultBlockState());
        var tank = (com.gregtechceu.gtceu.common.machine.storage.CreativeTankMachine) MetaMachine.getMachine(level,pos);
        tank.setFrontFacing(facing.getOpposite());
        tank.setOutputFacingFluids(facing);
        var select = tank.getClass().getDeclaredMethod("updateStored",net.minecraftforge.fluids.FluidStack.class);
        select.setAccessible(true);
        select.invoke(tank,new net.minecraftforge.fluids.FluidStack(ForgeRegistries.FLUIDS.getValue(ResourceLocation.parse(fluid)),1000));
        tank.setAutoOutputFluids(true);
        level.getBlockEntity(pos).setChanged();
    }

    public static void energy(ServerLevel level, BlockPos pos, Direction facing, int tier, int amps) throws Exception {
        level.setBlockAndUpdate(pos, block("gtceu:creative_energy").defaultBlockState());
        var machine = MetaMachine.getMachine(level,pos);
        machine.setFrontFacing(facing);
        for (var entry : Map.<String,Object>of("voltage",GTValues.V[tier],"amps",amps,
                "active",true,"source",true,"setTier",tier).entrySet()) {
            var field = machine.getClass().getDeclaredField(entry.getKey());
            field.setAccessible(true);
            field.set(machine,entry.getValue());
        }
        level.getBlockEntity(pos).setChanged();
    }
}
