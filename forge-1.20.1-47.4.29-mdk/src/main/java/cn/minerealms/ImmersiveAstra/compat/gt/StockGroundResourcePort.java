package cn.minerealms.ImmersiveAstra.compat.gt;

import cn.minerealms.ImmersiveAstra.core.resource.GroundResourcePort;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.function.IntFunction;
import java.util.function.Supplier;

/** Stock GTM 7.5.3 hatch access with the existing launch foundation ports and per-tick limits. */
public final class StockGroundResourcePort implements GroundResourcePort {
    private final Supplier<Level> level;
    private final IntFunction<BlockPos> port;

    public StockGroundResourcePort(Supplier<Level> level, IntFunction<BlockPos> port) {
        this.level = level;
        this.port = port;
    }

    @Override public int extractFuel(int requestedMb) {
        return drain(27, "gtceu:rocket_fuel", requestedMb);
    }

    @Override public int extractOxidizer(int requestedMb) {
        return drain(29, "gtceu:liquid_oxygen", requestedMb);
    }

    @Override public long extractEnergy(long requestedEu) {
        if (MetaMachine.getMachine(level.get(), port.apply(33)) instanceof EnergyHatchPartMachine hatch)
            return hatch.energyContainer.removeEnergy(Math.min(16_000, Math.max(0, requestedEu)));
        return 0;
    }

    private int drain(int x, String id, int amount) {
        if (amount <= 0 || !(MetaMachine.getMachine(level.get(), port.apply(x)) instanceof FluidHatchPartMachine hatch))
            return 0;
        var fluid = ForgeRegistries.FLUIDS.getValue(ResourceLocation.parse(id));
        if (fluid == null) return 0;
        FluidStack request = new FluidStack(fluid, Math.min(200, amount));
        FluidStack simulated = hatch.tank.drainInternal(request, IFluidHandler.FluidAction.SIMULATE);
        if (simulated.isEmpty() || !simulated.isFluidEqual(request)) return 0;
        request.setAmount(simulated.getAmount());
        return hatch.tank.drainInternal(request, IFluidHandler.FluidAction.EXECUTE).getAmount();
    }
}
