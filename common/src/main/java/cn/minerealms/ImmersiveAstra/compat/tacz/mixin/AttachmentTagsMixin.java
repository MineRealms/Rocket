package cn.minerealms.ImmersiveAstra.compat.tacz.mixin;

import cn.minerealms.ImmersiveAstra.compat.tacz.Chambering;
import com.google.gson.JsonElement;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;
import java.util.Map;

@Pseudo
@Mixin(targets = "com.tacz.guns.resource.manager.AttachmentsTagManager", remap = false)
abstract class AttachmentTagsMixin {
    @ModifyVariable(method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At("HEAD"), argsOnly = true, require = 0)
    private Map<ResourceLocation, List<JsonElement>> ia$variants(Map<ResourceLocation, List<JsonElement>> input) {
        return Chambering.tags(input);
    }
}
