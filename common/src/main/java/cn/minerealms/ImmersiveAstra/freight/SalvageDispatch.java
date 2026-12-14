package cn.minerealms.ImmersiveAstra.freight;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;

/** Same-thread physical handoff to a neighbouring dispatch bus. No new transport or delivery record. */
public final class SalvageDispatch {
    private SalvageDispatch() {}
    public static int transfer(ServerPlayer player, BarrelBlockEntity barrel) {
        var level=player.serverLevel();
        if (barrel.getLevel()!=level || barrel.isRemoved() || !barrel.canOpen(player)) return 0;
        int count=0;
        for (var side:Direction.values()) {
            var at=barrel.getBlockPos().relative(side);
            if (!level.hasChunkAt(at) || !level.mayInteract(player,at)
                    || !(level.getBlockEntity(at) instanceof FreightPortBlockEntity tile)
                    || !tile.canOpen(player)) continue;
            var port=tile.port();
            if (port==null || !port.publicAccess() || !port.sending || !port.owner.equals(player.getUUID())) continue;
            for (int i=0;i<barrel.getContainerSize();i++) {
                var source=barrel.getItem(i);
                if (source.isEmpty()) continue;
                var left=source.copy();
                for (int j=0;!left.isEmpty() && j<port.stock.getSlots();j++)
                    left=port.stock.insertItem(j,left,false);
                if (left.getCount()==source.getCount()) continue;
                count+=source.getCount()-left.getCount();
                barrel.setItem(i,left);
            }
            if (count>0) {
                barrel.setChanged();
                return count;
            }
        }
        return 0;
    }
}
