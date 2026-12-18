package cn.minerealms.ImmersiveAstra.gcyr.mixin;

import com.mojang.logging.LogUtils;
import net.minecraft.data.recipes.FinishedRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

/** The pinned GCYR uses codec fuel recipes, not Pollution's legacy GT recipe map. */
@Pseudo
@Mixin(targets = "meowmel.pollution.loaders.recipes.GCYRRocketFuels", remap = false)
public abstract class PollutionLegacyGcyrFuelMixin {
    @Inject(method = "init(Ljava/util/function/Consumer;)V", at = @At("HEAD"), cancellable = true)
    private static void immersiveastra$replaceRemovedFuelApi(Consumer<FinishedRecipe> provider, CallbackInfo callback) {
        if (cn.minerealms.ImmersiveAstra.compat.GcyrCompatibility.codecFuelBuilder()) {
            cn.minerealms.ImmersiveAstra.gcyr.PollutionFuels.register(provider);
        } else {
            LogUtils.getLogger().warn("[Immersive Astra] Unsupported GCYR fuel API, omitting two legacy Pollution fuels");
        }
        callback.cancel();
    }
}
