package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcStoragePath;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** One short-lived wait per loaded worker. A lost edge cannot release a
 * resource: the owner of every link is rechecked before a cycle can break. */
final class DockTraffic {
    enum Kind { TURN, PICKUP, CUTTER }
    private UUID owner;
    private BlockPos at, yielded;
    private Kind kind;
    private long since, until, yieldUntil, maxWait;
    private int releases;

    int releases() { return releases; }
    long longest() { return maxWait; }
    boolean yielded(ServerLevel level,BlockPos p) {
        return p.equals(yielded) && yieldUntil>level.getGameTime();
    }

    private static UUID blocker(ServerLevel level,BlockPos at,Kind kind) {
        if (!level.hasChunkAt(at)) return null;
        return switch (kind) {
            case TURN -> NpcStoragePath.ahead(level,at);
            case PICKUP -> HandJobs.holder(level,at);
            case CUTTER -> ToolReturn.holder(level,at);
        };
    }

    void clear() { owner=null; at=null; kind=null; }

    void obtained(ServerLevel level,BlockPos p) {
        if (p.equals(at)) {
            maxWait=Math.max(maxWait,level.getGameTime()-since);
            clear();
        }
    }

    // Physical cargo sets priority but can never be seized. The loop can
    // surrender only an unused pickup reservation or an unserved queue slot.
    void waitFor(ServerLevel level,HandEntity hand,BlockPos pos,Kind type) {
        long now=level.getGameTime();
        var other=blocker(level,pos,type);
        if (other==null || hand.getUUID().equals(other)) return;
        if (!pos.equals(at) || now>=until) since=now;
        if (other.equals(owner) && kind==type && pos.equals(at) && now+3<until) return;
        owner=other;
        at=pos.immutable();
        kind=type;
        until=now+switch (type) { case TURN -> 7; case PICKUP -> 38; case CUTTER -> 48; };
        var current=hand;
        HandEntity yielding=null;
        DockTraffic edge=null;
        long cheapest=Long.MAX_VALUE;
        // No entity queries by area. A very long chain waits for normal expiry.
        for (int hops=0;hops<16;hops++) {
            var request=current.jobs.traffic;
            if (request.owner==null || now>=request.until
                    || !request.owner.equals(blocker(level,request.at,request.kind))
                    || !(level.getEntity(request.owner) instanceof HandEntity holder)
                    || !holder.isAlive() || holder.level()!=level || holder.commander()==null) return;
            var next=holder.jobs.traffic;
            if (request.kind!=Kind.CUTTER && next.at!=null && !next.at.equals(request.at)
                    && (request.kind==Kind.TURN || !holder.jobs.isCarrying() && holder.jobs.freight.isEmpty())) {
                long score=(holder.recovery.urgent() || Response.onDuty(holder)?10000:0)
                        +(!holder.jobs.freight.isEmpty() || holder.jobs.isCarrying()?2000:0)
                        +Math.min(1000,Math.max(0,now-next.since))+Math.min(100,next.releases)*20L;
                if (score<cheapest) { cheapest=score; yielding=holder; edge=request; }
            }
            if (holder==hand) {
                if (edge==null || yielding==null) return;
                var id=yielding.getUUID();
                var point=edge.at;
                if (!(edge.kind==Kind.TURN ? NpcStoragePath.withdraw(level,point,id)
                        : HandJobs.renounce(level,point,id))) return;
                var released=yielding.jobs.traffic;
                released.yielded=point;
                released.yieldUntil=now+12;
                released.releases++;
                edge.clear();
                if (CrewOrder.assigned(level,yielding)) {
                    var band=BandData.get(level).forHand(id);
                    var order=new CrewOrder(level,yielding,band);
                    order.actor.putInt("YieldCount",order.actor.getInt("YieldCount")+1);
                    TaskTrace.record(order,"互等解除","让出未取用的仓口 "+point.toShortString()+"，保留实物和当前步骤");
                    BandData.get(level).setDirty();
                }
                return;
            }
            current=holder;
        }
    }
}
