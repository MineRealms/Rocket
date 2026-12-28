package cn.minerealms.ImmersiveAstra.space.mixin;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * GCYR and GTNN already populate search via their GT display generators. Registrate
 * 1.21 also opts every item into SEARCH directly by default. Switch off that default
 * before builders capture it, leaving explicit tabs and duplicate validation intact.
 */
@Pseudo
@Mixin(targets = "com.tterrag.registrate.AbstractRegistrate", remap = false)
abstract class AddonSearchTabMixin {
    @Shadow private ResourceKey<CreativeModeTab> defaultCreativeModeTab;

    @Inject(method = "<init>(Ljava/lang/String;)V", at = @At("RETURN"))
    private void ia$useAddonSearchEntries(String modId, CallbackInfo ci) {
        if (("gcyr".equals(modId) || "gtnn".equals(modId)) && defaultCreativeModeTab == CreativeModeTabs.SEARCH)
            defaultCreativeModeTab = null;
    }
}
