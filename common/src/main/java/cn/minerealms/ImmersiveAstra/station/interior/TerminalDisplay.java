package cn.minerealms.ImmersiveAstra.station.interior;

import cn.minerealms.ImmersiveAstra.station.TerminalService;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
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
    private static final Component OFFLINE = Component.translatable("ia.ui.lcd.offline");
    private Component[] display = new Component[0];

    public final String line(int i) {
        if (i >= 0 && i < display.length) return display[i].getString();
        return i == 0 ? OFFLINE.getString() : "";
    }

    private static Component label(String text) {
        if (!text.startsWith("ia.ui.lcd.")) return Component.literal(text);
        int split = text.indexOf('|');
        return split < 0 ? Component.translatable(text)
                : Component.translatable(text.substring(0, split), text.substring(split + 1));
    }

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
        display = Arrays.stream(lines).map(TerminalDisplay::label).toArray(Component[]::new);
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
