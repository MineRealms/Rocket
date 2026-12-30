package cn.minerealms.ImmersiveAstra.space.mixin;

import cn.minerealms.ImmersiveAstra.environment.industry.TreatmentMachine;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.client.model.machine.MachineModel;
import com.gregtechceu.gtceu.client.model.machine.MachineRenderState;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import static com.gregtechceu.gtceu.api.machine.property.GTMachineModelProperties.*;

/**
 * A foreign render state makes GT's definition-keyed quad lookup return an empty mesh.
 * Only repair a mismatched state when drawing a treatment controller or a GT part.
 * A hatch can arrive before its controller references have synced.
 * Never write back to the synced block entity from a chunk build thread.
 */
@Mixin(value = MachineModel.class, remap = false)
public abstract class TreatmentModelMixin {
    @WrapOperation(method = {"getModelData", "renderMachine", "getParticleIcon"},
            at = @At(value = "INVOKE", target = "Lcom/gregtechceu/gtceu/api/machine/MetaMachine;getRenderState()Lcom/gregtechceu/gtceu/client/model/machine/MachineRenderState;"),
            remap = false)
    private MachineRenderState ia$treatmentState(MetaMachine machine, Operation<MachineRenderState> original) {
        var state = original.call(machine);
        var definition = machine.getDefinition();
        if (state != null && state.getDefinition() == definition) return state;
        if (machine instanceof TreatmentMachine controller) {
            return definition.defaultRenderState().setValue(IS_FORMED, controller.isFormed())
                    .setValue(RECIPE_LOGIC_STATUS, controller.getRecipeLogic().getStatus());
        }
        if (machine instanceof IMultiPart part) {
            var local = definition.defaultRenderState();
            if (local.hasProperty(IS_FORMED)) local = local.setValue(IS_FORMED, part.isFormed());
            if (machine instanceof IMaintenanceMachine hatch && local.hasProperty(IS_TAPED))
                local = local.setValue(IS_TAPED, hatch.isTaped());
            return local;
        }
        return state;
    }
}
