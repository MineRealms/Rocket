package cn.minerealms.ImmersiveAstra.mixin.launch;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Map;
import java.util.function.Function;

@Mixin(targets = "net.minecraft.resources.RegistryOps$1")
abstract class RegistryLookupCacheMixin {
    @Redirect(method = "*", at = @At(value = "INVOKE", target = "Ljava/util/Map;computeIfAbsent(Ljava/lang/Object;Ljava/util/function/Function;)Ljava/lang/Object;"), remap = false)
    private <K, V> V immersiveastra$resolveRegistry(Map<K, V> cache, K key, Function<? super K, ? extends V> lookup) {
        // GTCEu lazily resolves recipe conditions while multiple Netty threads encode the shared recipes.
        synchronized (cache) {
            return cache.computeIfAbsent(key, lookup);
        }
    }
}
