package cn.minerealms.armory;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

final class LaserTile extends LaserStation {
    LaserTile(BlockPos pos, BlockState state) { super(pos, state); }

    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        writeStation(tag);
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        readStation(tag);
    }
}
