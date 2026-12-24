package cn.minerealms.ImmersiveAstra.frontier.agriculture;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

public final class HydroponicCrops {
    private static final TagKey<Block> EXTRA_CROPS = TagKey.create(Registries.BLOCK,
            ResourceLocation.parse("immersiveastra:hydroponic_crops"));
    private static final TagKey<Block> EXCLUDED_CROPS = TagKey.create(Registries.BLOCK,
            ResourceLocation.parse("immersiveastra:hydroponic_excluded_crops"));

    private HydroponicCrops() {}

    public static boolean supports(BlockState plant) {
        return !plant.is(EXCLUDED_CROPS) && !waterDependent(plant)
                && !plant.hasProperty(BlockStateProperties.WATERLOGGED)
                && plant.getFluidState().isEmpty() && !(plant.getBlock() instanceof DoublePlantBlock)
                && (plant.getBlock() instanceof CropBlock || plant.is(EXTRA_CROPS)) && age(plant) != null;
    }

    private static boolean waterDependent(BlockState plant) {
        return plant.is(Blocks.PITCHER_CROP);
    }

    public static boolean mature(BlockState plant) {
        if (plant.getBlock() instanceof CropBlock crop) return crop.isMaxAge(plant);
        var age = age(plant);
        return age != null && plant.getValue(age) == maximum(age);
    }

    public static BlockState unripe(BlockState plant) {
        var age = age(plant);
        return age == null ? plant : plant.setValue(age, maximum(age) - 1);
    }

    private static IntegerProperty age(BlockState plant) {
        for (var property : plant.getProperties())
            if (property instanceof IntegerProperty age && age.getName().equals("age") && maximum(age) > 0) return age;
        return null;
    }

    private static int maximum(IntegerProperty age) {
        return age.getPossibleValues().stream().mapToInt(Integer::intValue).max().orElse(0);
    }
}
