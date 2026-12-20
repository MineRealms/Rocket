package cn.minerealms.ImmersiveAstra.compat.tacz.mixin;

import cn.minerealms.ImmersiveAstra.compat.tacz.Chambering;
import com.google.gson.JsonElement;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.Map;

@Pseudo
@Mixin(targets = "com.tacz.guns.resource.manager.CommonDataManager", remap = false)
abstract class GunPackMixin {
    @ModifyVariable(method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At("HEAD"), argsOnly = true, require = 0)
    private Map<ResourceLocation, JsonElement> ia$variants(Map<ResourceLocation, JsonElement> input) {
        try {
            Enum<?> type = (Enum<?>) getClass().getMethod("getType").invoke(this);
            var result = Chambering.reload(input, type.name());
            // GunIndexManager builds a second sync cache from the original mutable scanner map.
            if (result != input && type.name().equals("GUN_INDEX")) {
                input.keySet().retainAll(result.keySet());
                input.putAll(result);
                return input;
            }
            return result;
        } catch (ReflectiveOperationException e) {
            com.mojang.logging.LogUtils.getLogger().warn("Cannot read TaCZ data type", e);
            return input;
        }
    }
}
