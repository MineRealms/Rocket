package cn.minerealms.ImmersiveAstra.frontier.agriculture;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;

public final class HydroponicBedEntity extends BlockEntity {
    private final HydroponicWater water;
    private BlockState observedCrop;
    private final IFluidHandler input = new IFluidHandler() {
        @Override public int getTanks() { return 1; }
        @Override public FluidStack getFluidInTank(int tank) {
            return tank == 0 && water.amount() > 0 ? new FluidStack(Fluids.WATER, water.amount()) : FluidStack.EMPTY;
        }
        @Override public int getTankCapacity(int tank) { return tank == 0 ? HydroponicWater.CAPACITY : 0; }
        @Override public boolean isFluidValid(int tank, FluidStack fluid) {
            return tank == 0 && !fluid.isEmpty() && (fluid.getFluid().builtInRegistryHolder().is(FluidTags.WATER)
                    || BuiltInRegistries.FLUID.getKey(fluid.getFluid()).toString().equals("gtceu:distilled_water"));
        }
        @Override public int fill(FluidStack fluid, FluidAction action) {
            return isFluidValid(0, fluid) ? fillWater(fluid.getAmount(), action.simulate()) : 0;
        }
        @Override public FluidStack drain(FluidStack fluid, FluidAction action) { return FluidStack.EMPTY; }
        @Override public FluidStack drain(int amount, FluidAction action) { return FluidStack.EMPTY; }
    };
    private LazyOptional<IFluidHandler> fluidView = LazyOptional.of(() -> input);

    public HydroponicBedEntity(BlockPos pos, BlockState state) {
        super(MartianAgriculture.BED_ENTITY.get(), pos, state);
        water = new HydroponicWater(state.getValue(HydroponicBed.MOISTURE));
    }

    public int waterStored() { return water.amount(); }

    int fillWater(int amount, boolean simulate) {
        if (!(level instanceof ServerLevel) || isRemoved()) return 0;
        int accepted = water.fill(amount, simulate);
        if (!simulate && accepted > 0) changed();
        return accepted;
    }

    boolean canGrow() {
        observeCrop();
        return water.amount() >= HydroponicWater.PER_CHARGE;
    }

    private void changed() {
        setChanged();
        if (!(level instanceof ServerLevel server)) return;
        var state = server.getBlockState(worldPosition);
        if (state.is(MartianAgriculture.BED.get()) && state.getValue(HydroponicBed.MOISTURE) != water.charges()) {
            server.setBlockAndUpdate(worldPosition, state.setValue(HydroponicBed.MOISTURE, water.charges()));
            server.updateNeighbourForOutputSignal(worldPosition, state.getBlock());
        }
    }

    void observeCrop() {
        if (!(level instanceof ServerLevel server)) return;
        var crop = server.getBlockState(worldPosition.above());
        if (observedCrop != null && HydroponicCrops.supports(crop) && HydroponicCrops.mature(crop)
                && !(observedCrop.is(crop.getBlock()) && HydroponicCrops.mature(observedCrop))) {
            if (water.consumeCharge()) changed();
            else {
                crop = HydroponicCrops.unripe(crop);
                server.setBlock(worldPosition.above(), crop, Block.UPDATE_CLIENTS);
            }
        }
        observedCrop = crop;
    }

    static void tick(HydroponicBedEntity bed) { bed.observeCrop(); }

    @Override public void onLoad() {
        super.onLoad();
        // A mature plant loaded from an old save has already paid its old charge.
        if (level instanceof ServerLevel server) observedCrop = server.getBlockState(worldPosition.above());
        changed();
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("Water")) water.load(tag.getInt("Water"));
    }

    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("Water", water.amount());
    }

    @Override public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
        return capability == ForgeCapabilities.FLUID_HANDLER ? fluidView.cast() : super.getCapability(capability, side);
    }

    @Override public void invalidateCaps() {
        super.invalidateCaps();
        fluidView.invalidate();
    }

    @Override public void reviveCaps() {
        super.reviveCaps();
        fluidView = LazyOptional.of(() -> input);
    }
}
