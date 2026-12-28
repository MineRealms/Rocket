package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcLifeMap;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import static cn.minerealms.astracivilization.bandfolk.CrewOrders.*;
import static cn.minerealms.astracivilization.bandfolk.FactoryLine.*;

/** Search only the authorised machines and the items actually seen on this
 * round. Commit one executable leaf and re-count after every delivery. */
final class FactoryPlan {
    private record Source(String key,ItemStack kind,int free) {}
    private record Plan(CompoundTag lot,double cost,String steps) {}
    private final List<Source> stock=new ArrayList<>();
    private final Set<String> faults=new LinkedHashSet<>();
    private final FactoryLine w;
    private static final Map<net.minecraft.server.MinecraftServer,FactoryOutlook.Window> WINDOWS=new WeakHashMap<>();
    private int probes=192;
    private FactoryPlan(FactoryLine w,ListTag seen) {
        this.w=w;
        for (var raw:seen) {
            var row=(CompoundTag)raw;
            if (row.getInt("Free")>0) stock.add(new Source(row.getString("From"),stack(w.l,row,"Item"),row.getInt("Free")));
        }
    }

    static void choose(FactoryLine w,ListTag seen) {
        var server=w.l.getServer();
        if (!WINDOWS.computeIfAbsent(server,k->new FactoryOutlook.Window()).admit(server.getTickCount(),System.nanoTime())) {
            w.job.putLong("NextAction",w.l.getGameTime()+1+Math.floorMod(w.actor.getUUID().hashCode(),8));
            return;
        }
        var planner=new FactoryPlan(w,seen);
        var choice=planner.find(w.goal,w.job.getInt("Target")-w.job.getInt("Count"),new HashSet<>());
        w.job.remove("Seen");
        if (choice==null) {
            w.stage("清点");
            String reasons=String.join("；",planner.faults);
            w.why((reasons.isEmpty()?"缺少可核实配方、上游原料或已授权机器":reasons)
                    +(planner.probes<=0?"，已达本轮搜索上限":""));
            w.job.putLong("Retry",w.l.getGameTime()+60);
            return;
        }
        w.job.put("Lot",choice.lot);
        w.job.putString("Plan",choice.steps+" "+choice.lot.getString("Forecast"));
        w.stage("备料");
    }

    private void fault(String text) { if (faults.size()<5) faults.add(text); }

    private Plan find(ItemStack target,int amount,Set<Item> path) {
        if (path.size()>=8 || !path.add(target.getItem())) return null;
        Plan best=null;
        for (String key:MACHINES) {
            if (probes--<=0) break;
            var pos=site(w.l,w.team,key);
            if (pos==null || !pos.closerToCenterThan(w.actor.position(),48)) continue;
            var m=FactoryGT.machine(w.l,pos,w.team.commander);
            if (m==null) continue;
            var f=face(w.team,key);
            var reasons=new LinkedHashSet<String>();
            var options=FactoryGT.formulas(w.l,m,target,reasons);
            if (options.isEmpty() && !reasons.isEmpty()) {
                if (!m.getRecipeLogic().isWorkingEnabled()) reasons.add("已停机");
                if (m.energyContainer.getEnergyStored()==0) reasons.add("无电");
                fault(key+" "+pos.toShortString()+" "+String.join("、",reasons));
            }
            for (var recipe:options) {
                if (--probes<0) break;
                String obstacle=FactoryGT.check(w.l,m,f,recipe);
                if (!obstacle.isBlank()) {fault(key+" "+pos.toShortString()+" "+obstacle);continue;}
                var input=FactoryGT.input(w.l,m,f);
                var rows=new ListTag();
                var free=stock.stream().mapToInt(Source::free).toArray();
                boolean possible=true;
                Plan upstream=null;
                double extra=0;
                for (var ingredient:recipe.inputs()) {
                    int missing=ingredient.count();
                    for (int i=0;i<stock.size() && missing>0;i++) {
                        var src=stock.get(i);
                        if (free[i]<=0 || !ingredient.ingredient().test(src.kind)) continue;
                        int n=Math.min(Math.min(free[i],missing),src.kind.getMaxStackSize());
                        var item=src.kind.copyWithCount(n);
                        if (!ItemHandlerHelper.insertItemStacked(input,item.copy(),true).isEmpty()) {
                            fault(key+" 存在原料但输入面或过滤器拒收");
                            continue;
                        }
                        var row=row(w.l,src.key,item);
                        row.putInt("Qty",n);
                        rows.add(row);
                        free[i]-=n;
                        missing-=n;
                    }
                    if (missing>0) {
                        Plan first=null;
                        var variants=ingredient.getItems();
                        for (int i=0;i<Math.min(8,variants.length) && probes>0;i++) {
                            var part=find(variants[i],missing,path);
                            if (part!=null && (first==null || part.cost<first.cost)) first=part;
                        }
                        if (first==null) {
                            if (variants.length>0) fault(key+" 缺 "+variants[0].getHoverName().getString()+" ×"+missing);
                            possible=false;
                            break;
                        }
                        if (upstream==null || upstream.cost<first.cost) upstream=first;
                        extra+=first.cost;
                    }
                }
                if (!possible || rows.size()>7) continue;
                if (upstream==null && !fits(w,input,rows)) {
                    fault(key+" 混合原料竞争同一输入槽，改选工位");
                    continue;
                }
                var estimate=FactoryOutlook.estimate(rows,amount,recipe.product().getCount(),recipe.voltage(),
                        recipe.ticks(),m.energyContainer.getEnergyStored());
                double learned=FieldTeaching.score(w.actor,w.team,key,recipe);
                double cost=extra+estimate.effort()+Math.max(1,recipe.ticks()*estimate.runs()+Math.min(60,Math.max(-60,learned)))
                        +Math.sqrt(pos.distToCenterSqr(w.actor.position()))+NpcLifeMap.cost(w.actor,"格雷/"+key);
                if (best!=null && best.cost<=cost) continue;
                String name=key+" "+recipe.id();
                if (upstream!=null) best=new Plan(upstream.lot,cost,upstream.steps+" → "+name);
                else if (!rows.isEmpty()) {
                    var lot=new CompoundTag();
                    lot.putString("Key",key);
                    lot.putLong("At",pos.asLong());
                    lot.putString("Recipe",recipe.id());
                    lot.putLong("EU",recipe.voltage());
                    lot.put("Output",recipe.product().save(w.l.registryAccess()));
                    lot.put("Rows",rows);
                    FactoryOutlook.plan(lot,estimate);
                    best=new Plan(lot,cost,name);
                }
            }
        }
        path.remove(target.getItem());
        return best;
    }

    static void process(FactoryLine w) {
        var lot=w.job.getCompound("Lot");
        var key=lot.getString("Key");
        var at=w.approach(key);
        if (at==null) return;
        var m=FactoryGT.machine(w.l,at,w.team.commander);
        if (m==null || at.asLong()!=lot.getLong("At")) {w.why("机器权限或位置改变，保留原单");return;}
        var goal=stack(w.l,lot,"Output");
        if (goal.isEmpty()) {w.why("产品规格无法核实");return;}
        if (w.job.hasUUID("Ticket")) {collect(w,lot,m,goal);return;}
        var recipe=FactoryGT.formulas(w.l,m,goal,null).stream().filter(f->f.id().equals(lot.getString("Recipe"))
                && f.product().getCount()==goal.getCount()).findFirst().orElse(null);
        var side=face(w.team,key);
        String why=recipe==null?"电路、配方或电压已变":FactoryGT.check(w.l,m,side,recipe);
        var input=FactoryGT.input(w.l,m,side);
        if (!why.isBlank() || !matches(w,lot,recipe)) {
            w.stage("退库");
            w.why(why.isBlank()?"货物与批次不符，重新清点":why+"，原料退库改选");
            return;
        }
        var rows=w.cargo();
        if (!fits(w,input,rows)) {
            w.stage("退库");
            w.why("工位过滤或容量已变，重新选择");
            return;
        }
        var receipt=new CompoundTag();
        var ticket=UUID.randomUUID();
        receipt.putUUID("Ticket",ticket);
        receipt.putUUID("Id",w.job.getUUID("Id"));
        receipt.putString("Recipe",recipe.id());
        receipt.put("Output",goal.save(w.l.registryAccess()));
        FactoryGT.mark(w.l,at,receipt);
        w.job.putUUID("Ticket",ticket);
        lot.putLong("Start",w.l.getGameTime());
        w.stage("验收");
        while (!rows.isEmpty()) {
            var row=rows.getCompound(0);
            var item=stack(w.l,row,"Item");
            int before=item.getCount();
            var left=ItemHandlerHelper.insertItemStacked(input,item,false);
            FactoryOutlook.debit(lot,before-left.getCount());
            if (!left.isEmpty()) {
                row.put("Item",left.save(w.l.registryAccess()));
                w.pack(rows);
                receipt.putBoolean("Mismatch",true);
                FactoryGT.mark(w.l,at,receipt);
                w.why("仓口只接收了部分原料，保留余货和凭据，禁止二次投料");
                return;
            }
            rows.remove(0);
        }
        w.pack(rows);
    }

    // Simulate the aggregate load on this face. Individual insertions can
    // otherwise all claim the same first empty filtered slot. Never write a probe.
    static boolean fits(FactoryLine w,net.neoforged.neoforge.items.IItemHandler input,ListTag rows) {
        if (input==null || input.getSlots()<=0 || input.getSlots()>256 || rows.isEmpty()) return false;
        var reserved=new ItemStack[input.getSlots()];
        for (var raw:rows) {
            var item=stack(w.l,(CompoundTag)raw,"Item");
            if (item.isEmpty()) return false;
            int left=item.getCount();
            for (int pass=0;pass<2 && left>0;pass++) {
                for (int i=0;i<reserved.length && left>0;i++) {
                    var existing=reserved[i];
                    if ((existing==null)!=(pass==1) || existing!=null && !same(existing,item)) continue;
                    // FactoryGT.check already requires empty machine inputs.
                    if (!input.getStackInSlot(i).isEmpty()) continue;
                    int used=existing==null?0:existing.getCount();
                    int limit=Math.min(input.getSlotLimit(i),item.getMaxStackSize());
                    int offered=Math.min(limit,used+left);
                    if (offered<=used) continue;
                    int accepted=offered-input.insertItem(i,item.copyWithCount(offered),true).getCount();
                    if (accepted<=used || accepted>offered) continue;
                    reserved[i]=item.copyWithCount(accepted);
                    left-=accepted-used;
                }
            }
            if (left!=0) return false;
        }
        return true;
    }

    private static boolean matches(FactoryLine w,CompoundTag lot,FactoryGT.Formula recipe) {
        var planned=lot.getList("Rows",10);
        var held=w.cargo();
        if (recipe==null || planned.size()!=held.size() || planned.isEmpty()) return false;
        int index=0;
        for (var in:recipe.inputs()) {
            int left=in.count();
            while (left>0 && index<held.size()) {
                var row=planned.getCompound(index);
                var stack=stack(w.l,held.getCompound(index),"Item");
                if (!same(stack,stack(w.l,row,"Item")) || stack.getCount()!=row.getInt("Qty")
                        || !in.ingredient().test(stack) || !row.getString("From").equals(held.getCompound(index).getString("From"))
                        || site(w.l,w.team,row.getString("From"))==null) return false;
                left-=stack.getCount();
                index++;
            }
            if (left!=0) return false;
        }
        return index==held.size();
    }

    private static void collect(FactoryLine w,CompoundTag lot,SimpleTieredMachine m,ItemStack output) {
        var tag=FactoryGT.receipt(w.l,m.getPos());
        if (!tag.hasUUID("Ticket") || !tag.getUUID("Ticket").equals(w.job.getUUID("Ticket"))
                || !tag.hasUUID("Id") || !tag.getUUID("Id").equals(w.job.getUUID("Id"))
                || tag.getBoolean("Mismatch") || !tag.getString("Recipe").equals(lot.getString("Recipe"))) {
            if (tag.getBoolean("DifferentRecipe") && tag.hasUUID("Ticket")
                    && tag.getUUID("Ticket").equals(w.job.getUUID("Ticket")) && !lot.getBoolean("Reported")
                    && !lot.getBoolean("Relieved")) {
                FieldTeaching.result(w.actor,w.team,lot.getString("Key"),lot.getString("Recipe"),ItemStack.EMPTY,false);
                lot.putBoolean("Reported",true);
            }
            w.why("本机批次或实际配方不符，禁止重复投料");
            return;
        }
        var logic=m.getRecipeLogic();
        FactoryOutlook.observe(lot,m.energyContainer.getEnergyStored(),logic.getProgress(),logic.isWorkingEnabled(),
                logic.isWorking(),w.l.getGameTime());
        if (!tag.getBoolean("Done") || !FactoryGT.idle(m)) {
            w.why("原料已投，等候实际完工。"+lot.getString("Flow"));
            return;
        }
        var expected=stack(w.l,tag,"Output");
        if (!same(expected,output) || expected.getCount()!=output.getCount() || !FactoryGT.exact(m,expected)) {
            lot.putBoolean("OutputChanged",true);
            w.why("完工后输入或输出发生变化，暂停签收，请核实机器槽位和自动输出");
            return;
        }
        var port=FactoryGT.port(w.l,m.getPos(),m.getOutputFacingItems());
        if (port!=null) for (int slot=0;slot<port.getSlots();slot++) {
            var preview=port.extractItem(slot,output.getCount(),true);
            if (!same(preview,output) || preview.getCount()!=output.getCount()) continue;
            var actual=port.extractItem(slot,output.getCount(),false);
            if (actual.isEmpty()) break;
            var bag=new ListTag();
            bag.add(row(w.l,"仓库",actual));
            w.pack(bag);
            if (!same(actual,output) || actual.getCount()!=output.getCount()) {
                tag.putBoolean("Mismatch",true);
                FactoryGT.mark(w.l,m.getPos(),tag);
                w.why("实际取出数量或规格不同，已保留实物等待核实");
                return;
            }
            FactoryGT.mark(w.l,m.getPos(),new CompoundTag());
            w.job.remove("Ticket");
            w.job.putInt("Cycles",w.job.getInt("Cycles")+1);
            FactoryOutlook.close(w.job,lot,actual.getCount());
            w.stage(same(w.goal,actual)?"交货":"归库");
            var key=lot.getString("Key");
            if (!lot.getBoolean("Relieved") && !lot.getBoolean("OutputChanged") && !w.job.getBoolean("Cancel")) {
                NpcLifeMap.learn(w.actor,"格雷/"+key,true,(int)Math.max(1,Math.min(24000,w.l.getGameTime()-lot.getLong("Start"))));
                FieldTeaching.result(w.actor,w.team,key,lot.getString("Recipe"),actual.copy(),true);
            }
            return;
        }
        w.why("本批已完成，输出面没有足量成品，请核对抽取面与外部运输");
    }
}
