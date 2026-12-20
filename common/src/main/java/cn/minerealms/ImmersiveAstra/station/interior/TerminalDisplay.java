package cn.minerealms.ImmersiveAstra.station.interior;

import cn.minerealms.ImmersiveAstra.station.TerminalService;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import java.util.Arrays;

/** Read-only mirror of the station at the mounting point. No second inventory or energy store. */
abstract class TerminalDisplay extends BlockEntity {
    private String[] lines = new String[0];
    TerminalDisplay(BlockPos p, BlockState s) { super(StationInteriors.TERMINAL_ENTITY.get(),p,s); }
    public final boolean online() { return lines.length==3; }
    public final String line(int i) { return i>=0 && i<lines.length ? lines[i] : i==0 ? "OFFLINE" : ""; }
    final void refresh(ServerLevel level) {
        var next=TerminalService.read(level,worldPosition,getBlockState());
        if (!Arrays.equals(lines,next)) {
            lines=next;
            level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
        }
    }
    final CompoundTag snapshot() {
        var tag=new CompoundTag();
        if (online()) for(int i=0;i<3;i++) tag.putString("Text"+i,lines[i]);
        return tag;
    }
    final void accept(CompoundTag tag) {
        lines=tag.contains("Text0") ? new String[]{tag.getString("Text0"),tag.getString("Text1"),tag.getString("Text2")} : new String[0];
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
