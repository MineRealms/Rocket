package cn.minerealms.ImmersiveAstra.compat.industry;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeCapabilityHolder;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeHandler;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableEnergyContainer;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.machine.trait.RecipeHandlerList;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.common.data.GTMachines;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.EntityBlock;

import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Exercises GT's real handlers on detached buffers without placing blocks or creating items in a save. */
final class IndustryBatchVerification {
    private IndustryBatchVerification() {}

    static void run(GTRecipe recipe) {
        var block = GTMachines.ASSEMBLER[GTValues.LV].getBlock();
        var holder = (IMachineBlockEntity) ((EntityBlock) block).newBlockEntity(BlockPos.ZERO, block.defaultBlockState());
        var machine = holder.getMetaMachine();
        var itemsIn = new NotifiableItemStackHandler(machine, recipe.recipeType.getMaxInputs(ItemRecipeCapability.CAP), IO.IN);
        var itemsOut = new NotifiableItemStackHandler(machine, recipe.recipeType.getMaxOutputs(ItemRecipeCapability.CAP), IO.OUT);
        var fluidsIn = new NotifiableFluidTank(machine, recipe.recipeType.getMaxInputs(FluidRecipeCapability.CAP), 64_000, IO.IN);
        var fluidsOut = new NotifiableFluidTank(machine, recipe.recipeType.getMaxOutputs(FluidRecipeCapability.CAP), 64_000, IO.OUT);
        long eu = recipe.getInputEUt().getTotalEU();
        long batchEnergy = Math.multiplyExact(eu, recipe.duration);
        int tier = RecipeHelper.getRecipeEUtTier(recipe);
        var energy = NotifiableEnergyContainer.receiverContainer(machine, batchEnergy, GTValues.V[tier], 1);
        var input = RecipeHandlerList.of(IO.IN, itemsIn, fluidsIn, energy);
        var output = RecipeHandlerList.of(IO.OUT, itemsOut, fluidsOut);
        var bench = new Buffers(new HashMap<>(Map.of(IO.IN, new ArrayList<>(List.of(input)),
                IO.OUT, new ArrayList<>(List.of(output)))),
                new HashMap<>(Map.of(IO.IN, input.getHandlerMap(), IO.OUT, output.getHandlerMap())));
        var itemInputs = RecipeHelper.getInputContents(recipe, ItemRecipeCapability.CAP);
        var fluidInputs = RecipeHelper.getInputContents(recipe, FluidRecipeCapability.CAP);
        var itemOutputs = RecipeHelper.getOutputItems(recipe);
        var fluidOutputs = RecipeHelper.getOutputFluids(recipe);
        for (int slot = 0; slot < itemInputs.size(); slot++) itemsIn.setStackInSlot(slot, itemInputs.get(slot).getItems()[0].copy());
        for (int tank = 0; tank < fluidInputs.size(); tank++) fluidsIn.setFluidInTank(tank, fluidInputs.get(tank).getStacks()[0].copy());

        require(!RecipeHelper.matchTickRecipe(bench, recipe).isSuccess(), "accepted without energy");
        energy.setEnergyStored(batchEnergy);
        require(RecipeHelper.matchContents(bench, recipe).isSuccess(), "did not match complete inputs");
        Map<RecipeCapability<?>, Object2IntMap<?>> chances = new HashMap<>();
        require(RecipeHelper.handleRecipeIO(bench, recipe, IO.IN, chances).isSuccess(), "failed to consume inputs");
        for (int tick = 0; tick < recipe.duration; tick++) {
            require(RecipeHelper.handleTickRecipeIO(bench, recipe, IO.IN, chances).isSuccess(), "failed to draw power");
        }
        require(energy.getEnergyStored() == 0, "wrong energy consumption");
        require(RecipeHelper.handleRecipeIO(bench, recipe, IO.OUT, chances).isSuccess(), "failed to insert outputs");
        for (ItemStack expected : itemOutputs) {
            int count = 0;
            for (int slot = 0; slot < itemsOut.getSlots(); slot++) {
                var stack = itemsOut.getStackInSlot(slot);
                if (ItemStack.isSameItemSameTags(stack, expected)) count += stack.getCount();
            }
            require(count == expected.getCount(), "wrong item yield");
        }
        for (var expected : fluidOutputs) {
            int amount = 0;
            for (int tank = 0; tank < fluidsOut.getTanks(); tank++) {
                var stack = fluidsOut.getFluidInTank(tank);
                if (stack.isFluidEqual(expected)) amount += stack.getAmount();
            }
            require(amount == expected.getAmount(), "wrong fluid yield");
        }
    }

    private static void require(boolean valid, String reason) {
        if (!valid) throw new IllegalStateException(reason);
    }

    private record Buffers(Map<IO, List<RecipeHandlerList>> getCapabilitiesProxy,
                           Map<IO, Map<RecipeCapability<?>, List<IRecipeHandler<?>>>> getCapabilitiesFlat)
            implements IRecipeCapabilityHolder {}
}
