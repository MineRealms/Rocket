package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fluids.capability.IFluidHandler;

/** Only loaded on a GT installation. A dry idle generator is not a licence to
 * supply any liquid: confirm the recipe, the authorised face and live cable path. */
final class GeneratorCare {
    private GeneratorCare() {}
    static boolean allowed(ServerLevel level,BlockPos at,Direction face,UUID owner) {
        return level.hasChunkAt(at) && CrewSpace.mayUse(level,at,owner) && FactoryGT.allowed(level,at,owner)
                && MetaMachine.getMachine(level,at) instanceof SimpleGeneratorMachine && port(level,at,face)!=null;
    }

    private static IFluidHandler port(ServerLevel level,BlockPos at,Direction face) {
        var tile=level.getBlockEntity(at);
        return tile==null?null:tile.getCapability(ForgeCapabilities.FLUID_HANDLER,face).orElse(null);
    }

    static IFluidHandler dry(ServerLevel level,BlockPos mill,BlockPos at,Direction side,UUID owner) {
        if (!allowed(level,at,side,owner) || !FactoryGT.allowed(level,mill,owner) || !GridPlan.enabled(level,mill)
                || !(MetaMachine.getMachine(level,at) instanceof SimpleGeneratorMachine gen)
                || !gen.getRecipeLogic().isWorkingEnabled() || gen.getRecipeLogic().isWorking()
                || gen.getRecipeLogic().getProgress()>0 || gen.energyContainer.getEnergyStored()>0) return null;
        var tank=port(level,at,side);
        if (tank==null || tank.getTanks()==0) return null;
        for (int i=0;i<tank.getTanks();i++) if (!tank.getFluidInTank(i).isEmpty()) return null;
        return PowerInquiry.linked(level,owner,mill,at)?tank:null;
    }

    static boolean matches(ServerLevel level,BlockPos at,IFluidHandler tank,ItemStack item) {
        var fuel=FluidUtil.getFluidContained(item.copy()).orElse(null);
        if (fuel==null || fuel.isEmpty() || fuel.getAmount()>1000
                || tank.fill(fuel,IFluidHandler.FluidAction.SIMULATE)!=fuel.getAmount()
                || !(MetaMachine.getMachine(level,at) instanceof SimpleGeneratorMachine gen)) return false;
        for (var recipe:level.getRecipeManager().getAllRecipesFor(gen.getRecipeType())) {
            var inputs=recipe.getInputContents(FluidRecipeCapability.CAP);
            if (inputs.size()==1 && recipe.getInputContents(ItemRecipeCapability.CAP).isEmpty()
                    && inputs.get(0).content instanceof FluidIngredient fluid
                    && fluid.getAmount()<=fuel.getAmount() && fluid.test(fuel)) return true;
        }
        return false;
    }
}
