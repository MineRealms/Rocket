package cn.minerealms.astrathief.mixin;

import cn.minerealms.astrathief.LootEvidence;
import cn.minerealms.astrathief.ThiefStorage;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = net.minecraft.world.RandomizableContainer.class, remap = false)
interface LootSourceMixin {
    @Inject(method = "unpackLootTable", at = @At("HEAD"))
    private void astraThief$rememberOrigin(Player player, CallbackInfo info) {
        if (!((Object) this instanceof RandomizableContainerBlockEntity container)) return;
        if (LootEvidence.hasPendingLoot(container)) ThiefStorage.rememberGeneratedLoot(container);
    }
}
