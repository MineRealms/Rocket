package cn.minerealms.ImmersiveAstra.space.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = {
        "net.mordgren.gtca.common.data.machines.GTCAMachines",
        "net.mordgren.gtca.data.recipe.GTCAMachinesRecipes"
}, remap = false)
abstract class GtcaElevatorTakeoverMixin {}
