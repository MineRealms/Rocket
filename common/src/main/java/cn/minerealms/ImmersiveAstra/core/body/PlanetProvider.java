package cn.minerealms.ImmersiveAstra.core.body;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.List;

public interface PlanetProvider {
    String id();
    List<DimensionBinding> discover();
    default ResourceKey<Level> destination(ItemStack stack) { return null; }
}
