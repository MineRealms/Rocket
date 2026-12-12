package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.freight.FreightData;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.IMachineLife;
import com.gregtechceu.gtceu.api.machine.multiblock.part.TieredIOPartMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableRecipeHandlerTrait;
import com.gregtechceu.gtceu.api.transfer.fluid.CustomFluidTank;
import com.gregtechceu.gtceu.api.transfer.fluid.IFluidHandlerModifiable;
import com.gregtechceu.gtceu.api.transfer.item.CustomItemStackHandler;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

import java.util.List;
import java.util.UUID;

/** GT recipes use ledger-backed material directly. The hatch has no public inventory or active I/O. */
public final class StationCustodyHatch extends TieredIOPartMachine implements IMachineLife {
    private static final int SLOTS = 27;
    private static final int TANK_SIZE = 16_000;
    private final boolean fluid;
    private final NotifiableRecipeHandlerTrait<?> material;

    StationCustodyHatch(IMachineBlockEntity holder, int tier, boolean fluid, IO direction) {
        super(holder, tier, direction);
        this.fluid = fluid;
        material = fluid ? new NotifiableFluidTank(this, List.of(fluidStorage()), direction, IO.NONE)
                : new NotifiableItemStackHandler(this, SLOTS, direction, IO.NONE, this::itemStorage);
    }

    public boolean input() { return io == IO.IN; }

    public String materialPort() { return (fluid ? "fluid_" : "item_") + (input() ? "input" : "output"); }

    public boolean eligible(UUID owner) {
        if (owner == null || !owner.equals(getOwnerUUID()) || !(getLevel() instanceof ServerLevel level)) return false;
        if (getControllers().size() != 1 || !(getControllers().first() instanceof StationIndustrialBay bay)
                || !bay.isFormed()) return false;
        var station = StationWing.find(level, bay.getPos());
        return station != null && owner.equals(station.owner);
    }

    public boolean batchInProgress() {
        return !getControllers().isEmpty() && getControllers().first() instanceof StationIndustrialBay bay
                && !bay.recipeLogic.isIdle();
    }

    UUID network() {
        var bank = bank();
        return bank == null ? null : bank.center();
    }

    public void materialChanged() { material.notifyListeners(); }

    @Override public boolean replacePartModelWhenFormed() { return false; }
    @Override public IItemHandlerModifiable getItemHandlerCap(Direction direction, boolean useCover) { return null; }
    @Override public IFluidHandlerModifiable getFluidHandlerCap(Direction direction, boolean useCover) { return null; }

    @Override public void onMachinePlaced(net.minecraft.world.entity.LivingEntity placer, ItemStack stack) {
        if (placer instanceof net.minecraft.world.entity.player.Player player) setOwnerUUID(player.getUUID());
    }

    @Override public void onMachineRemoved() {
        if (getLevel() instanceof ServerLevel level) FreightData.get(level.getServer()).removeIndustrial(this, level);
    }

    private FreightData.FactoryStock bank() {
        return getLevel() instanceof ServerLevel level ? FreightData.get(level.getServer()).factoryStock(this, level) : null;
    }

    private CustomItemStackHandler itemStorage(int slots) {
        return new CustomItemStackHandler(slots) {
            @Override public ItemStack getStackInSlot(int slot) {
                var bank = bank();
                return bank == null ? ItemStack.EMPTY : bank.items().getStackInSlot(slot).copy();
            }

            @Override public boolean isItemValid(int slot, ItemStack stack) {
                var bank = bank();
                return bank != null && bank.items().isItemValid(slot, stack);
            }

            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                var bank = bank();
                if (bank == null) return stack;
                var remainder = bank.items().insertItem(slot, stack, simulate);
                if (!simulate && remainder.getCount() < stack.getCount()) onContentsChanged(slot);
                return remainder;
            }

            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
                var bank = bank();
                if (bank == null) return ItemStack.EMPTY;
                var result = bank.items().extractItem(slot, amount, simulate);
                if (!simulate && !result.isEmpty()) onContentsChanged(slot);
                return result;
            }
        };
    }

    private CustomFluidTank fluidStorage() {
        return new CustomFluidTank(TANK_SIZE) {
            @Override public FluidStack getFluid() {
                var bank = bank();
                return bank == null ? FluidStack.EMPTY : bank.fluids().getFluid().copy();
            }

            @Override public FluidStack getFluidInTank(int slot) { return getFluid(); }
            @Override public int getFluidAmount() { return getFluid().getAmount(); }
            @Override public boolean isEmpty() { return getFluid().isEmpty(); }

            @Override public boolean isFluidValid(FluidStack stack) {
                var bank = bank();
                return bank != null && bank.fluids().isFluidValid(stack);
            }

            @Override public int fill(FluidStack stack, FluidAction action) {
                var bank = bank();
                int filled = bank == null ? 0 : bank.fluids().fill(stack, action);
                if (action.execute() && filled > 0) onContentsChanged();
                return filled;
            }

            @Override public FluidStack drain(FluidStack stack, FluidAction action) {
                var bank = bank();
                return bank == null ? FluidStack.EMPTY : changed(bank.fluids().drain(stack, action), action);
            }

            @Override public FluidStack drain(int amount, FluidAction action) {
                var bank = bank();
                return bank == null ? FluidStack.EMPTY : changed(bank.fluids().drain(amount, action), action);
            }

            private FluidStack changed(FluidStack result, FluidAction action) {
                if (action.execute() && !result.isEmpty()) onContentsChanged();
                return result;
            }

            @Override public CompoundTag serializeNBT(net.minecraft.core.HolderLookup.Provider registries) { return new CompoundTag(); }
            @Override public void deserializeNBT(net.minecraft.core.HolderLookup.Provider registries, CompoundTag data) {}
        };
    }
}
