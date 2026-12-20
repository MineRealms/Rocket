package cn.minerealms.ImmersiveAstra.station.interior;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

public final class TerminalEntity extends TerminalDisplay {
    public TerminalEntity(BlockPos pos,BlockState state) { super(pos,state); }
    @Override public CompoundTag getUpdateTag(net.minecraft.core.HolderLookup.Provider registries) { return snapshot(); }
    @Override public void loadAdditional(CompoundTag tag,net.minecraft.core.HolderLookup.Provider registries) {
        super.loadAdditional(tag,registries);
        accept(tag);
    }
}
