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
        order.actor.putString("CutterItem",net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(order.bag.getItem(slot).getItem()).toString());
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

    static java.util.UUID holder(ServerLevel level,BlockPos at) {
        if (!out(level,at)) return null;
        return level.getBlockEntity(at).getPersistentData().getUUID(USER);
    }

    /** A paused power connection has no input batch or unfinished placements.
     * Pass its remaining step and real tool together, never just the receipt. */
    static boolean interrupted(ServerLevel level,HandEntity hand,BandData.Band band) {
        if (band==null || hand.jobs.freight.getItem(8).isEmpty() || hand.isPassenger() || hand.isTrading()
                || !hand.isAlive() || !band.commander.equals(hand.commander())
                || band.effectiveOrder(hand.getUUID())!=BandData.Order.WORK) return false;
        var w=new CrewOrder(level,hand,band);
        if (!w.job.getBoolean("Active") || !w.job.contains("Line") || w.job.contains("Workshop")
                || w.job.hasUUID("Rule") || w.job.getBoolean("Moon") || !CrewOrder.matches(w.job,"A",hand.getUUID())
                || !w.actor.contains(HOME) || !("接电".equals(w.stage()) || "还钳".equals(w.stage()))) return false;
        boolean emergency=hand.recovery.urgent() || Response.onDuty(hand) || w.actor.getBoolean("Retreat");
        if (!emergency) {
            if (w.actor.contains("ReliefAfter")) {
                w.actor.remove("ReliefAfter");
                w.actor.remove("Relief");
                hand.jobs.dispatchAfter=0;
                BandData.get(level).setDirty();
            }
            return false;
        }
        if (w.actor.getLong("ReliefAfter")>w.now) return false;
        w.actor.putLong("ReliefAfter",w.now+20);
        w.actor.putString("Relief","等待同队当面交接或原保管人恢复");
        w.actor.putString("Message","携钳员受伤、撤离或救援中，等候交接，禁止重新领钳");
        BandData.get(level).setDirty();
        if (!w.job.hasUUID("Issuer") || !band.canManage(w.job.getUUID("Issuer"))
                || !w.job.hasUUID("Team") || !band.commander.equals(w.job.getUUID("Team"))
                || w.book.hasUUID("First") || w.job.getInt("ToolRelays")>=4
                || !net.minecraftforge.event.ForgeEventFactory.getMobGriefingEvent(level,hand)
                || !(level.getPlayerByUUID(w.job.getUUID("Issuer")) instanceof net.minecraft.server.level.ServerPlayer player)
                || player.isSpectator()) return false;
        var at=w.site(w.job.getString("ToolBox"));
        var stage="接电".equals(w.stage());
        if (stage && !w.job.contains("Cable")) return false;
        var dest=stage?BlockPos.of(w.job.getLong("Cable")):at;
        var item=w.bag.getItem(8);
        if (at==null || at.asLong()!=w.actor.getLong(HOME) || !hand.getUUID().equals(holder(level,at))
                || at.asLong()!=w.job.getLong("ToolHome") || !level.hasChunkAt(dest) || !player.level().mayInteract(player,at)
                || !level.mayInteract(player,dest) || !CrewSpace.mayUse(level,at,band.commander)
                || !CrewSpace.mayUse(level,dest,band.commander) || !CrewSpace.mayUse(level,hand.blockPosition(),band.commander)
                || HandStorage.locked(level,at) || HandStorage.forOrder(level,band,at)==null
                || !net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item.getItem()).toString().equals(w.actor.getString("CutterItem"))
                || item.getCount()!=1) return false;
        for (int i=0;i<8;i++) if (!w.bag.getItem(i).isEmpty()) return false;
        var next=level.getEntitiesOfClass(HandEntity.class,hand.getBoundingBox().inflate(3),
                h->h!=hand && hand.distanceToSqr(h)<=9 && band.hands.containsKey(h.getUUID())
                        && CrewOrders.eligible(h,band) && !CrewOrder.assigned(level,h) && !h.recovery.hungry()
                        && !h.isSleeping() && !h.isNoAi() && h.getTarget()==null && h.jobs.gatherId==null
                        && !HandTerrain.committed(band,h) && h.hasLineOfSight(hand) && hand.hasLineOfSight(h)
                        && CrewSpace.mayUse(level,h.blockPosition(),band.commander)
                        && !h.brain.routeDeferred(dest) && DockRoute.safe(level,h,dest,at,0)
                        && net.minecraftforge.event.ForgeEventFactory.getMobGriefingEvent(level,h))
                .stream().min(java.util.Comparator.comparingDouble(h->dest.distToCenterSqr(h.position()))).orElse(null);
        if (next==null) return false;
        next.jobs.interrupt(next);
        next.getNavigation().stop();
        next.jobs.freight.setItem(8,w.bag.removeItemNoUpdate(8));
        w.actor.putUUID("PreviousWorker",hand.getUUID());
        w.actor.putUUID("Worker",next.getUUID());
        w.actor.putString("Name",next.getName().getString());
        w.actor.remove("ReliefAfter");
        w.actor.remove("Relief");
        w.actor.remove("Retreat");
        w.actor.putString("Message","已当面接钳，继续"+w.stage());
        w.job.putInt("ToolRelays",w.job.getInt("ToolRelays")+1);
        var recipient=new CrewOrder(level,next,band);
        borrowed(recipient,at,8);
        recipient.receipt();
        hand.jobs.traffic.clear();
        hand.jobs.buildId=null;
        hand.jobs.layout=null;
        next.jobs.dispatchAfter=w.now+1;
        next.jobs.routeTicks=0;
        TaskTrace.record(recipient,"当面交钳",hand.getName().getString()+" 交给 "+next.getName().getString()+"，继续"+w.stage());
        return true;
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
        order.actor.remove("CutterItem");
        order.actor.remove("ReliefAfter");
        order.actor.remove("Relief");
    }
}
