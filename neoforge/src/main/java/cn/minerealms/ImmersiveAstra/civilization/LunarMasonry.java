package cn.minerealms.ImmersiveAstra.civilization;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.*;
import net.neoforged.fml.ModList;

final class LunarMasonry extends StructureProcessor {
    static final LunarMasonry INSTANCE = new LunarMasonry();
    static final MapCodec<LunarMasonry> CODEC = MapCodec.unit(INSTANCE);
    private static final ResourceLocation BRICKS = ResourceLocation.fromNamespaceAndPath("thaumcraft", "arcane_stone_bricks");

    @Override public StructureTemplate.StructureBlockInfo process(LevelReader level, BlockPos origin, BlockPos pivot,
            StructureTemplate.StructureBlockInfo local, StructureTemplate.StructureBlockInfo placed,
            StructurePlaceSettings settings, StructureTemplate template) {
        if (placed.state().is(Blocks.CHISELED_STONE_BRICKS) && ModList.get().isLoaded("thaumcraft") && BuiltInRegistries.BLOCK.containsKey(BRICKS)) {
            Block inlay = BuiltInRegistries.BLOCK.get(BRICKS);
            return new StructureTemplate.StructureBlockInfo(placed.pos(), inlay.defaultBlockState(), null);
        }
        return placed;
    }

    @Override protected StructureProcessorType<?> getType() { return Civilization.LUNAR_MASONRY.get(); }
}
