package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcRehearsal;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** Compose verified demonstrations by material flow. The preview and the order
 * planner use the same per-cycle quantities. Neither creates a stock entry. */
final class LessonPlan {
    private record Step(ObservedLine.Match match,String key,String recipe,Map<String,Integer> inputs,
                        String product,int units) {
        boolean analogy() {return !recipe.equals(match.example().getString("Recipe"));}

        CompoundTag debit(ServerLevel l) {
            var out=new CompoundTag();
            inputs.forEach((id,n)->out.putInt(material(l,id),n));
            return out;
        }
    }

    private static String material(ServerLevel l,String id) {
        return WitnessGT.material(l,new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id))));
    }

    private static Step step(ServerLevel l,Band b,HandEntity h,String key,String recipe,String output,boolean planning) {
        var match=ObservedLine.find(l,h,b,key,recipe,planning);
        if (match==null || NpcRehearsal.confidence(match.course(),key+"/"+recipe,l.getGameTime())<=0) return null;
        var example=match.example();
        Map<String,Integer> inputs=new TreeMap<>();
        int units;
        if (recipe.equals(example.getString("Recipe"))) {
            inputs.putAll(ObservedLine.debit(example));
            units=example.getInt("Amount");
            if (output==null) output=example.getString("Made");
        } else {
            var live=WitnessGT.pattern(l,b,key,recipe);
            if (live==null) return null;
            for (int i=0;i<live.inputs().size();i++) inputs.merge(live.itemIds().get(i),live.inputs().get(i).count(),Integer::sum);
            units=live.product().count();
            if (output==null) output=WitnessGT.product(l,b,key,recipe);
        }
        if (units<=0 || !WitnessGT.matches(l,b,key,recipe,inputs,output,units)) return null;
        return new Step(match,key,recipe,inputs,output,units);
    }

    // The loader has already rechecked every receipt, port, recipe and order.
    // Spend earlier outputs once, before crediting later outputs. Independent
    // courses must have the same teacher, worker and still-authorized team.
    static double continuation(ServerLevel l,Band b,HandEntity h,String key,String recipe,ListTag history,
                               CompoundTag planned,boolean includeBase) {
        if (history.isEmpty() || history.size()>SignedHistory.CAP || !h.getPersistentData().contains(ObservedLine.KEY)) return 0;
        var next=step(l,b,h,key,recipe,null,true);
        if (next==null || !planned.getCompound("Debit").equals(next.debit(l))) return 0;
        var left=new HashMap<String,Long>();
        var need=planned.getCompound("Debit");
        var tickets=new HashSet<UUID>();
        long end=0;
        for (int i=0;i<history.size();i++) {
            var prior=history.getCompound(i);
            if (!prior.hasUUID("Ticket") || !tickets.add(prior.getUUID("Ticket"))
                    || !prior.contains("Start") || prior.getLong("Start")<end
                    || prior.getLong("End")<prior.getLong("Start") || prior.getLong("End")>l.getGameTime()
                    || prior.getInt("Actual")<=0 || prior.getInt("Amount")!=prior.getInt("Actual")) return 0;
            end=prior.getLong("End");
            var debit=prior.getCompound("Debit");
            for (var part:debit.getAllKeys()) {
                int used=debit.getInt(part);
                if (used<=0) return 0;
                left.computeIfPresent(part,(id,n)->Math.max(0L,n-used));
            }
            var made=prior.getString("Made");
            if (!need.contains(made)) continue;
            var previous=step(l,b,h,prior.getString("Key"),prior.getString("Recipe"),null,false);
            if (previous==null || !previous.match.teacher().equals(next.match.teacher())
                    || previous.units!=prior.getInt("Actual") || !made.equals(material(l,previous.product))
                    || !previous.debit(l).equals(debit)) continue;
            left.merge(made,(long)previous.units,Long::sum);
        }
        int links=0;
        for (var id:need.getAllKeys()) if (left.getOrDefault(id,0L)>=need.getInt(id)) links++;
        if (links==0) return 0;
        double base=includeBase?next.match.score()*NpcRehearsal.confidence(next.match.course(),key+"/"+recipe,l.getGameTime()):0;
        return base-Math.min(6,2+links*2);
    }

    private final ServerLevel level;
    private final Band band;
    private final HandEntity hand;
    private final List<String> sites;
    private final Map<String,Integer> stock=new HashMap<>(),missing=new TreeMap<>(),used=new TreeMap<>();
    private final List<String> actions=new ArrayList<>();
    private final Map<String,Step> methods=new HashMap<>();
    private final Set<CompoundTag> courses=Collections.newSetFromMap(new IdentityHashMap<>());
    private UUID teacher;
    private int budget=128,total;

    private LessonPlan(ServerLevel level,Band band,HandEntity hand) {
        this.level=level;
        this.band=band;
        this.hand=hand;
        sites=WitnessGT.machines(band);
    }

    private Step choose(String output) {
        if (methods.containsKey(output)) return methods.get(output);
        Step best=null;
        for (var key:sites) {
            var machine=WitnessGT.machine(level,band,key);
            if (machine==null || !WitnessGT.idle(level,band,key,machine)) continue;
            for (var recipe:WitnessGT.producing(level,band,key,output)) {
                if (--budget<0) return null;
                var option=step(level,band,hand,key,recipe,output,true);
                if (option==null || teacher!=null && !teacher.equals(option.match.teacher())) continue;
                if (best==null || option.match.score()<best.match.score()) best=option;
            }
        }
        methods.put(output,best);
        return best;
    }

    // Reserve actual intermediates before expanding a shortfall, round each
    // conversion up independently and reuse its surplus across sibling branches.
    private boolean expand(String item,int amount,Set<String> path) {
        if (path.contains(item) || path.size()>=12) return false;
        if (!path.isEmpty()) {
            int take=Math.min(stock.getOrDefault(item,0),amount);
            if (take>0) {
                stock.merge(item,-take,Integer::sum);
                used.merge(item,take,Integer::sum);
                amount-=take;
            }
            if (amount==0) return true;
        }
        var option=choose(item);
        if (budget<0) return false;
        if (option==null) {
            if (path.isEmpty()) return false;
            missing.merge(item,amount,Integer::sum);
            return true;
        }
        teacher=option.match.teacher();
        courses.add(option.match.course());
        int runs=(amount-1)/option.units+1;
        if (runs>4096-total) return false;
        total+=runs;
        path.add(item);
        for (var ingredient:option.inputs.entrySet()) {
            long count=(long)ingredient.getValue()*runs;
            if (count>1_000_000 || !expand(ingredient.getKey(),(int)count,path)) return false;
        }
        path.remove(item);
        int extra=runs*option.units-amount;
        if (extra>0) stock.merge(item,extra,Integer::sum);
        actions.add((option.analogy()?"类推 ":"")+(option.match.source().equals(option.key)?"":"换机 ")
                +option.key+" "+runs+" 批 "+item+" ×"+(runs*option.units)+(extra>0?"，余 "+extra:""));
        return true;
    }

    static String preview(ServerPlayer p,Band b,HandEntity h,String[] args) {
        int quantity=1;
        try {if (args.length==3) quantity=Integer.parseInt(args[2]);}
        catch (NumberFormatException ex) {quantity=0;}
        if (args.length>3 || quantity<1 || quantity>4096 || !WitnessGT.plain(p.getMainHandItem()))
            return "手持目标样品，教学 推演 [1 至 4096 件]";
        var l=p.serverLevel();
        if (!b.canManage(p.getUUID()) || !b.commander.equals(h.commander()) || !b.hands.containsKey(h.getUUID())
                || !h.isAlive() || p.isSpectator() || !p.isAlive() || !h.getPersistentData().contains(ObservedLine.KEY))
            return "需要指挥权、在场主办及已确认的实操示范";
        var warehouse=WitnessGT.warehouse(l,b);
        if (warehouse==null || !WitnessGT.authorized(l,b,"交付箱")
                || !l.mayInteract(p,BlockPos.of(b.workOrder.getCompound("仓库").getLong("At")))) return "请核对仓库和交付箱授权";
        var plan=new LessonPlan(l,b,h);
        for (int i=0;i<warehouse.getContainerSize();i++) {
            var item=warehouse.getItem(i);
            if (WitnessGT.plain(item)) plan.stock.merge(BuiltInRegistries.ITEM.getKey(item.getItem()).toString(),item.getCount(),Integer::sum);
        }
        plan.stock.replaceAll((id,n)->Math.max(0,n-WitnessGT.reserve(l,b,new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id))))));
        var goal=BuiltInRegistries.ITEM.getKey(p.getMainHandItem().getItem()).toString();
        if (!plan.expand(goal,quantity,new HashSet<>())) return "无法推演，请核对实操记录、配方、机器授权、电路、空闲状态和电量，或减少数量";
        return "推演 "+goal+" ×"+quantity+"，依据 "+plan.courses.size()+" 次示范，合计 "+plan.total+" 批。"
                +(plan.used.isEmpty()?"":"可用 "+plan.used+"。")
                +(plan.missing.isEmpty()?"":"待补或另行加工 "+plan.missing+"。")
                +String.join(" → ",plan.actions)+"。每批等实际出料再接下一步，本次不派工";
    }
}
