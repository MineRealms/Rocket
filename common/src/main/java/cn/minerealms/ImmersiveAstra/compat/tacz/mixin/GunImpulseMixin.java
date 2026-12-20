package cn.minerealms.ImmersiveAstra.compat.tacz.mixin;

import cn.minerealms.ImmersiveAstra.compat.tacz.TaczIntegration;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.tacz.guns.item.ModernKineticGunScriptAPI", remap = false)
abstract class GunImpulseMixin {
    @Shadow private LivingEntity shooter;
    @Shadow private ItemStack itemStack;
    @Shadow private ResourceLocation gunId;

    @Inject(method = "applyRecoilPush(Lcom/tacz/guns/resource/modifier/AttachmentCacheProperty;IFF)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void ia$push(@Coerce Object properties, int pellets, float pitch, float yaw, CallbackInfo ci) {
        if (TaczIntegration.push(shooter, itemStack, gunId, properties, pellets, pitch, yaw)) ci.cancel();
    }
}
