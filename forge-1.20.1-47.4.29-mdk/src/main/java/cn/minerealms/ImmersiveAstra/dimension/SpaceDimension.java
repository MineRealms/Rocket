package cn.minerealms.ImmersiveAstra.dimension;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

public final class SpaceDimension {
    public static final ResourceKey<Level> SPACE_DIMENSION = ResourceKey.create(
            Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "space"));

    private SpaceDimension() {}
}
