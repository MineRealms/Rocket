package cn.minerealms.astracivilization.mixin;

import cn.minerealms.astracivilization.bandfolk.HandEntity;
import net.minecraft.world.entity.ai.behavior.ShowTradesToPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ShowTradesToPlayer.class, remap = false)
abstract class BandfolkTradeDisplayMixin {
    @Inject(method = {"displayAsHeldItem", "m_182370_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private static void bandfolk$keepRealEquipmentDuringPreview(Villager villager, ItemStack preview, CallbackInfo ci) {
        if (villager instanceof HandEntity) ci.cancel();
    }

    @Inject(method = {"clearHeldItem", "m_182373_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private static void bandfolk$keepRealEquipmentAfterPreview(Villager villager, CallbackInfo ci) {
        if (villager instanceof HandEntity) ci.cancel();
    }
}
