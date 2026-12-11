package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.bandfolk.ZombieChestOwnership;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RandomizableContainerBlockEntity.class, remap = false)
abstract class BandfolkChestLootMixin implements ZombieChestOwnership.LootSource {
    @Shadow(aliases = "f_59605_", remap = false) @Nullable protected ResourceLocation lootTable;

    @Override public ResourceLocation bandfolk$getPendingLoot() {
        return lootTable;
    }

    @Inject(method = {"unpackLootTable", "m_59640_"}, at = @At("HEAD"), remap = false)
    private void bandfolk$rememberChestSource(Player player, CallbackInfo callback) {
        var container = (RandomizableContainerBlockEntity)(Object)this;
        if (lootTable != null && container.getLevel() != null && !container.getLevel().isClientSide) {
            ZombieChestOwnership.rememberLootSource(container, lootTable);
        }
    }
}
