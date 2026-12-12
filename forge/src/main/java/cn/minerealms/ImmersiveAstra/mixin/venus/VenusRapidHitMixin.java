package cn.minerealms.ImmersiveAstra.mixin.venus;

import cn.minerealms.ImmersiveAstra.venus.VenusGear;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(value = LivingEntity.class, remap = false)
abstract class VenusRapidHitMixin {
    @Group(name = "venusHurtCooldown", min = 1, max = 1)
    @Redirect(method = "hurt", require = 0,
            slice = @Slice(from = @At(value = "FIELD", target =
                    "Lnet/minecraft/tags/DamageTypeTags;BYPASSES_COOLDOWN:Lnet/minecraft/tags/TagKey;")),
            at = @At(value = "INVOKE", ordinal = 0, target =
                    "Lnet/minecraft/world/damagesource/DamageSource;is(Lnet/minecraft/tags/TagKey;)Z"))
    private boolean astra$devCheckCooldown(DamageSource source, TagKey<DamageType> tag) {
        return astra$bypassesCooldown(source, tag);
    }

    @Group(name = "venusHurtCooldown", min = 1, max = 1)
    @Redirect(method = "m_6469_", require = 0,
            slice = @Slice(from = @At(value = "FIELD", target =
                    "Lnet/minecraft/tags/DamageTypeTags;f_273918_:Lnet/minecraft/tags/TagKey;")),
            at = @At(value = "INVOKE", ordinal = 0, target =
                    "Lnet/minecraft/world/damagesource/DamageSource;m_269533_(Lnet/minecraft/tags/TagKey;)Z"))
    private boolean astra$srgCheckCooldown(DamageSource source, TagKey<DamageType> tag) {
        return astra$bypassesCooldown(source, tag);
    }

    @Unique
    private static boolean astra$bypassesCooldown(DamageSource source, TagKey<DamageType> tag) {
        return source.is(tag) || (source.is(DamageTypes.PLAYER_ATTACK)
                && source.getDirectEntity() instanceof Player player && VenusGear.isRapidWeapon(player.getMainHandItem()));
    }
}
