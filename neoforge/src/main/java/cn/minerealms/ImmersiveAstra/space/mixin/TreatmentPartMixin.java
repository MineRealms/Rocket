package cn.minerealms.ImmersiveAstra.space.mixin;

import cn.minerealms.ImmersiveAstra.environment.industry.NeoTreatmentMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.multiblock.part.MultiblockPartMachine;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.SortedSet;

@Mixin(value = MultiblockPartMachine.class, remap = false)
public abstract class TreatmentPartMixin {
    @ModifyReturnValue(method = "getControllers", at = @At("RETURN"), remap = false)
    private SortedSet<IMultiController> ia$resolveAppearance(SortedSet<IMultiController> owners) {
        return NeoTreatmentMachine.visualOwners((MultiblockPartMachine) (Object) this, owners);
    }
}
