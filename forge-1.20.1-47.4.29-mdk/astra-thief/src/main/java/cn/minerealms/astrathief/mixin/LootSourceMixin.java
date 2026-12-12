package cn.minerealms.astrathief.mixin;

import cn.minerealms.astrathief.LootEvidence;
import cn.minerealms.astrathief.ThiefStorage;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RandomizableContainerBlockEntity.class, remap = false)
abstract class LootSourceMixin {
    @Inject(method = {"unpackLootTable", "m_59640_"}, at = @At("HEAD"))
    private void astraThief$rememberOrigin(Player player, CallbackInfo info) {
        var container = (RandomizableContainerBlockEntity) (Object) this;
        if (LootEvidence.hasPendingLoot(container)) ThiefStorage.rememberGeneratedLoot(container);
    }
}
