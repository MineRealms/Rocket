package cn.minerealms.ImmersiveAstra.gcyr.mixin;

import cn.minerealms.ImmersiveAstra.station.StationIndustrialBay;
import cn.minerealms.ImmersiveAstra.station.StationModules;
import cn.minerealms.ImmersiveAstra.station.StationVisibility;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.gregtechceu.gtceu.api.machine.trait.RecipeLogic", remap = false)
abstract class StationRecipeLogicMixin {
    @Inject(method = "setupRecipe", at = @At("HEAD"), cancellable = true)
    private void immersiveastra$checkStationStart(GTRecipe recipe, CallbackInfo callback) {
        if (immersiveastra$stationLocked((RecipeLogic)(Object)this)) callback.cancel();
    }

    @Inject(method = "serverTick", at = @At("HEAD"), cancellable = true)
    private void immersiveastra$holdExistingBatch(CallbackInfo callback) {
        var logic = (RecipeLogic)(Object)this;
        if (logic.getLastRecipe() == null || logic.isIdle() || logic.isSuspend() || !immersiveastra$stationLocked(logic)) return;
        logic.setWaiting(Component.translatable("immersiveastra.station.module.iv"));
        callback.cancel();
    }

    @Unique
    private static boolean immersiveastra$stationLocked(RecipeLogic logic) {
        if (!(logic.getMachine() instanceof WorkableMultiblockMachine machine)
                || machine instanceof StationIndustrialBay
                || !(machine.getLevel() instanceof ServerLevel level)
                || !StationVisibility.isStationHost(level)) return false;
        return !StationModules.canRunNativeMultiblock(level, machine.getPos());
    }
}
