package cn.minerealms.ImmersiveAstra.frontier.mars;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;

final class WaterSupply {
    private WaterSupply() {}

    static ItemStack drain(ItemStack container) {
        var water = BuiltInRegistries.FLUID.get(ResourceLocation.parse("gtceu:distilled_water"));
        if (water == Fluids.EMPTY) return null;
        var handler = FluidUtil.getFluidHandler(container).orElse(null);
        if (handler == null || handler.drain(new FluidStack(water, 1000), FluidAction.EXECUTE).getAmount() != 1000)
            return null;
        return handler.getContainer();
    }
}
