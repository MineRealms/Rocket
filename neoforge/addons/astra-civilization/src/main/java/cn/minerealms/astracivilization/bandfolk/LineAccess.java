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
    private static final String YIELD="YieldCell";

    // Search data is discarded after one tentative block. A second worker can
    // stop at the first verified segment, not at an arbitrary explored node.
    private static final class Passage {
        int left=1024;
        final Set<BlockPos> exits=new HashSet<>();
    }

    private static BlockPos landing(ServerLevel level,BlockPos feet) {
        if (level.hasChunkAt(feet) && level.getBlockState(feet).getBlock() instanceof net.minecraft.world.level.block.StairBlock)
            return feet.above();
        return feet;
    }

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
        return !floor.equals(future) && state.getFluidState().isEmpty()
                && (state.isFaceSturdy(level,floor,Direction.UP)
                    || state.getBlock() instanceof net.minecraft.world.level.block.StairBlock)
                && !state.is(Blocks.MAGMA_BLOCK) && !state.is(Blocks.CACTUS);
    }

    // Bounded best-first search. No arbitrary diagonal corner cutting, drops,
    // climbing on the hypothetical cell, or generation beyond loaded chunks.
    static boolean route(ServerLevel level,BlockPos from,BlockPos depot,BlockPos future) {
        return route(level,from,depot,future,new Passage());
    }

    private static boolean route(ServerLevel level,BlockPos from,BlockPos depot,BlockPos future,Passage passage) {
        if (from.equals(future)) return false;
        from=landing(level,from);
        if (!level.hasChunkAt(depot) || !from.closerThan(depot,48) || !open(level,from,future)
                || !open(level,from.above(),future)) return false;
        var frontier=new PriorityQueue<BlockPos>(Comparator.comparingDouble(depot::distSqr));
        var parent=new HashMap<BlockPos,BlockPos>();
        frontier.add(from);
        parent.put(from,null);
        for (int n=0;n<LIMIT && !frontier.isEmpty() && passage.left-->0;n++) {
            var p=frontier.poll();
            int dx=Math.abs(p.getX()-depot.getX()), dz=Math.abs(p.getZ()-depot.getZ());
            if (passage.exits.contains(p) || dx+dz==1 && Math.abs(p.getY()-depot.getY())<=1) {
                for (var q=p;q!=null;q=parent.get(q)) passage.exits.add(q);
                return true;
            }
            for (var d:Direction.Plane.HORIZONTAL) {
                var side=p.relative(d);
                if (parent.containsKey(side)) continue;
                BlockPos next=side;
                if (!stand(level,side,future)) {
                    if (open(level,p.above(2),future) && stand(level,side.above(),future)) next=side.above();
                    else if (open(level,side.above(),future) && stand(level,side.below(),future)) next=side.below();
                    else continue;
                }
                if (!parent.containsKey(next)) {
                    parent.put(next,p);
                    frontier.add(next);
                }
            }
        }
        return false;
    }

    static boolean requestSpace(CrewOrder w,BlockPos pos,LinePlan plan) {
        var cell=new AABB(pos);
        boolean waiting=false;
        if (LineSite.shared(w.job)) for (var role:LineSite.slots(w.job)) {
            if (role.equals(w.role)) continue;
            var a=w.job.getCompound(role);
            if (a.hasUUID("Worker") && w.band.hands.containsKey(a.getUUID("Worker"))
                    && w.level.getEntity(a.getUUID("Worker")) instanceof HandEntity h && cell.intersects(h.getBoundingBox())) {
                if (!a.contains(YIELD)) a.putLong(YIELD,pos.asLong());
                waiting=true;
            }
        }
        if (!waiting) for (var mob:w.level.getEntitiesOfClass(net.minecraft.world.entity.PathfinderMob.class,cell)) {
            if (mob==w.hand || Response.onDuty(mob)) continue;
            var kit=mob.getPersistentData().getCompound(Response.KEY);
            if (mob instanceof HandEntity h) {
                if (h.jobs.pursuingWork() || !h.jobs.freight.isEmpty() || h.jobs.buildId!=null || h.jobs.gatherId!=null
                        || !h.getNavigation().isDone()) continue;
            } else if (!kit.hasUUID("Team") || !w.band.commander.equals(kit.getUUID("Team"))
                    || !kit.hasUUID("Issuer") || !w.band.canManage(kit.getUUID("Issuer"))) continue;
            if (kit.contains("Stock") || !Response.willing(w.level,mob,w.band)) continue;
            if (yieldToBuilder(w,mob,pos,plan)) {
                if (kit.hasUUID("Team")) {
                    kit.putLong("Until",w.level.getGameTime()+16);
                    kit.putString("Task","让出工位");
                    kit.putLong("At",pos.asLong());
                }
                waiting=true;
                break;
            }
        }
        if (waiting) LineSite.waitFor(w,"等同伴让出工位 "+pos.toShortString());
        return waiting;
    }

    // Only a relative working face survives the job. A rotated plan has the
    // same key when its block and local connection pattern rotate together.
    private static final String FACES="AstraBuildFaces";
    private static final int HISTORY=8;

    private static int relative(LinePlan.Cell cell,BlockPos feet) {
        if (!cell.front().getAxis().isHorizontal()) return -1;
        var facing=cell.front();
        for (int i=0;i<4;i++,facing=facing.getClockWise())
            if (cell.pos().relative(facing).equals(feet)) return i;
        return -1;
    }

    private static String shape(LinePlan.Cell cell) {
        int mask=(cell.links(Direction.UP)?16:0)|(cell.links(Direction.DOWN)?32:0);
        var facing=cell.front();
        for (int i=0;i<4;i++,facing=facing.getClockWise()) if (cell.links(facing)) mask|=1<<i;
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(cell.block())+"/"+mask;
    }

    // A placement rejected by protection or a colleague blocking the work
    // tells us nothing about the working side. Only our own egress matters.
    static void learnSide(HandEntity hand,LinePlan.Cell cell,boolean placed) {
        int side=relative(cell,hand.blockPosition());
        if (side<0 || !hand.onGround() || !hand.level().hasChunkAt(cell.pos())
                || placed && !hand.level().getBlockState(cell.pos()).is(cell.block())) return;
        var data=hand.getPersistentData();
        var rows=data.getList(FACES,10);
        if (rows.size()>HISTORY) rows=new net.minecraft.nbt.ListTag();
        var key=shape(cell);
        var scores=new byte[4];
        for (int i=rows.size()-1;i>=0;i--) {
            var old=rows.getCompound(i);
            if (!key.equals(old.getString("Shape"))) continue;
            var values=old.getByteArray("Scores");
            if (values.length==4) scores=values;
            rows.remove(i);
            break;
        }
        scores[side]=(byte)Math.max(-3,Math.min(3,scores[side]+(placed?1:-2)));
        var row=new net.minecraft.nbt.CompoundTag();
        row.putString("Shape",key);
        row.putByteArray("Scores",scores);
        while (rows.size()>=HISTORY) rows.remove(0);
        rows.add(row);
        data.put(FACES,rows);
    }

    private static BlockPos preferred(CrewOrder w,LinePlan.Cell cell,List<BlockPos> nearby,BlockPos nearest) {
        if (nearby.size()<2 || !cell.front().getAxis().isHorizontal()) return nearest;
        var rows=w.hand.getPersistentData().getList(FACES,10);
        if (rows.isEmpty() || rows.size()>HISTORY) return nearest;
        var key=shape(cell);
        for (int i=rows.size()-1;i>=0;i--) {
            var row=rows.getCompound(i);
            if (!key.equals(row.getString("Shape"))) continue;
            var scores=row.getByteArray("Scores");
            if (scores.length!=4) return nearest;
            var feet=w.hand.position();
            var best=nearest;
            for (var p:nearby) {
                if (p.distToCenterSqr(feet)>nearest.distToCenterSqr(feet)+.25) continue;
                if (scores[relative(cell,p)]>scores[relative(cell,best)]) best=p;
            }
            if (best.equals(nearest)) break;
            // One extra bounded test only for a tie that would actually
            // change the decision. The ordinary placement checks still run.
            var depot=w.site(LineOrders.BOX);
            if (depot!=null && CrewSpace.mayUse(w.level,best,w.band.commander)
                    && Response.safe(w.level,best,w.hand) && Response.safe(w.level,best.above(),w.hand)
                    && route(w.level,best,depot,cell.pos())) return best;
            break;
        }
        return nearest;
    }

    // Reaching a placement from inside its own cell is not a route failure.
    // Finish the half-step onto supported ground before rechecking reach.
    static boolean leaveCell(CrewOrder w,LinePlan.Cell target) {
        var cell=target.pos();
        var hand=w.hand;
        var feet=hand.position();
        var nearby=new ArrayList<BlockPos>(4);
        for (var dir:Direction.Plane.HORIZONTAL) {
            var p=cell.relative(dir);
            if (!stand(w.level,p,cell) || !hand.isWithinRestriction(p) || !w.level.getWorldBorder().isWithinBounds(p)) continue;
            var delta=net.minecraft.world.phys.Vec3.atBottomCenterOf(p).subtract(feet);
            if (w.level.noCollision(hand,hand.getBoundingBox().expandTowards(delta))) nearby.add(p);
        }
        var side=nearby.stream().min(Comparator.comparingDouble(p->p.distToCenterSqr(feet))).orElse(null);
        if (side==null) return false;
        side=preferred(w,target,nearby,side);
        hand.getNavigation().stop();
        hand.brain.arrived(cell);
        hand.getMoveControl().setWantedPosition(side.getX()+.5,side.getY(),side.getZ()+.5,.9);
        return true;
    }

    // A volunteer outside the building roster can yield one safe tile, never
    // through a sealed wall or across the edge of a pressure platform.
    private static boolean yieldToBuilder(CrewOrder w,net.minecraft.world.entity.PathfinderMob mob,
                                          BlockPos reserved,LinePlan plan) {
        var level=w.level;
        boolean suited=Response.suit(mob.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST))
                && CrewSpace.call("suit",level,mob.blockPosition(),mob,w.band.commander)
                    .getInt("Seconds")>=StationWatch.airFor(2,false);
        var candidates=new LinkedHashSet<BlockPos>();
        var here=mob.blockPosition();
        for (var d:Direction.Plane.HORIZONTAL) {
            var p=here.relative(d);
            if (!mob.isWithinRestriction(p) || !stand(level,p,reserved)
                    || plan.cells().stream().anyMatch(c->c.pos().equals(p) || c.pos().equals(p.above()))) continue;
            var offset=net.minecraft.world.phys.Vec3.atBottomCenterOf(p).subtract(mob.position());
            var box=mob.getBoundingBox().move(offset);
            if (!level.noCollision(mob,mob.getBoundingBox().expandTowards(offset))
                    || !level.isUnobstructed(mob,net.minecraft.world.phys.shapes.Shapes.create(box))
                    || !suited && (!Response.safe(level,p,mob) || !Response.safe(level,p.above(),mob))) continue;
            candidates.add(p);
        }
        var nav=mob.getNavigation();
        var path=candidates.isEmpty()?null:nav.createPath(candidates,0);
        return path!=null && path.canReach() && path.getNodeCount()<=3 && nav.moveTo(path,1);
    }

    static boolean stepAside(CrewOrder w,LinePlan plan) {
        if (!w.actor.contains(YIELD)) return false;
        var worker=w.hand;
        var reserved=BlockPos.of(w.actor.getLong(YIELD));
        if (!new AABB(reserved).intersects(worker.getBoundingBox())) {
            w.actor.remove(YIELD);
            worker.getNavigation().stop();
            worker.jobs.routeTicks=0;
            return false;
        }
        // Prefer the nearest safe free cell outside the footprint. No teleport,
        // no block change and no bypass of a map restriction or actual navigation.
        var nav=worker.getNavigation();
        if (!nav.isDone() && w.actor.getLong("MovingAside")>w.now) return true;
        var exclude=new HashSet<BlockPos>();
        for (var c:plan.cells()) exclude.add(c.pos());
        var candidates=new LinkedHashSet<BlockPos>();
        var here=landing(w.level,worker.blockPosition());
        for (int r=1;r<=3 && candidates.size()<8;r++)
            for (var d:Direction.Plane.HORIZONTAL) for (int dy=0;dy<=2;dy++) {
                var p=here.relative(d,r).above(dy==2 ? -1 : dy);
                if (!stand(w.level,p,reserved) || exclude.contains(p) || exclude.contains(p.above())) continue;
                var box=worker.getBoundingBox().move(net.minecraft.world.phys.Vec3.atBottomCenterOf(p).subtract(worker.position()));
                if (!w.level.noCollision(worker,box)) continue;
                candidates.add(p);
            }
        var path=candidates.isEmpty() ? null : nav.createPath(candidates,0);
        if (path!=null && path.canReach() && nav.moveTo(path,1)) {
            w.actor.putLong("MovingAside",w.now+16);
            w.actor.putString("Message","让出工位 "+reserved.toShortString());
        } else {
            w.actor.remove(YIELD);
            w.reach(LineOrders.BOX);
        }
        return true;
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

    static boolean clear(CrewOrder w,LinePlan.Cell target) {
        var gate=target.pos();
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
        // Spread expensive checks across ticks when a whole shift arrives
        // together. Wide open accesses above already took the cheap path.
        if (w.job.getInt("SiteSize")>4) {
            if (w.job.getLong("PassageTick")==w.now) return false;
            w.job.putLong("PassageTick",w.now);
        }
        var passage=new Passage();
        if (!route(w.level,w.hand.blockPosition(),depot,gate,passage)) {
            learnSide(w.hand,target,false);
            w.actor.putLong(EXIT,gate.asLong());
            retreat(w);
            return false;
        }
        if (LineSite.shared(w.job)) for (var key:LineSite.slots(w.job)) {
            if (key.equals(w.role)) continue;
            var mate=w.job.getCompound(key);
            if (mate.hasUUID("Worker") && w.band.hands.containsKey(mate.getUUID("Worker"))) {
                if (!(CrewOrders.resolve(w.level,w.band,mate.getUUID("Worker")) instanceof HandEntity other)) {
                    w.pause("同伴未加载，暂缓封口"); return false;
                }
                if (!route(w.level,other.blockPosition(),depot,gate,passage)) {
                    if (!mate.contains(EXIT)) mate.putLong(EXIT,gate.asLong());
                    LineSite.waitFor(w,"等 "+other.getName().getString()+" 退出通道 "+gate.toShortString());
                    return false;
                }
            }
        }
        return true;
    }
}
