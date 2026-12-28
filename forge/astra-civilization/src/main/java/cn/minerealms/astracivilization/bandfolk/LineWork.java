package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraftforge.common.util.BlockSnapshot;

/** Slots 0–5 hold the next construction runs. 6–8 remain available for restock, crafting and tools. */
final class LineWork {
    static final int MATERIAL_SLOTS = 6;
    private LineWork() {}

    private static int materialSlot(CrewOrder w, ItemStack item) {
        int result = -1;
        for (int slot=0; slot<MATERIAL_SLOTS; slot++) {
            var cargo=w.bag.getItem(slot);
            if (CrewOrder.same(cargo,item)) return slot;
            if (!cargo.isEmpty()) result=-2;
        }
        return result;
    }

    // Take just a prefix of the remaining layout. If another order depleted a stack,
    // finish the already supplied prefix before requesting more. There is no virtual stock.
    private static void loadRuns(CrewOrder w, LinePlan plan, int at, net.minecraft.world.Container inventory) {
        int slots = !w.job.contains("Depot") && (plan.cells().size()>10 || LineSite.shared(w.job)) ? MATERIAL_SLOTS : 1;
        while (at<plan.cells().size()) {
            var block=plan.cells().get(at).block();
            var item=new ItemStack(block);
            int slot=0;
            // Merge recurring barrels/machines into their earlier stack. Never
            // take a later station if we can't supply the one immediately before it.
            for (; slot<slots; slot++) {
                var held=w.bag.getItem(slot);
                if (held.isEmpty() || CrewOrder.same(held,item) && held.getCount()<held.getMaxStackSize()) break;
            }
            if (slot==slots) return;
            int run=1;
            while (run<item.getMaxStackSize() && at+run<plan.cells().size()
                    && plan.cells().get(at+run).block()==block) run++;
            int loaded=w.take(LineOrders.BOX,inventory,item,run,slot);
            if (loaded==0 && w.bag.getItem(0).isEmpty()) {
                // Only the foreman can issue a workshop request or carry slot 6.
                if (!w.role.equals("A")) {
                    w.job.putBoolean("SiteShort",true);
                    w.actor.put("Short",item.copyWithCount(run).save(new net.minecraft.nbt.CompoundTag()));
                    w.pause("等主办补料 "+item.getHoverName().getString()+" ×"+run);
                } else request(w,item,run);
                return;
            }
            w.actor.remove("Short");
            w.actor.remove("Message");
            if (loaded<run || slots==1) return;
            at+=run;
        }
    }

    static Map<BlockPos,String> obstacles(ServerLevel level,BandData.Band band,ServerPlayer issuer,LinePlan plan) {
        var result = new LinkedHashMap<BlockPos,String>();
        var footprint = new HashSet<BlockPos>();
        for (var cell:plan.cells()) {
            var pos = cell.pos();
            var issue = check(level,band,issuer,cell,footprint.contains(pos.below()));
            if (issue!=null) result.put(pos,issue+" "+pos.toShortString());
            footprint.add(pos);
        }
        return result;
    }

    private static String check(ServerLevel level,BandData.Band band,ServerPlayer player,LinePlan.Cell cell,boolean plannedBase) {
        var pos=cell.pos();
        if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)) return "超出建造边界";
        if (!level.hasChunkAt(pos)) return "工地区块未加载";
        if (!level.mayInteract(player,pos) || VillageTerritories.at(level,pos)!=null
                || !CrewSpace.mayUse(level,pos,band.commander)) return "领地或基地未授权";
        if (!level.isEmptyBlock(pos) || level.getBlockEntity(pos)!=null || !level.getFluidState(pos).isEmpty())
            return "现场有方块或液体，需玩家清理";
        if (!plannedBase && !level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),Direction.UP))
            return "需要平整地基或支撑";
        return null;
    }

    static LinePlan layout(CrewOrder w) {
        var tools = w.hand.jobs;
        var id = w.job.getUUID("Id");
        if (!id.equals(tools.buildId)) {
            try { tools.layout = LinePlan.read(w.job.getCompound("Line")); }
            catch (IllegalArgumentException e) { w.pause(e.getMessage()); return null; }
            tools.buildId = id;
        }
        return tools.layout;
    }

    private static void request(CrewOrder w, ItemStack kind, int amount) {
        if (w.job.contains("Depot") && w.bag.isEmpty()) {
            PlanetSupply.finish(w,FactoryOffice.rule(w.book,w.job),"中途缺件，重新申请 "+kind.getHoverName().getString());
            return;
        }
        if (w.book.contains("后备箱") || w.book.contains("后备箱2")) {
            w.job.put("Restock",kind.copyWithCount(Math.min(kind.getMaxStackSize(),amount))
                    .save(new net.minecraft.nbt.CompoundTag()));
            w.actor.putString("Message","去后备箱补 "+kind.getHoverName().getString()+" ×"+amount);
        } else if (!Workshop.build(w,kind,amount))
            w.pause("等待补料 "+kind.getHoverName().getString()+" ×"+amount+"，补齐自动开工");
    }

    // Slot 6 is separate from placement stock and the cutter. Only credit the
    // depot once it accepts the transfer, then re-evaluate the original bill.
    private static void restock(CrewOrder w, ServerPlayer player) {
        var wanted = ItemStack.of(w.job.getCompound("Restock"));
        var carried = w.bag.getItem(6);
        if (wanted.isEmpty()) { w.pause("补料清单无效，请核对订单"); return; }
        if (carried.isEmpty()) {
            String from = w.fetch(SupplyPlan.Need.BUILD,wanted.getItem().toString(),FieldSupply.BACKUPS,
                    LineOrders.BOX, stack -> CrewOrder.same(wanted,stack),wanted.getCount(),6,true);
            if (from!=null && from.isEmpty()) {
                if (Workshop.build(w,wanted,wanted.getCount())) return;
                w.job.remove("Restock");
                w.pause("等待补料 "+wanted.getHoverName().getString()+" ×"+wanted.getCount()+"，补齐自动开工");
            }
            return;
        }
        if (!CrewOrder.same(carried,wanted)) { w.pause("补料与清单不符，暂停核对"); return; }
        var pos = w.site(LineOrders.BOX);
        if (pos==null || !w.level.hasChunkAt(pos) || !w.level.mayInteract(player,pos)
                || HandStorage.streetBin(w.level,pos) || HandStorage.locked(w.level,pos)) {
            w.pause("建材箱未加载、被锁或未授权，保留已领材料"); return;
        }
        var dest = w.box(LineOrders.BOX);
        if (dest==null) return;
        w.put(dest,6,carried.getCount());
        if (!w.bag.getItem(6).isEmpty()) { w.pause("建材箱已满，保留剩余材料"); return; }
        w.job.remove("Restock");
        w.actor.remove("Message");
    }

    // Pipe links are made only at final inspection. Within an uninterrupted run
    // of the same cable we can skip a blocked segment without jumping ahead to
    // machines, feeders or another worker's sector, or claiming a second load.
    private static LinePlan.Cell segment(CrewOrder w,LinePlan run) {
        var first=run.cells().get(0);
        if (!LineGT.isPipe(first.block()) || materialSlot(w,new ItemStack(first.block()))<0) return first;
        for (int i=0;i<Math.min(8,run.cells().size());i++) {
            var candidate=run.cells().get(i);
            if (candidate.block()!=first.block()) break;
            var pos=candidate.pos();
            if (!w.hand.brain.routeDeferred(pos) && w.level.hasChunkAt(pos) && w.level.isEmptyBlock(pos)
                    && (new AABB(pos).intersects(w.hand.getBoundingBox())
                    || w.level.isUnobstructed(candidate.state(),pos,CollisionContext.empty()))) return candidate;
        }
        return first;
    }

    static void tick(CrewOrder w) {
        if (!w.job.getString("World").equals(w.level.dimension().location().toString())) {
            w.pause("请返回施工维度"); return;
        }
        var player=ColonyWorks.issuer(w.level,w.job.getUUID("Issuer"));
        if (player==null || player.isSpectator() || !w.job.contains("Depot") && player.level()!=w.level) {
            w.pause("等派工人返回施工维度核验权限"); return;
        }
        var tools = w.hand.jobs;
        var plan = layout(w);
        if (plan==null) return;
        boolean shared=LineSite.shared(w.job);
        boolean lead=w.role.equals("A");
        if (!w.stage().equals("施工")) {
            if (lead) LinePower.tick(w,player,plan);
            else LineSite.waitFor(w,"等主办接电");
            return;
        }
        int placed=w.job.getInt("Placed");
        if (placed<0 || placed>plan.cells().size() || !shared && !lead) {
            w.pause("施工记录异常，请核对订单"); return;
        }
        if (shared && (!w.band.hands.containsKey(w.hand.getUUID()) || !w.job.getCompound("A").hasUUID("Worker")
                || !w.band.hands.containsKey(w.job.getCompound("A").getUUID("Worker")))) {
            w.pause("主办或施工成员已离队，请核对原订单"); return;
        }
        if (lead && shared && w.job.contains("Restock")) {
            restock(w,player);
            return;
        }
        if (lead && shared && w.bag.isEmpty()) {
            var missing=LineSite.shortage(w);
            if (!missing.isEmpty()) {
                request(w,missing,missing.getCount());
                return;
            }
        }
        if (LineAccess.retreat(w) || LineAccess.stepAside(w,plan)) return;
        var run=shared ? LineSite.pending(w,plan) : plan;
        if (run==null) return;
        int index=shared ? 0 : placed;
        if (placed==plan.cells().size()) {
            if (lead) finish(w,player,plan);
            return;
        }
        var cell = shared ? segment(w,run) : run.cells().get(index);
        var pos = cell.pos();
        var issue = check(w.level,w.band,player,cell,false);
        if (issue!=null) {
            if (index==0 && w.job.contains("Depot")) {
                if (!w.bag.isEmpty()) {
                    var store=w.box(LineOrders.BOX);
                    if (store==null) return;
                    w.put(store,0,64);
                }
                PlanetSupply.finish(w,FactoryOffice.rule(w.book,w.job),"厂址变化，退料后重选 "+pos.toShortString());
            } else w.pause(issue+" "+pos.toShortString());
            return;
        }
        if (w.job.contains("Restock")) {
            restock(w,player);
            return;
        }
        var item = new ItemStack(cell.block());
        int slot = materialSlot(w,item);
        if (slot == -1) {
            var chest = LineOrders.boxPos(w.level,w.book);
            if (chest==null || !w.level.hasChunkAt(chest) || !w.level.mayInteract(player,chest)
                    || HandStorage.locked(w.level,chest) || HandStorage.streetBin(w.level,chest)) {
                w.pause("建材箱未加载、被锁或未授权"); return;
            }
            var inventory = w.box(LineOrders.BOX);
            if (inventory==null) return;
            if (placed==0 && !w.job.getBoolean("SiteReady")) {
                var missing = LineOrders.missing(w.book,LineOrders.bill(plan),inventory);
                if (!missing.isEmpty()) {
                    var row=missing.entrySet().iterator().next();
                    request(w,new ItemStack(row.getKey()),row.getValue());
                    return;
                }
                if (shared) {
                    w.job.putBoolean("SiteReady",true);
                    w.job.putLong("SiteOpened",w.now);
                }
            }
            loadRuns(w,run,index,inventory);
            return;
        }
        if (slot<0) { w.pause("携带的物资与蓝图不符，暂停核对"); return; }
        if (!pos.equals(tools.routeTarget)) { tools.routeTarget=pos; tools.routeTicks=0; }
        if (!HandStorage.inReach(w.level,w.hand,pos) || new AABB(pos).intersects(w.hand.getBoundingBox())) {
            if (w.hand.blockPosition().equals(pos) && w.hand.onGround() && LineAccess.leaveCell(w,cell)) return;
            if (++tools.routeTicks>45 || w.hand.brain.routeDeferred(pos)) {
                tools.routeTicks=0;
                w.pause("施工点无安全通路，请清障或搭脚手架 "+pos.toShortString()); return;
            }
            // A path can finish as soon as the worker enters the adjacent tile.
            // If the shoulder still clips the build cell, finish the last half step.
            var feet=w.hand.blockPosition();
            if (feet.distManhattan(pos)==1 && feet.getY()==pos.getY() && w.hand.onGround()
                    && new AABB(pos).intersects(w.hand.getBoundingBox())
                    && w.level.getBlockState(feet.below()).isFaceSturdy(w.level,feet.below(),Direction.UP)
                    && w.level.getFluidState(feet).isEmpty()) {
                var center=net.minecraft.world.phys.Vec3.atBottomCenterOf(feet);
                if (w.level.noCollision(w.hand,w.hand.getBoundingBox().move(center.subtract(w.hand.position())))) {
                    w.hand.getNavigation().stop();
                    w.hand.getMoveControl().setWantedPosition(center.x,center.y,center.z,0.8);
                    return;
                }
            }
            w.hand.brain.walkToStorage(pos,1.0);
            return;
        }
        w.hand.getNavigation().stop();
        if (!cell.state().canSurvive(w.level,pos) || !w.level.isUnobstructed(cell.state(),pos,CollisionContext.empty())) {
            if (!LineAccess.requestSpace(w,pos,plan)) {
                var blocking=w.level.getEntities(w.hand,new AABB(pos),e->e.blocksBuilding && !e.isSpectator());
                w.pause((blocking.isEmpty()?"请检查施工支撑 ":"请让"+blocking.get(0).getName().getString()+"离开工位 ")+pos.toShortString());
            }
            return;
        }
        if (!LineAccess.clear(w,cell)) return;
        if (!place(w,cell)) { w.pause("放置被拒绝，建材仍在伙计身上 "+pos.toShortString()); return; }
        w.hand.brain.arrived(pos);
        w.bag.removeItem(slot,1);
        if (shared) LineSite.commit(w,plan,cell);
        w.job.putInt("Placed",placed+1);
        if (w.job.contains("Depot")) FactoryOffice.rule(w.book,w.job).putInt("Placed",index+1);
        w.actor.remove("Message");
        tools.routeTicks=0;
        w.hand.getLookControl().setLookAt(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5);
        w.hand.swing(InteractionHand.MAIN_HAND);
        LineGT.configure(w.level,w.band.commander,cell);
        LineAccess.learnSide(w.hand,cell,true);
    }

    private static boolean place(CrewOrder w,LinePlan.Cell cell) {
        var level=w.level;
        var pos=cell.pos();
        var before=BlockSnapshot.create(level.dimension(),level,pos);
        if (!level.isEmptyBlock(pos) || !level.setBlock(pos,cell.state(),Block.UPDATE_CLIENTS)) return false;
        // Forge's placement hook can veto the change. Only undo our own provisional placement in the empty cell.
        if (ColonyWorks.denied(w,before) || !LineGT.matches(level,cell)) {
            if (level.getBlockState(pos).is(cell.block())) {
                boolean previous=level.restoringBlockSnapshots;
                level.restoringBlockSnapshots=true;
                try { before.restore(true,false); }
                finally { level.restoringBlockSnapshots=previous; }
            }
            return false;
        }
        level.updateNeighborsAt(pos,cell.block());
        return true;
    }

    private static void finish(CrewOrder w,ServerPlayer player,LinePlan plan) {
        if (!LineSite.release(w)) return;
        var positions=new HashSet<BlockPos>();
        for (var cell:plan.cells()) {
            var pos=cell.pos();
            if (!w.level.hasChunkAt(pos) || !w.level.mayInteract(player,pos) || !CrewSpace.mayUse(w.level,pos,w.band.commander)
                    || VillageTerritories.at(w.level,pos)!=null || !LineGT.matches(w.level,cell)
                    || cell.auto() && !FactoryGT.allowed(w.level,pos,w.band.commander)) {
                w.pause("复检未通过，请核对工位和授权 "+pos.toShortString()); return;
            }
            positions.add(pos);
        }
        for (var cell:plan.cells()) for (var dir:Direction.values()) {
            if (!cell.links(dir)) continue;
            if (!positions.contains(cell.pos().relative(dir)) || !LineGT.connect(w.level,cell,dir)) {
                w.pause("请检查管线连接 "+cell.pos().toShortString()+" "+dir); return;
            }
        }
        if (!LinePower.begin(w,player,plan)) w.complete();
    }
}
