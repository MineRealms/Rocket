package cn.minerealms.ImmersiveAstra.gcyr.mixin;

import cn.minerealms.ImmersiveAstra.compat.GcyrCompatibility;
import cn.minerealms.ImmersiveAstra.core.feature.ExternalElevatorTakeover;
import net.minecraftforge.fml.loading.FMLLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

public final class GcyrMixinPlugin implements IMixinConfigPlugin {
    @Override
    public void onLoad(String mixinPackage) {}

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith(".GtcaElevatorTakeoverMixin")) return canTakeOverGtcaElevator();
        return GcyrCompatibility.allows(mixinClassName);
    }

    private static boolean canTakeOverGtcaElevator() {
        var mods = FMLLoader.getLoadingModList();
        var gtca = mods == null ? null : mods.getModFileById("gtca");
        return gtca != null && ExternalElevatorTakeover.supported(gtca.getFile()::findResource);
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName,
                         IMixinInfo mixinInfo) {
        if (mixinClassName.endsWith(".GtcaElevatorTakeoverMixin")) ExternalElevatorTakeover.apply(targetClass);
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName,
                          IMixinInfo mixinInfo) { GcyrCompatibility.applied(mixinClassName); }
}
