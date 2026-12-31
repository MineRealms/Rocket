package cn.minerealms.astracivilization.bandfolk;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

/**
 * Demand-driven stack. The order and the final delivery count never change identity.
 * Frames contain specifications, never property. Only the lead's saved freight slots
 * hold actual goods: 0 output, 1/2 unfinished lots, 7 next input, 8 maintenance.
 */
final class ProductionChain {
    private ProductionChain() {}
    static final List<String> MILLS=List.of("机器","机器2","机器3");
    private static final List<String> LOCAL=List.of("Mill","Recipe","Batch","Yield","MinEU","Plan","AskAfter","Attempted");

    static int depth(CompoundTag job) { return job.getList("Steps",10).size(); }

    private static CompoundTag top(CompoundTag job) {
        var stack=job.getList("Steps",10);
        return stack.getCompound(stack.size()-1);
    }

    static ItemStack target(CrewOrder w) {
        return depth(w.job)==0 ? w.product : NeoCivilCompat.item(top(w.job).getCompound("Part"));
    }

    static int remaining(CrewOrder w) {
        int d=depth(w.job);
        return d==0 ? w.job.getInt("Need") : top(w.job).getInt("Batch")-w.bag.getItem(d).getCount();
    }

    static boolean direct(CrewOrder w) {
        return !w.book.contains("输入箱") && !w.book.contains("输出箱") && !w.book.contains("维护仓");
    }

    static boolean permitted(CrewOrder w,String key) {
        var mark=w.book.getCompound(key);
        return mark.contains("At") && (!mark.hasUUID("Issuer") || w.band.canManage(mark.getUUID("Issuer")))
                && w.level.dimension().location().toString().equals(mark.getString("World"));
    }

    private static void clear(CompoundTag job) {
        LOCAL.forEach(job::remove);
        for (String key:List.of("PlanAfter","Inspecting","RequestUntil","OutputChecked","Blackout","Sent","RunStart","CheckLot"))
            job.remove(key);
    }

    private static boolean cycle(CrewOrder w,ItemStack part) {
        if (CrewOrder.same(w.product,part)) return true;
        for (var entry:w.job.getList("Steps",10))
            if (CrewOrder.same(NeoCivilCompat.item(((CompoundTag)entry).getCompound("Part")),part)) return true;
        return false;
    }

    private record Path(PathfinderMob planner,double cost,String steps) {}

    /** Volunteers work backward from an actual recipe to the lot they can offer.
     * The quote is a hint. Inventory, eligibility and port acceptance are rechecked at execution. */
    private static final class Council {
        final CrewOrder w;
        final CrewBrain brain;
        final List<CrewBrain.Offer> offers;
        int budget=12;

        Council(CrewOrder w) {
            this.w=w;
            brain=new CrewBrain(w.job,w.now);
            offers=CrewBrain.offers(w);
        }

        Path quote(Ingredient input,int count,BlockPos pos,int levels,List<ItemStack> seen) {
            if (offers.isEmpty()) return null;
            Path best=null;
            for (var offer:offers) {
                var actor=offer.actor();
                if (!pos.closerToCenterThan(actor.position(),32) || offer.stock().getCount()<count
                        || !input.test(offer.stock().copyWithCount(count))) continue;
                double cost=brain.cost(actor,pos,"协产",null);
                if (Double.isFinite(cost) && (best==null || cost<best.cost()))
                    best=new Path(actor,cost,offer.stock().getHoverName().getString());
            }
            if (best!=null || levels<=0) return best;
            for (var part:input.getItems()) {
                if (part.isEmpty() || cycle(w,part) || seen.stream().anyMatch(i->CrewOrder.same(i,part))) continue;
                for (String key:MILLS) {
                    if (!permitted(w,key)) continue;
                    if (budget--<=0) return best;
                    var mark=w.book.getCompound(key);
                    var site=BlockPos.of(mark.getLong("At"));
                    if (!GridPlan.access(w,site) || !GridPlan.enabled(w.level,site)) continue;
                    var line=FactoryGT.line(w.level,site,Direction.from3DDataValue(mark.getInt("Face")),part);
                    var b=line.batch();
                    if (b==null || line.busy() || line.input()==null || line.output()==null) continue;
                    var next=new java.util.ArrayList<>(seen);
                    next.add(part);
                    int batches=(count+b.produced()-1)/b.produced();
                    Path path=quote(b.input(),batches*b.amount(),site,levels-1,next);
                    if (path==null) continue;
                    double score=path.cost()+b.ticks()*batches+Math.sqrt(site.distSqr(pos))
                            +(GridPlan.stored(w.level,site)<b.voltage()?1500:0);
                    if (best==null || score<best.cost())
                        best=new Path(path.planner(),score,path.steps()+" → "+part.getHoverName().getString());
                }
            }
            return best;
        }
    }

    // Only consulted after the lead actually checked all authorized sources.
    // No remote chest reads and no world scan. At most three configured machine sites.
    static boolean request(CrewOrder w,Ingredient input) {
        int d=depth(w.job);
        if (w.book.contains("输入箱") || w.book.contains("输出箱") || w.job.getInt("Pending")>0
                || !w.bag.getItem(0).isEmpty() || !w.bag.getItem(7).isEmpty()) return false;
        int wanted=w.job.getInt("Batch");
        var council=new Council(w);
        var site=w.site("机器");
        if (site==null) return false;
        if (w.job.getLong("AskAfter")<=w.now && council.quote(input,wanted,site,0,List.of())!=null) {
            w.job.putLong("RequestUntil",w.now+160);
            w.job.putLong("AskAfter",w.now+300);
            return true;
        }
        if (d>=2 || !direct(w) || !w.bag.getItem(d+1).isEmpty()) return false;
        int checked=0;
        ItemStack chosen=ItemStack.EMPTY;
        Path proposal=null;
        double best=Double.POSITIVE_INFINITY;
        for (var part:input.getItems()) {
            if (part.isEmpty() || !WorkshopRecipes.plain(part) || wanted>part.getMaxStackSize()
                    || !input.test(part.copyWithCount(wanted)) || cycle(w,part)) continue;
            if (++checked>8) break;
            for (String key:MILLS) {
                if (!permitted(w,key)) continue;
                var mark=w.book.getCompound(key);
                var pos=BlockPos.of(mark.getLong("At"));
                if (!GridPlan.access(w,pos)) continue;
                var line=FactoryGT.line(w.level,pos,Direction.from3DDataValue(mark.getInt("Face")),part);
                var batch=line.batch();
                boolean stock=GridPlan.stock(line,part)>0;
                if (!stock && (batch==null || line.busy() || line.input()==null || line.output()==null
                        || !GridPlan.enabled(w.level,pos))) continue;
                double effort=stock ? -1000 : GridPlan.cost(batch,(wanted+batch.produced()-1)/batch.produced())/64.0
                        +batch.ticks()+MethodTrial.benchCost(w,key,batch.id());
                if (!stock && GridPlan.stored(w.level,pos)<batch.voltage()) effort+=1500;
                Path offer=stock?null:council.quote(batch.input(),batch.amount(),pos,1-d,List.of(part));
                if (offer!=null) effort-=Math.max(0,750-offer.cost());
                if (effort<best) { chosen=part; best=effort; proposal=offer; }
            }
        }
        if (chosen.isEmpty()) return false;
        if (proposal!=null && d==0) {
            w.job.putString("Advice",proposal.planner().getName().getString()+" 建议 "+proposal.steps()
                    +" → "+chosen.getHoverName().getString()+" → "+w.product.getHoverName().getString());
        }
        var frame=new CompoundTag();
        for (var key:LOCAL) if (w.job.contains(key)) frame.put(key,w.job.get(key).copy());
        frame.put("Part",chosen.copyWithCount(1).save(NeoCivilCompat.REGISTRIES));
        var stack=w.job.getList("Steps",10);
        stack.add(frame);
        w.job.put("Steps",stack);
        w.job.putInt("MaxDepth",Math.max(d+2,w.job.getInt("MaxDepth")));
        clear(w.job);
        w.stage(wanted>1 ? "补半成品" : "看机");
        return true;
    }

    // Fill partial lots from other stores before scheduling more upstream work.
    static void topUp(CrewOrder w) {
        int d=depth(w.job);
        var part=target(w);
        int missing=remaining(w);
        if (missing<=0) { resume(w); return; }
        String found=w.fetch(SupplyPlan.Need.BATCH,"中转/"+top(w.job).getString("Recipe"),
                new String[]{"原料箱","仓库","仓库2","仓库3"},"机器",s->CrewOrder.same(part,s),missing,0,true);
        if (found!=null) w.stage(found.isEmpty()?"看机":"中转");
    }

    static void transfer(CrewOrder w) {
        int d=depth(w.job);
        var held=w.bag.getItem(0);
        var lot=w.bag.getItem(d);
        var part=target(w);
        if ((!held.isEmpty() && !CrewOrder.same(part,held)) || (!lot.isEmpty() && !CrewOrder.same(part,lot))) {
            w.pause("半成品不符，保留物资等候核对");
            return;
        }
        int n=Math.min(remaining(w),held.getCount());
        if (n>0) {
            if (lot.isEmpty()) w.bag.setItem(d,held.split(n));
            else { lot.grow(n); held.shrink(n); }
        }
        if (!held.isEmpty()) {
            var store=w.box("仓库");
            if (store==null) return;
            w.put(store,0,held.getCount());
            if (!held.isEmpty()) { w.pause("半成品余料待入库，请腾出仓库"); return; }
        }
        if (w.job.getInt("Pending")>0) w.stage("收线");
        else if (remaining(w)>0) w.stage("补半成品");
        else resume(w);
    }

    private static void resume(CrewOrder w) {
        int d=depth(w.job);
        var lot=w.bag.getItem(d);
        if (!w.bag.getItem(7).isEmpty() || !CrewOrder.same(lot,target(w)) || remaining(w)!=0) {
            w.pause("上游实物数量不符，保留本批"); return;
        }
        w.bag.setItem(7,w.bag.removeItemNoUpdate(d));
        pop(w);
        w.stage("投料");
    }

    private static void pop(CrewOrder w) {
        var stack=w.job.getList("Steps",10);
        var parent=(CompoundTag)stack.remove(stack.size()-1);
        clear(w.job);
        for (String key:LOCAL) if (parent.contains(key)) w.job.put(key,parent.get(key));
        if (stack.isEmpty()) w.job.remove("Steps");
    }

    // No borrowed inventory can be abandoned. If all child lots are still empty,
    // release a dead end and look again for a direct route or newly delivered stock.
    static void missing(CrewOrder w,String reason) {
        if (w.job.getInt("Pending")>0 || !w.bag.getItem(7).isEmpty()) { w.pause(reason); return; }
        int d;
        while ((d=depth(w.job))>0 && w.bag.getItem(d).isEmpty()) pop(w);
        w.job.putString("Avoid",w.machineKey());
        w.job.putLong("AvoidUntil",w.now+480);
        w.job.remove("PlanAfter");
        w.job.remove("Inspecting");
        w.stage(d>0 ? "补半成品" : "清点");
        w.pause(reason);
        w.hand.jobs.dispatchAfter=w.now+60;
    }

    static String report(CompoundTag job) {
        if (!job.contains("MaxDepth")) return "";
        var text=new StringBuilder("\n格雷产线 ").append(job.getInt("MaxDepth")).append(" 级，已完成上游 ")
                .append(job.getInt("Upstream")).append(" 批，改道 ").append(job.getInt("Reroutes")).append(" 次");
        var stack=job.getList("Steps",10);
        for (int i=stack.size()-1;i>=0;i--) {
            var frame=stack.getCompound(i);
            text.append("  ").append(NeoCivilCompat.item(frame.getCompound("Part")).getHoverName().getString())
                    .append("×").append(frame.getInt("Batch")).append(" →");
        }
        if (!stack.isEmpty()) text.append(" ").append(NeoCivilCompat.item(job.getCompound("Product")).getHoverName().getString());
        if (job.contains("Advice")) text.append("\n").append(job.getString("Advice"));
        return text.toString();
    }
}
