package cn.minerealms.astracivilization.mixin;

import cn.minerealms.astracivilization.bandfolk.HandEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.behavior.HarvestFarmland;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = HarvestFarmland.class, remap = false)
abstract class BandfolkFarmingMixin {
    @Inject(method = {"checkExtraStartConditions(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/npc/Villager;)Z",
            "m_6114_(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/npc/Villager;)Z"},
            at = @At("HEAD"), cancellable = true, remap = false)
    private void astra$useSettlementFarming(ServerLevel level, Villager villager, CallbackInfoReturnable<Boolean> callback) {
        if (villager instanceof HandEntity) callback.setReturnValue(false);
    }
}
