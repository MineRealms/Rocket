package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import net.neoforged.neoforge.fluids.crafting.FluidIngredient;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/** Only loaded on a GT installation. A dry idle generator is not a licence to
 * supply any liquid: confirm the recipe, the authorised face and live cable path. */
final class GeneratorCare {
    private GeneratorCare() {}
    static boolean allowed(ServerLevel level,BlockPos at,Direction face,UUID owner) {
        return level.hasChunkAt(at) && CrewSpace.mayUse(level,at,owner) && FactoryGT.allowed(level,at,owner)
                && MetaMachine.getMachine(level,at) instanceof SimpleGeneratorMachine && port(level,at,face)!=null;
    }

    static IFluidHandler drum(ServerLevel level,BlockPos at,Direction side,UUID owner) {
        if (!level.hasChunkAt(at) || !CrewSpace.mayUse(level,at,owner) || !FactoryGT.allowed(level,at,owner)
                || !(MetaMachine.getMachine(level,at) instanceof com.gregtechceu.gtceu.common.machine.storage.DrumMachine))
            return null;
        var tank=port(level,at,side);
        return tank!=null && tank.getTanks()==1?tank:null;
    }

    private static IFluidHandler port(ServerLevel level,BlockPos at,Direction face) {
        return level.getCapability(Capabilities.FluidHandler.BLOCK, at, face);
    }

    enum State {
        UNKNOWN("授权、设备或接口无法核实"), STOPPED("发电机已禁用"),
        WORKING("发电机仍在运转"), BUFFERED("发电端有余电，检查传输和负载"),
        LOADED("仓内仍有流体，检查燃料种类和启动条件"),
        UNPROVEN("无法确认空仓电源是本线供电端，检查接线、朝向和其他电源"),
        OVERLOAD("电压超过机器或线路额定值，或电流超出线缆承载"),
        SUPPLIED("上游另有余电或仍在发电，先检查传输和负载"),
        DRY("接线已确认，发电机空仓且无余电");
        final String why;
        State(String why) { this.why=why; }
    }

    record Finding(State state,IFluidHandler port) {
        private Finding(State state) { this(state,null); }
    }

    static Finding diagnose(ServerLevel level,BlockPos mill,BlockPos at,Direction side,UUID owner) {
        return diagnose(level,mill,at,side,owner,null);
    }

    static Finding diagnose(ServerLevel level,BlockPos mill,BlockPos at,Direction side,UUID owner,PowerInquiry.Survey grid) {
        if (!level.hasChunkAt(mill) || !allowed(level,at,side,owner) || !FactoryGT.allowed(level,mill,owner)
                || !GridPlan.enabled(level,mill) || !(MetaMachine.getMachine(level,at) instanceof SimpleGeneratorMachine gen))
            return new Finding(State.UNKNOWN);
        if (!gen.getRecipeLogic().isWorkingEnabled()) return new Finding(State.STOPPED);
        if (gen.getRecipeLogic().isWorking() || gen.getRecipeLogic().getProgress()>0) return new Finding(State.WORKING);
        if (gen.energyContainer.getEnergyStored()>0) return new Finding(State.BUFFERED);
        var tank=port(level,at,side);
        if (tank==null || tank.getTanks()==0) return new Finding(State.UNKNOWN);
        for (int i=0;i<tank.getTanks();i++) if (!tank.getFluidInTank(i).isEmpty()) return new Finding(State.LOADED);
        if (grid==null) grid=PowerInquiry.survey(level,owner,mill);
        if (grid.live()) return new Finding(State.SUPPLIED);
        if (grid.unsafe().contains(at)) return new Finding(State.OVERLOAD);
        return grid.dry().contains(at)?new Finding(State.DRY,tank):new Finding(State.UNPROVEN);
    }

    static IFluidHandler dry(ServerLevel level,BlockPos mill,BlockPos at,Direction side,UUID owner) {
        return diagnose(level,mill,at,side,owner).port();
    }

    static boolean matches(ServerLevel level,BlockPos at,IFluidHandler tank,ItemStack item) {
        var fuel=FluidUtil.getFluidContained(item.copy()).orElse(null);
        if (fuel==null || fuel.isEmpty() || fuel.getAmount()>1000
                || tank.fill(fuel,IFluidHandler.FluidAction.SIMULATE)!=fuel.getAmount()
                || !(MetaMachine.getMachine(level,at) instanceof SimpleGeneratorMachine gen)) return false;
        for (var holder:level.getRecipeManager().getAllRecipesFor(gen.getRecipeType())) {
            var recipe=holder.value();
            var inputs=recipe.getInputContents(FluidRecipeCapability.CAP);
            if (inputs.size()==1 && recipe.getInputContents(ItemRecipeCapability.CAP).isEmpty()
                    && GtPart.fluid(inputs.get(0).content) instanceof GtPart.Fluid fluid
                    && fluid.getStacks().length==1 && fluid.getStacks()[0].getAmount()<=fuel.getAmount() && fluid.test(fuel)) return true;
        }
        return false;
    }
}
