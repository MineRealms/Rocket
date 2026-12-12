package cn.minerealms.astracivilization.mixin;

import cn.minerealms.astracivilization.bandfolk.ZombieChestOwnership;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = net.minecraft.world.RandomizableContainer.class, remap = false)
interface BandfolkChestLootMixin {
    @Inject(method = "unpackLootTable", at = @At("HEAD"), remap = false)
    private void bandfolk$rememberChestSource(Player player, CallbackInfo callback) {
        if ((Object) this instanceof RandomizableContainerBlockEntity container)
            ZombieChestOwnership.rememberLootSource(container);
    }
}
