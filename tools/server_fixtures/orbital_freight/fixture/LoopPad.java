
package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.hv.HvEntities;
import cn.minerealms.ImmersiveAstra.hv.HvProgramData;
import cn.minerealms.ImmersiveAstra.hv.HvMissionPurpose;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine;
import cn.minerealms.ImmersiveAstra.hv.gt.HvMachines;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import cn.minerealms.ImmersiveAstra.station.StationTemplate;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.UUID;

final class LoopPad {
    static HvGroundMachine setupPad(ServerLevel level,BlockPos at) {
        boolean heavy = OrbitalLoopFixture.heavy();
        return setupPad(level, at, heavy ? HvVehicle.H40 : HvVehicle.C20, !heavy);
    }

    static HvGroundMachine setupPad(ServerLevel level, BlockPos at, HvVehicle vehicle, boolean legacy) {
        boolean heavy = vehicle == HvVehicle.H40;
        var layout = cn.minerealms.ImmersiveAstra.hv.gt.HvLayout.pad(vehicle);
        if (legacy) layout = layout.legacy();
        int tier = heavy ? GTValues.IV : GTValues.HV;
        var casing = heavy ? GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get() : GTBlocks.CASING_STEEL_SOLID.get();
        for(int x=heavy?-3:-1;x<=2;x++)for(int z=-1;z<=3;z++)level.setChunkForced((at.getX()>>4)+x,(at.getZ()>>4)+z,true);
        for (int z=0;z<layout.depth();z++) for(int x=0;x<layout.width();x++) {
            BlockPos floor=at.offset(x-layout.controllerX(),-2,z);
            level.getChunk(floor);
            level.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        }
        for (var c : layout.cells()) {
            var block = switch (c.symbol()) {
                case 'S' -> (heavy ? HvMachines.LP3 : HvMachines.LP2).getBlock();
                case 'C','H' -> casing;
                case 'I' -> GTMachines.ITEM_IMPORT_BUS[tier].getBlock();
                case 'O' -> GTMachines.ITEM_EXPORT_BUS[tier].getBlock();
                case 'F' -> GTMachines.FLUID_IMPORT_HATCH[tier].getBlock();
                case 'E' -> GTMachines.ENERGY_INPUT_HATCH["ready".equals(System.getProperty("astra.loop.stage")) ? GTValues.IV : tier].getBlock();
                default -> Blocks.AIR;
            };
            var pos = at.offset(c.x()-layout.controllerX(),c.y()-1,c.z()-layout.controllerZ());
            level.setBlockAndUpdate(pos,block.defaultBlockState());
            var machine=MetaMachine.getMachine(level,pos);
            if(machine!=null)LoopFacility.facing(machine,Direction.NORTH);

        }
        var pad=(HvGroundMachine) MetaMachine.getMachine(level,at);


        return pad;
    }

    static void power(HvGroundMachine pad) {
        pad.energy().energyContainer.addEnergy(100000);
        pad.fluid(0).tank.fill(new FluidStack(ForgeRegistries.FLUIDS.getValue(ResourceLocation.parse("gtceu:light_fuel")),2000),IFluidHandler.FluidAction.EXECUTE);
        pad.fluid(1).tank.fill(new FluidStack(ForgeRegistries.FLUIDS.getValue(ResourceLocation.parse("gtceu:liquid_oxygen")),4000),IFluidHandler.FluidAction.EXECUTE);
    }

}
