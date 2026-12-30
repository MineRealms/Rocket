package cn.minerealms.ImmersiveAstra.mixin.civilization;

import cn.minerealms.ImmersiveAstra.environment.industry.Industry;
import cn.minerealms.ImmersiveAstra.mining.SpaceMiningMachine;
import cn.minerealms.ImmersiveAstra.freight.ColonyNetwork;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.ActionResult;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Observe actual GT work, never change recipe transactions or probe inventories. */
@Mixin(value=RecipeLogic.class,remap=false)
abstract class IndustryRecipeMixin {
    @Inject(method="handleRecipeIO",at=@At("RETURN"))
    private void ia$finished(GTRecipe recipe,IO io,CallbackInfoReturnable<ActionResult> result) {
        if(io!=IO.OUT || !result.getReturnValue().isSuccess())return;
        if (((RecipeLogic)(Object)this).machine instanceof MetaMachine m && m.getLevel() instanceof ServerLevel level
                && m.getOwnerUUID() != null && level.getServer().isSameThread() && level.hasChunkAt(m.getPos())) {
            // Treatment heat is metered by the running hook. Its outputs are captured waste.
            if (!(m instanceof cn.minerealms.ImmersiveAstra.environment.industry.TreatmentMachine plant) || !plant.abatement())
                Industry.record(level, m.getPos(), m.getOwnerUUID(), m instanceof SpaceMiningMachine, true, 0,
                    recipe.getTotalRuns());
            cn.minerealms.ImmersiveAstra.environment.industry.EcoGrid.process(level, m.getPos(), m.getOwnerUUID(),
                    recipe.getId(), recipe.getTotalRuns());
            if (recipe.getOutputContents(ItemRecipeCapability.CAP).stream().anyMatch(c -> c.chance >= c.maxChance))
                ColonyNetwork.produced(level, m.getPos(), m.getOwnerUUID(), recipe.getId());
        }
    }
    @Inject(method="handleRecipeWorking",at=@At("RETURN"))
    private void ia$running(CallbackInfo ci) {
        RecipeLogic logic=(RecipeLogic)(Object)this;
        if(!(logic.machine instanceof MetaMachine m) || !(m.getLevel() instanceof ServerLevel level)
                || level.getGameTime()%20!=0 || !logic.isWorking() || logic.getLastRecipe()==null)return;
        var recipe = logic.getLastRecipe();
        var flow = RecipeHelper.getRealEUtWithIO(recipe);
        long eut = flow.isInput() ? flow.getTotalEU() : -flow.getTotalEU();
        // GT batch mode extends the duration. Only parallel and subtick runs are simultaneous.
        int running = (int)Math.min(Integer.MAX_VALUE, (long)recipe.parallels * recipe.subtickParallels);
        Industry.record(level, m.getPos(), m.getOwnerUUID(), m instanceof SpaceMiningMachine, false, eut, running);
    }
}
