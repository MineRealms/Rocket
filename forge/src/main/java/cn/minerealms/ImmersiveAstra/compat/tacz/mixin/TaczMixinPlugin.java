package cn.minerealms.ImmersiveAstra.compat.tacz.mixin;

import net.minecraftforge.fml.loading.FMLLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/** Don't even request TaCZ bytecode on installations without the optional mod. */
public final class TaczMixinPlugin implements IMixinConfigPlugin {
    @Override public List<String> getMixins() {
        var mods = FMLLoader.getLoadingModList();
        return mods != null && mods.getModFileById("tacz") != null
                ? List.of("GunImpulseMixin", "GunPackMixin", "AttachmentTagsMixin", "VacuumBulletMixin") : List.of();
    }

    @Override public boolean shouldApplyMixin(String target, String mixin) { return true; }
    @Override public void onLoad(String pkg) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> own, Set<String> others) {}
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
