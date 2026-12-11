package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.bandfolk.HandEntity;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = EntityType.class, remap = false)
abstract class BandfolkVillagerTypeMixin {
    @Inject(method = {"create(Lnet/minecraft/world/level/Level;)Lnet/minecraft/world/entity/Entity;",
            "m_20615_(Lnet/minecraft/world/level/Level;)Lnet/minecraft/world/entity/Entity;"},
            at = @At("HEAD"), cancellable = true, remap = false)
    private void bandfolk$createVillager(Level level, CallbackInfoReturnable<Entity> result) {
        if ((Object)this == EntityType.VILLAGER && EntityType.VILLAGER.isEnabled(level.enabledFeatures()))
            result.setReturnValue(new HandEntity(EntityType.VILLAGER, level));
    }

    @Inject(method = {"by", "m_20637_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private static void bandfolk$loadOldHand(CompoundTag tag, CallbackInfoReturnable<Optional<EntityType<?>>> result) {
        // Keep the original entity UUID and all job/member state when an old chunk loads.
        if ("bandfolk:hand".equals(tag.getString("id"))) result.setReturnValue(Optional.of(EntityType.VILLAGER));
    }
}
