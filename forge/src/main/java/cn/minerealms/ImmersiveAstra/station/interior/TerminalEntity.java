package cn.minerealms.ImmersiveAstra.station.interior;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

public final class TerminalEntity extends TerminalDisplay {
    public TerminalEntity(BlockPos pos,BlockState state) { super(pos,state); }
    @Override public CompoundTag getUpdateTag() { return snapshot(); }
    @Override public void load(CompoundTag tag) {
        super.load(tag);
        accept(tag);
    }
}
