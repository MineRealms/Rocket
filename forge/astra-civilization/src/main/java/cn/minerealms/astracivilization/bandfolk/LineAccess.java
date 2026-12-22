package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** Project a placement into the walking space without touching the level. A
 * gate is safe to close only from the side still connected to the supply box.
 * Movement itself stays with the ordinary mob navigator, including door rules. */
final class LineAccess {
    private LineAccess() {}
    private static final int LIMIT=384;
    private static final String EXIT="ClearPassage";

    private static boolean open(ServerLevel level,BlockPos p,BlockPos future) {
        if (p.equals(future) || !level.hasChunkAt(p) || level.isOutsideBuildHeight(p)
                || !level.getWorldBorder().isWithinBounds(p)) return false;
        var state=level.getBlockState(p);
        return state.getFluidState().isEmpty() && state.getCollisionShape(level,p).isEmpty()
                && !state.is(Blocks.FIRE) && !state.is(Blocks.SOUL_FIRE) && !state.is(Blocks.POWDER_SNOW);
    }

    private static boolean stand(ServerLevel level,BlockPos p,BlockPos future) {
        if (!open(level,p,future) || !open(level,p.above(),future)) return false;
        var floor=p.below();
        var state=level.getBlockState(floor);
        return state.getFluidState().isEmpty() && state.isFaceSturdy(level,floor,Direction.UP)
                && !state.is(Blocks.MAGMA_BLOCK) && !state.is(Blocks.CACTUS);
    }

    // Bounded best-first search. No arbitrary diagonal corner cutting, drops,
    // climbing on the hypothetical cell, or generation beyond loaded chunks.
    static boolean route(ServerLevel level,BlockPos from,BlockPos depot,BlockPos future) {
        if (!level.hasChunkAt(depot) || !from.closerThan(depot,48) || !open(level,from,future)
                || !open(level,from.above(),future)) return false;
        var frontier=new PriorityQueue<BlockPos>(Comparator.comparingDouble(depot::distSqr));
        var seen=new HashSet<BlockPos>();
        frontier.add(from);
        seen.add(from);
        for (int n=0;n<LIMIT && !frontier.isEmpty();n++) {
            var p=frontier.poll();
            int dx=Math.abs(p.getX()-depot.getX()), dz=Math.abs(p.getZ()-depot.getZ());
            if (dx+dz==1 && Math.abs(p.getY()-depot.getY())<=1) return true;
            for (var d:Direction.Plane.HORIZONTAL) {
                var side=p.relative(d);
                if (seen.contains(side)) continue;
                BlockPos next=side;
                if (!stand(level,side,future)) {
                    if (open(level,p.above(2),future) && stand(level,side.above(),future)) next=side.above();
                    else if (open(level,side.above(),future) && stand(level,side.below(),future)) next=side.below();
                    else continue;
                }
                if (seen.add(next)) frontier.add(next);
            }
        }
        return false;
    }

    static boolean retreat(CrewOrder w) {
        if (!w.actor.contains(EXIT)) return false;
        var gate=BlockPos.of(w.actor.getLong(EXIT));
        var depot=w.site(LineOrders.BOX);
        var hand=w.hand;
        if (depot==null || !w.level.hasChunkAt(depot) || !w.level.hasChunkAt(gate)) {
            w.pause("退路或建材箱未加载，保留建材");
            return true;
        }
        if (!w.level.isEmptyBlock(gate) || !new AABB(gate).intersects(hand.getBoundingBox())
                && route(w.level,hand.blockPosition(),depot,gate)) {
            w.actor.remove(EXIT);
            hand.jobs.routeTicks=0;
            hand.getNavigation().stop();
            return false;
        }
        if (hand.brain.routeDeferred(depot) || ++hand.jobs.routeTicks>48) {
            hand.jobs.routeTicks=0;
            w.pause("封口前需留出回建材箱的通路 "+gate.toShortString());
        } else {
            w.actor.putString("Message","先退到建材箱一侧，再封口 "+gate.toShortString());
            hand.brain.walkToStorage(depot,1.0);
        }
        return true;
    }

    static boolean clear(CrewOrder w,BlockPos gate) {
        var depot=w.site(LineOrders.BOX);
        if (depot==null || !w.level.hasChunkAt(depot)) {
            w.pause("建材箱未加载，暂缓封口"); return false;
        }
        // In an open field the eight neighbouring columns form a bypass.
        boolean bypass=true;
        for (int x=-1;x<=1 && bypass;x++) for (int z=-1;z<=1;z++) {
            if ((x!=0 || z!=0) && !stand(w.level,gate.offset(x,0,z),gate)) { bypass=false; break; }
        }
        if (bypass) return true;
        if (!route(w.level,w.hand.blockPosition(),depot,gate)) {
            w.actor.putLong(EXIT,gate.asLong());
            retreat(w);
            return false;
        }
        if (LineSite.shared(w.job)) {
            var mate=w.job.getCompound(w.role.equals("A") ? "B" : "A");
            if (mate.hasUUID("Worker") && w.band.hands.containsKey(mate.getUUID("Worker"))) {
                if (!(CrewOrders.resolve(w.level,w.band,mate.getUUID("Worker")) instanceof HandEntity other)) {
                    w.pause("同伴未加载，暂缓封口"); return false;
                }
                if (!route(w.level,other.blockPosition(),depot,gate)) {
                    if (!mate.contains(EXIT)) mate.putLong(EXIT,gate.asLong());
                    LineSite.waitFor(w,"等同伴退出通道 "+gate.toShortString());
                    return false;
                }
            }
        }
        return true;
    }
}
