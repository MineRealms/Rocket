package cn.minerealms.ImmersiveAstra.frontier.agriculture;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

final class MartianSeep extends Feature<NoneFeatureConfiguration> {
    private static final ResourceLocation MARS = ResourceLocation.parse("gcyr:mars");
    private static final TagKey<Block> HOST = TagKey.create(Registries.BLOCK, ResourceLocation.parse("immersiveastra:martian_seep_host"));

    MartianSeep() { super(NoneFeatureConfiguration.CODEC); }

    static boolean isMars(Level level) { return level.dimension().location().equals(MARS); }

    private static boolean isFloor(WorldGenLevel world, BlockPos pos) {
        return world.isEmptyBlock(pos) && world.isEmptyBlock(pos.above())
                && world.getBlockState(pos.below()).is(HOST) && !world.canSeeSky(pos);
    }

    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        var level = context.level();
        if (!isMars(level.getLevel())) return false;
        var rng = context.random();
        var cursor = context.origin().mutable();
        for (int i = 0; i < 32 && cursor.getY() > level.getMinBuildHeight() + 1; i++, cursor.move(0, -1, 0)) {
            if (!isFloor(level, cursor)) continue;
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
                if (x*x + z*z > 5 || ((x != 0 || z != 0) && rng.nextInt(3) == 0)) continue;
                BlockPos pos = cursor.offset(x, 0, z);
                if (!isFloor(level, pos)) continue;
                setBlock(level, pos.below(), MartianAgriculture.MARL.get().defaultBlockState());
                var crop = (CropBlock) ((x == 0 && z == 0) || rng.nextBoolean()
                        ? MartianAgriculture.LANTERN.get() : MartianAgriculture.ROOT.get());
                setBlock(level, pos, crop.getStateForAge(x == 0 && z == 0 ? 7 : 3 + rng.nextInt(5)));
            }
            return true;
        }
        return false;
    }
}
