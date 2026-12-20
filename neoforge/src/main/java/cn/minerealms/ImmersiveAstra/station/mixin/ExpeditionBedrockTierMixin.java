package cn.minerealms.ImmersiveAstra.station.mixin;

import cn.minerealms.ImmersiveAstra.mining.MiningDeposits;
import com.gregtechceu.gtceu.api.worldgen.bedrockfluid.BedrockFluidVeinSavedData;
import com.gregtechceu.gtceu.api.worldgen.bedrockore.BedrockOreVeinSavedData;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.BedrockOreMinerMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.FluidDrillMachine;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = {
        "com.gregtechceu.gtceu.common.machine.trait.FluidDrillLogic",
        "com.gregtechceu.gtceu.common.machine.trait.BedrockOreMinerLogic"
}, remap = false)
public abstract class ExpeditionBedrockTierMixin {
    @Inject(method = {"getFluidDrillRecipe", "getOreMinerRecipe"}, at = @At("HEAD"), cancellable = true)
    private void astra$checkDepositTier(CallbackInfoReturnable<?> callback) {
        var machine = ((RecipeLogic) (Object) this).getMachine();
        if (!(machine.getLevel() instanceof ServerLevel level)) return;
        var dimension = level.dimension().location();
        if (!MiningDeposits.isExpeditionSite(dimension)) return;
        var chunk = new ChunkPos(machine.getPos());
        ResourceLocation deposit;
        int tier;
        if (machine instanceof FluidDrillMachine pump) {
            var entry = BedrockFluidVeinSavedData.getOrCreate(level).getFluidVeinWorldEntry(chunk.x, chunk.z);
            var definition = entry == null ? null : entry.getDefinition();
            deposit = definition == null ? null : definition.unwrapKey().map(ResourceKey::location).orElse(null);
            tier = pump.getEnergyTier();
        } else if (machine instanceof BedrockOreMinerMachine miner) {
            var entry = BedrockOreVeinSavedData.getOrCreate(level).getOreVeinWorldEntry(chunk.x, chunk.z);
            var definition = entry == null ? null : entry.getDefinition();
            deposit = definition == null ? null : definition.unwrapKey().map(ResourceKey::location).orElse(null);
            tier = miner.getEnergyTier();
        } else return;
        if (MiningDeposits.isExpeditionDeposit(dimension, deposit) && tier < MiningDeposits.tier(deposit)) {
            callback.setReturnValue(null);
        }
    }
}
