package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** A hint for crews reaching an empty tool chest. The chest remembers only
 * who last took a cutter. A hint never reserves an item or recreates a stack. */
final class ToolReturn {
    private ToolReturn() {}
    private static final String USER="AstraCutterUser";
    private static final String HOME="CutterReceipt";

    static void borrowed(CrewOrder order,BlockPos at,int slot) {
        if (slot!=8 || order.bag.getItem(slot).isEmpty() || !order.level.hasChunkAt(at)) return;
        var tile=order.level.getBlockEntity(at);
        if (tile==null) return;
        order.actor.putLong(HOME,at.asLong());
        order.actor.putString("CutterLevel",order.level.dimension().location().toString());
        tile.getPersistentData().putUUID(USER,order.hand.getUUID());
        tile.setChanged();
    }

    static boolean out(ServerLevel level,BlockPos at) {
        if (!level.hasChunkAt(at)) return false;
        var tile=level.getBlockEntity(at);
        if (tile==null || !tile.getPersistentData().hasUUID(USER)) return false;
        var id=tile.getPersistentData().getUUID(USER);
        var band=BandData.get(level).forHand(id);
        if (band==null) return false;
        var job=FactoryFleet.forHand(band.workOrder.getCompound("Job"),id);
        if (!job.getBoolean("Active") || !CrewOrder.matches(job,"A",id)) return false;
        var actor=job.getCompound("A");
        if (!actor.contains(HOME) || actor.getLong(HOME)!=at.asLong()
                || !level.dimension().location().toString().equals(actor.getString("CutterLevel"))) return false;
        var carrier=level.getEntity(id);
        return carrier==null || carrier instanceof HandEntity h && !h.jobs.freight.getItem(8).isEmpty();
    }

    static void settled(CrewOrder order) {
        if (!order.actor.contains(HOME)) return;
        var at=BlockPos.of(order.actor.getLong(HOME));
        if (order.level.hasChunkAt(at) && order.level.dimension().location().toString().equals(order.actor.getString("CutterLevel"))) {
            var tile=order.level.getBlockEntity(at);
            if (tile!=null && tile.getPersistentData().hasUUID(USER)
                    && order.hand.getUUID().equals(tile.getPersistentData().getUUID(USER))) {
                tile.getPersistentData().remove(USER);
                tile.setChanged();
            }
        }
        order.actor.remove(HOME);
        order.actor.remove("CutterLevel");
    }
}
