package cn.minerealms.astracivilization.mixin;

import cn.minerealms.astracivilization.bandfolk.HandEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.behavior.UseBonemeal;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = UseBonemeal.class, remap = false)
abstract class BandfolkBonemealDisplayMixin {
    @Unique private static final String bandfolk$SIGNATURE =
            "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/npc/Villager;J)V";
    @Unique private ItemStack bandfolk$actualMainHand;

    // The farming behavior consumes bone meal from the inventory. Its hand changes are visual.
    @Inject(method = {"start" + bandfolk$SIGNATURE, "m_6735_" + bandfolk$SIGNATURE,
            "stop" + bandfolk$SIGNATURE, "m_6732_" + bandfolk$SIGNATURE}, at = @At("HEAD"), require = 2, remap = false)
    private void bandfolk$rememberEquipment(ServerLevel level, Villager villager, long time, CallbackInfo ci) {
        if (villager instanceof HandEntity) bandfolk$actualMainHand = villager.getMainHandItem();
    }

    @Inject(method = {"start" + bandfolk$SIGNATURE, "m_6735_" + bandfolk$SIGNATURE,
            "stop" + bandfolk$SIGNATURE, "m_6732_" + bandfolk$SIGNATURE}, at = @At("RETURN"), require = 2, remap = false)
    private void bandfolk$restoreEquipment(ServerLevel level, Villager villager, long time, CallbackInfo ci) {
        if (bandfolk$actualMainHand == null) return;
        villager.setItemSlot(EquipmentSlot.MAINHAND, bandfolk$actualMainHand);
        bandfolk$actualMainHand = null;
    }
}
