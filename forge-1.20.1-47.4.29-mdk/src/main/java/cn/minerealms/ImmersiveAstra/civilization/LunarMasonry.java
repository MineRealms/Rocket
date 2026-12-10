package cn.minerealms.ImmersiveAstra.civilization;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.*;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

final class LunarMasonry extends StructureProcessor {
    static final LunarMasonry INSTANCE = new LunarMasonry();
    static final Codec<LunarMasonry> CODEC = Codec.unit(INSTANCE);
    private static final ResourceLocation BRICKS = ResourceLocation.fromNamespaceAndPath("thaumcraft", "arcane_stone_bricks");

    @Override public StructureTemplate.StructureBlockInfo process(LevelReader level, BlockPos origin, BlockPos pivot,
            StructureTemplate.StructureBlockInfo local, StructureTemplate.StructureBlockInfo placed,
            StructurePlaceSettings settings, StructureTemplate template) {
        if (placed.state().is(Blocks.CHISELED_STONE_BRICKS) && ModList.get().isLoaded("thaumcraft") && ForgeRegistries.BLOCKS.containsKey(BRICKS)) {
            Block inlay = ForgeRegistries.BLOCKS.getValue(BRICKS);
            return new StructureTemplate.StructureBlockInfo(placed.pos(), inlay.defaultBlockState(), null);
        }
        return placed;
    }

    @Override protected StructureProcessorType<?> getType() { return Civilization.LUNAR_MASONRY.get(); }
}
