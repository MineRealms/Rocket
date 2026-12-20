package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;

import javax.annotation.Nullable;

/**
 * One read-only view per shot or sight sample. Vanilla voxel traversal stops at the first
 * missing column (including above build height). Shape queries see this same view, so a
 * block checking adjacent blocks cannot request a new chunk through the ray caster.
 */
final class LoadedAirspace implements BlockGetter {
    private final Level level;
    private int columnX = Integer.MIN_VALUE, columnZ;
    @Nullable private LevelChunk column;

    LoadedAirspace(Level level) { this.level = level; }

    boolean loaded(BlockPos pos) {
        if (!level.getWorldBorder().isWithinBounds(pos)) return false;
        int x = pos.getX() >> 4, z = pos.getZ() >> 4;
        if (x != columnX || z != columnZ) {
            columnX = x;
            columnZ = z;
            column = level.getChunkSource().getChunkNow(x, z);
        }
        return column != null;
    }

    @Override public BlockState getBlockState(BlockPos pos) {
        // A virtual collision surface terminates clip() without placing anything in the world.
        if (!loaded(pos)) return Blocks.BARRIER.defaultBlockState();
        return isOutsideBuildHeight(pos) ? Blocks.AIR.defaultBlockState() : column.getBlockState(pos);
    }

    @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }

    @Override @Nullable public BlockEntity getBlockEntity(BlockPos pos) {
        return loaded(pos) ? column.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK) : null;
    }

    @Override public int getHeight() { return level.getHeight(); }
    @Override public int getMinBuildHeight() { return level.getMinBuildHeight(); }
}
