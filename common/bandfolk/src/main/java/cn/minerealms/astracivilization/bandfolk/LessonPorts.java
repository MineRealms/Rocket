package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.feature.IVoidable;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Rotation;

/** Direct observations of isolated GT cells. Solids travel through the
 * normal inventory graph. Liquids belong to the station and are measured
 * separately at each GT completion, never converted to an inventory credit. */
final class LessonPorts {
    private static final String PREFIX="Ports/";
    private final IndustryPort port;
    final MetaMachine controller,input,output;
    final String key;
    private final String layout;
    private List<Tank> initial,priorOutput,remaining,afterFinish;
    private Map<String,Integer> products=Map.of();

    private LessonPorts(IndustryPort port) {
        this.port=port;
        key=port.key;
        controller=(MetaMachine)port.machine;
        input=MetaMachine.getMachine(port.level,port.inputs.keySet().iterator().next());
        output=MetaMachine.getMachine(port.level,port.outputs.keySet().iterator().next());
        layout=layout(port);
        initial=tanks(port,true);
        priorOutput=tanks(port,false);
    }

    static boolean handles(Object holder) {
        return holder instanceof ItemBusPartMachine
                || holder instanceof SimpleTieredMachine mill && !mill.importFluids.isEmpty();
    }

    private static IndustryPort resolve(CrewOrder w,String key) {
        return isolated(IndustryPort.open(w,key));
    }

    private static IndustryPort isolated(IndustryPort p) {
        if (p==null || !p.error.isEmpty() || !p.peers.isEmpty() || p.inputs.size()!=1 || p.outputs.size()!=1
                || p.machine.getVoidingMode()!=IVoidable.VoidingMode.VOID_NONE
                || p.machine instanceof SimpleTieredMachine mill && (mill.isAutoOutputItems() || mill.isAutoOutputFluids()))
            return null;
        return p;
    }

    static LessonPorts begin(CrewOrder w,Object holder) {
        LessonPorts result=null;
        for (String key:WitnessGT.machines(w.band)) {
            var p=resolve(w,key);
            if (p==null || !p.inputs.containsKey(((MetaMachine)holder).getPos())) continue;
            if (result!=null || !p.blocked().isEmpty() || p.energy<=0 || !CycleReceipt.read(p).isEmpty()) return null;
            result=new LessonPorts(p);
            if (result.input!=holder || !result.usable()) return null;
        }
        return result;
    }

    private boolean usable() {
        return input!=null && output!=null && !layout.isEmpty()
                && items(true).isEmpty() && items(false).isEmpty() && initial!=null && priorOutput!=null;
    }

    private static String layout(IndustryPort p) {
        if (p==null) return "";
        var spec=new StringBuilder(PREFIX).append(p.fingerprint()).append('/').append(p.machine.getRecipeType())
                .append('/').append(p.voltage);
        for (long site:p.locks) {
            var at=BlockPos.of(site);
            var part=MetaMachine.getMachine(p.level,at);
            if (part==null) return "";
            spec.append('/').append(p.level.getBlockState(at).getBlock()).append('/').append(part.getFrontFacing());
        }
        if (p.machine instanceof SimpleTieredMachine mill)
            spec.append('/').append(mill.getOutputFacingItems()).append('/').append(mill.getOutputFacingFluids());
        return spec.length()>2048?"":spec.toString();
    }

    static boolean recorded(CompoundTag plan,String key) {
        return plan.getCompound("Settings").getString(key).startsWith(PREFIX);
    }

    String setup() { return layout; }

    static String destination(CrewOrder w,String key,ServerPlayer teacher) {
        var p=resolve(w,key);
        if (p==null) return "";
        for (long site:p.locks) if (!w.level.mayInteract(teacher,BlockPos.of(site))) return "";
        return layout(p);
    }

    // Absolute coordinates still protect each installation. For transfer,
    // rotate the entire cell once and compare the roles, offsets and inlet
    // faces of all attached buses and hatches in that same frame.
    private static boolean equivalent(IndustryPort a,CompoundTag from,IndustryPort b,CompoundTag to) {
        if (a==null || b==null || a.machine.getRecipeType()!=b.machine.getRecipeType()
                || !WitnessGT.sameCircuit(a.circuit,b.circuit)
                || !from.contains("Face") || !to.contains("Face") || from.getInt("Face")<0 || from.getInt("Face")>5
                || to.getInt("Face")<0 || to.getInt("Face")>5) return false;
        if (a.machine instanceof SimpleTieredMachine first) {
            if (!(b.machine instanceof SimpleTieredMachine next)) return false;
            String spec=MethodTrial.arrangement(first,from.getInt("Face"),false);
            return !spec.isEmpty() && spec.equals(MethodTrial.arrangement(next,to.getInt("Face"),false));
        }
        if (a.level.getBlockState(a.at).getBlock()!=b.level.getBlockState(b.at).getBlock()
                || a.locks.size()!=b.locks.size()) return false;
        var front=((MetaMachine)a.machine).getFrontFacing();
        var facing=((MetaMachine)b.machine).getFrontFacing();
        if (front==null || facing==null || front.getAxis().isVertical()) return false;
        for (var turn:Rotation.values()) if (turn.rotate(front)==facing) {
            if (turn.rotate(Direction.from3DDataValue(from.getInt("Face")))!=Direction.from3DDataValue(to.getInt("Face"))) return false;
            for (long pos:a.locks) {
                var old=BlockPos.of(pos);
                var local=b.at.offset(old.subtract(a.at).rotate(turn));
                if (!b.locks.contains(local.asLong()) || a.inputs.containsKey(old)!=b.inputs.containsKey(local)
                        || a.outputs.containsKey(old)!=b.outputs.containsKey(local) || a.sources.containsKey(old)!=b.sources.containsKey(local)
                        || a.drains.containsKey(old)!=b.drains.containsKey(local)
                        || a.level.getBlockState(old).getBlock()!=b.level.getBlockState(local).getBlock()) return false;
                var x=MetaMachine.getMachine(a.level,old);
                var y=MetaMachine.getMachine(b.level,local);
                if (x==null || y==null || x.getFrontFacing()==null || turn.rotate(x.getFrontFacing())!=y.getFrontFacing()) return false;
            }
            return true;
        }
        return false;
    }

    static boolean origin(CrewOrder old,CrewOrder here,String key,CompoundTag mark,String setting,CompoundTag course) {
        var source=isolated(IndustryPort.original(old,key,mark));
        if (!setting.startsWith(PREFIX) || !setting.equals(layout(source))
                || !equivalent(source,mark,resolve(here,key),here.book.getCompound(key))) return false;
        if (!course.contains(LessonVariant.KEY)) return true;
        var tested=new HashSet<String>();
        for (var raw:course.getList("Operations",10)) {
            var step=(CompoundTag)raw;
            if (!key.equals(step.getString("Key")) || !tested.add(step.getString("Recipe")+"/"+step.getCompound("Debit")
                    +"/"+step.getString("Made")+"/"+step.getInt("Amount"))) continue;
            if (!matches(source,step,observed(course,step))) return false;
        }
        return !tested.isEmpty();
    }

    static boolean transferable(CrewOrder w,String key,String dest) {
        var from=w.book.getCompound(key);
        var to=w.book.getCompound(dest);
        return from.getLong("At")!=to.getLong("At") && to.hasUUID("Issuer")
                && WitnessGT.authorized(w.level,w.band,dest)
                && WitnessGT.habitable(w.level,w.band,BlockPos.of(to.getLong("At")))
                && equivalent(resolve(w,key),from,resolve(w,dest),to);
    }
    static boolean same(net.minecraft.server.level.ServerLevel l,BandData.Band band,HandEntity worker,String key,String setting) {
        return setting.startsWith(PREFIX)?worker!=null && setting.equals(layout(resolve(new CrewOrder(l,worker,band),key)))
                :setting.equals(WitnessGT.setup(l,band,key));
    }

    boolean live(CrewOrder w,ServerPlayer player) {
        var current=resolve(w,key);
        if (current==null || current.machine!=controller || !layout.equals(layout(current))
                || !CycleReceipt.read(current).isEmpty() || input!=MetaMachine.getMachine(w.level,input.getPos())
                || output!=MetaMachine.getMachine(w.level,output.getPos())) return false;
        for (var site:current.locks) if (!w.level.mayInteract(player,BlockPos.of(site))) return false;
        return true;
    }

    private static String id(ItemStack item) {
        return WitnessGT.plain(item)?BuiltInRegistries.ITEM.getKey(item.getItem()).toString():"";
    }

    Map<String,Integer> items(boolean in) {
        var slots=controller instanceof SimpleTieredMachine mill?(in?mill.importItems:mill.exportItems)
                :((ItemBusPartMachine)(in?input:output)).getInventory();
        var totals=new TreeMap<String,Integer>();
        for (int i=0;i<slots.getSlots();i++) {
            var stack=slots.getStackInSlot(i);
            if (!stack.isEmpty()) totals.merge(id(stack),stack.getCount(),Integer::sum);
        }
        return totals;
    }

    private record Tank(String medium,int amount,int capacity) {}

    private static List<Tank> tanks(IndustryPort port,boolean input) {
        var list=new ArrayList<Tank>();
        for (var handler:port.tanks(input)) for (int i=0;i<handler.getTanks();i++) {
            var held=handler.getFluidInTank(i);
            String name=SignedProcess.liquid(held);
            if (list.size()>=16 || !held.isEmpty() && name.isEmpty()) return null;
            list.add(new Tank(name,held.getAmount(),handler.getTankCapacity(i)));
        }
        return list;
    }

    // Reject mixed, refilled or unaccounted tanks. All changes must be
    // monotone, including zero-amount inputs and existing fluid byproducts.
    private static boolean difference(List<Tank> before,List<Tank> after,CompoundTag expected,boolean out) {
        if (before==null || after==null || before.size()!=after.size()) return false;
        var measured=new CompoundTag();
        for (int i=0;i<before.size();i++) {
            var a=before.get(i);
            var b=after.get(i);
            if (a.equals(b)) continue;
            if (a.capacity!=b.capacity || a.amount>0 && b.amount>0 && !a.medium.equals(b.medium)) return false;
            String key=out?b.medium:a.medium;
            int delta=out?b.amount-a.amount:a.amount-b.amount;
            if (delta<1 || key.isEmpty() || measured.getInt(key)>Integer.MAX_VALUE-delta) return false;
            measured.putInt(key,measured.getInt(key)+delta);
        }
        return measured.equals(expected);
    }

    private static CompoundTag method(IndustryPort p,String recipe,Map<String,Integer> spent,Map<String,Integer> made) {
        try {
            var live=WetDesignGT.byId(p.level,recipe);
            if (live.getType()!=p.machine.getRecipeType() || live.getInputEUt().voltage()>p.voltage
                    || live.duration<1 || live.getInputEUt().voltage()<=0) return null;
            var sheet=WetDesignGT.describe(live);
            if (sheet.products().size()!=1 || sheet.solids().isEmpty()
                    || p.machine instanceof SimpleTieredMachine && sheet.feeds().isEmpty()
                    || !sheet.feeds().isEmpty() && p.sources.isEmpty() || !sheet.drains().isEmpty() && p.drains.isEmpty()) return null;
            for (var terms:live.outputs.values()) for (var part:terms)
                if (part.chance<=0 || part.chance!=part.maxChance) return null;
            var product=sheet.products().get(0);
            if (id(product).isEmpty() || !made.equals(Map.of(id(product),product.getCount()))) return null;
            var parts=new ArrayList<LessonRecipe.Part>();
            for (var entry:live.getInputContents(ItemRecipeCapability.CAP)) {
                var part=WitnessGT.part(entry.content);
                if (part==null) return null;
                if (entry.chance==0) {
                    if (p.circuit.isEmpty() || !part.ingredient().test(p.circuit)) return null;
                } else parts.add(part);
            }
            if (!LessonRecipe.fit(parts,0,new TreeMap<>(spent),new int[]{128})) return null;
            var method=new CompoundTag();
            var definition=MethodTrial.recipeKey(sheet);
            if (definition.isEmpty()) return null;
            method.putString("Definition",definition);
            var labels=new CompoundTag();
            for (boolean out:new boolean[]{false,true}) {
                var fluid=new CompoundTag();
                for (var part:out?sheet.drains():sheet.feeds()) {
                    String name=SignedProcess.liquid(part);
                    if (name.isEmpty() || part.getAmount()<=0 || fluid.contains(name)) return null;
                    fluid.putInt(name,part.getAmount());
                    labels.putString(name,BuiltInRegistries.FLUID.getKey(part.getFluid()).toString());
                }
                method.put(out?"Recovered":"Consumed",fluid);
            }
            method.put("Labels",labels);
            return method;
        } catch (IllegalArgumentException invalid) { return null; }
    }

    // GT may already have drawn the next batch when onRecipeFinish returns.
    // Charge that draw only at the next HEAD. Between the two observations
    // a tank may only decrease, even if the net debit would still look right.
    private static boolean depleted(List<Tank> before,List<Tank> after) {
        if (after==null || before.size()!=after.size()) return false;
        for (int i=0;i<before.size();i++) {
            var a=before.get(i);
            var b=after.get(i);
            if (a.capacity!=b.capacity || a.amount<b.amount || b.amount>0 && !a.medium.equals(b.medium)) return false;
        }
        return true;
    }

    boolean before() {
        remaining=tanks(port,true);
        return depleted(afterFinish==null?initial:afterFinish,remaining) && products.equals(items(false))
                && priorOutput.equals(tanks(port,false));
    }

    record Cycle(String item,int count,CompoundTag method) {}

    Cycle finish(String recipe,Map<String,Integer> spent) {
        var held=items(false);
        var added=new TreeMap<>(held);
        products.forEach((id,n)->added.merge(id,-n,Integer::sum));
        added.values().removeIf(n->n==0);
        var method=method(port,recipe,spent,added);
        var produced=tanks(port,false);
        afterFinish=tanks(port,true);
        if (method==null || remaining==null || !depleted(remaining,afterFinish)
                || !difference(initial,remaining,method.getCompound("Consumed"),false)
                || !difference(priorOutput,produced,method.getCompound("Recovered"),true)) return null;
        products=held;
        initial=remaining;
        priorOutput=produced;
        var product=added.entrySet().iterator().next();
        return new Cycle(product.getKey(),product.getValue(),method);
    }

    private boolean atBoundary() {
        return !port.busy() && (afterFinish==null || initial.equals(afterFinish))
                && priorOutput.equals(tanks(port,false)) && initial.equals(tanks(port,true));
    }

    // A shortage may leave the last, unstarted feed in the machine.
    // Only let the teacher retrieve it if it is still in their custody.
    boolean canReclaim(Map<String,Integer> missing) {
        var atMachine=items(true);
        if (atMachine.isEmpty() || !products.equals(items(false)) || !atBoundary()) return false;
        products.forEach((id,n)->atMachine.merge(id,n,Integer::sum));
        return missing.equals(atMachine);
    }

    boolean settled() {return atBoundary() && items(true).isEmpty();}

    boolean complete() {return settled() && items(false).isEmpty();}

    boolean awaitingPickup() {return !products.isEmpty() && settled() && products.equals(items(false));}

    private static CompoundTag observed(CompoundTag course,CompoundTag step) {
        return course.getCompound("Preparation").getCompound(step.getString("Key")).getCompound("Methods")
                .getCompound(step.getString("Recipe"));
    }

    static CompoundTag evidence(CompoundTag course,CompoundTag step) {
        return course.contains(LessonVariant.KEY)?step.getCompound("Cell"):observed(course,step);
    }

    // A changed material still needs the same measured media in the same
    // direction and proportion. The target recipe carries its own definition,
    // not a copy of a successful receipt from another material.
    static boolean sameMedia(CompoundTag course,CompoundTag original,CompoundTag next) {
        if (!recorded(course,original.getString("Key"))) return !next.contains("Cell");
        var prior=observed(course,original);
        var method=next.getCompound("Cell");
        if (prior.getString("Definition").isEmpty() || method.getString("Definition").isEmpty()
                || !prior.getCompound("Labels").equals(method.getCompound("Labels"))) return false;
        for (var key:List.of("Consumed","Recovered")) {
            var a=prior.getCompound(key);
            var b=method.getCompound(key);
            if (!a.getAllKeys().equals(b.getAllKeys())) return false;
            for (var name:a.getAllKeys()) if (a.getInt(name)<=0 || b.getInt(name)<=0
                    || (long)a.getInt(name)*next.getInt("Amount")!=(long)b.getInt(name)*original.getInt("Amount")) return false;
        }
        return true;
    }

    static List<String> producing(CrewOrder w,String key,String output) {
        var p=resolve(w,key);
        var id=ResourceLocation.tryParse(output);
        if (p==null || id==null) return List.of();
        var item=new ItemStack(BuiltInRegistries.ITEM.get(id));
        if (!WitnessGT.plain(item)) return List.of();
        var candidates=ProcessPlanner.candidates(w.level,p.machine.getRecipeType(),item);
        return candidates.size()>256?List.of():candidates.stream().map(r->r.id.toString()).toList();
    }

    static CompoundTag variant(CrewOrder w,String key,String recipe,String output) {
        var p=resolve(w,key);
        if (p==null) return null;
        try {
            var live=WetDesignGT.byId(w.level,recipe);
            var sheet=WetDesignGT.describe(live);
            if (sheet.products().size()!=1 || !output.equals(id(sheet.products().get(0)))) return null;
            var feed=new CompoundTag();
            for (var raw:live.getInputContents(ItemRecipeCapability.CAP)) {
                if (raw.chance==0) continue;
                var part=WitnessGT.part(raw.content);
                if (part==null || feed.size()>=7) return null;
                var choices=part.ingredient().getItems();
                if (choices.length==0 || choices.length>16) return null;
                var role=WitnessGT.form(choices[0],part.count());
                if (role==null || feed.contains(id(choices[0]))) return null;
                for (var other:choices) if (!role.equals(WitnessGT.form(other,part.count()))) return null;
                feed.putInt(id(choices[0]),part.count());
            }
            int units=sheet.products().get(0).getCount();
            var op=new CompoundTag();
            op.put("Debit",feed);
            op.putString("Key",key);
            op.putString("Recipe",recipe);
            op.putString("Made",output);
            op.putInt("Amount",units);
            var cell=method(p,recipe,ObservedLine.debit(op),Map.of(output,units));
            if (cell==null) return null;
            op.put("Cell",cell);
            return op;
        } catch (IllegalArgumentException invalid) {return null;}
    }

    private static boolean matches(IndustryPort p,CompoundTag step,CompoundTag proof) {
        if (p==null || proof.isEmpty() || LessonRecipe.returnsStock(step) || step.getInt("Amount")<1) return false;
        return proof.equals(method(p,step.getString("Recipe"),ObservedLine.debit(step),
                Map.of(step.getString("Made"),step.getInt("Amount"))));
    }

    static boolean verify(CrewOrder w,CompoundTag step,CompoundTag proof,boolean planning) {
        return verify(w,step.getString("Key"),step,proof,planning);
    }

    static boolean verify(CrewOrder w,String key,CompoundTag step,CompoundTag proof,boolean planning) {
        return planning?unavailable(w,key,step,proof).isEmpty():matches(resolve(w,key),step,proof);
    }

    static String unavailable(CrewOrder w,String key,CompoundTag step,CompoundTag proof) {
        var p=resolve(w,key);
        if (p==null) return "请核对仓口、成型状态及授权";
        if (!matches(p,step,proof)) return "配方、用量、电压或电路已变";
        String recipe=step.getString("Recipe");
        String blocked=p.blocked();
        if (!blocked.isEmpty()) return blocked;
        if (!CycleReceipt.read(p).isEmpty() || FactoryFleet.claimed(w,p)) return "已有订单占用";
        long draw=WetDesignGT.byId(w.level,recipe).getInputEUt().getTotalEU();
        if (p.energy<draw) return "储能 "+p.energy+" EU，不足首刻 "+draw+" EU";
        for (var part:ObservedLine.debit(step).entrySet()) {
            var stack=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(part.getKey())),part.getValue());
            if (p.itemDock(stack)==null) return "输入口不接收 "+part.getKey()+" ×"+part.getValue();
        }
        return limit(p,proof).reason;
    }

    private record Limit(long batches,String reason) {}

    static long capacity(CrewOrder w,String key,CompoundTag proof) {
        var port=resolve(w,key);
        return port==null?0:limit(port,proof).batches;
    }

    private static Limit limit(IndustryPort port,CompoundTag proof) {
        long batches=Long.MAX_VALUE;
        for (boolean out:new boolean[]{false,true}) {
            var need=proof.getCompound(out?"Recovered":"Consumed");
            var available=tanks(port,!out);
            if (available==null) return new Limit(0,"无法核实流体仓");
            var used=new HashSet<Integer>();
            for (String medium:new TreeSet<>(need.getAllKeys())) {
                String label=proof.getCompound("Labels").getString(medium);
                int match=-1;
                for (int i=0;i<available.size();i++) {
                    var tank=available.get(i);
                    if (used.contains(i) || !(medium.equals(tank.medium) || out && tank.amount==0)) continue;
                    if (match>=0) return new Limit(0,label+" 对应多个仓口，无法唯一核对");
                    match=i;
                }
                if (match<0 || need.getInt(medium)<=0) return new Limit(0,out?"没有可回收 "+label+" 的空槽或同种介质槽":"缺少预装介质 "+label);
                used.add(match);
                var tank=available.get(match);
                int free=out?tank.capacity-tank.amount:tank.amount;
                if (free<need.getInt(medium))
                    return new Limit(0,label+(out?" 回收空间还差 ":" 预装介质还差 ")+(need.getInt(medium)-free)+" mB");
                batches=Math.min(batches,free/need.getInt(medium));
            }
        }
        return new Limit(batches,"");
    }

    static String describe(CompoundTag method,int batches) {
        var label=new StringBuilder();
        for (String field:List.of("Consumed","Recovered")) {
            var amounts=method.getCompound(field);
            for (String medium:new TreeSet<>(amounts.getAllKeys())) if (medium.startsWith("mB/"))
                label.append(field.equals("Consumed")?"，耗用介质 ":"，回收介质 ")
                        .append(method.getCompound("Labels").getString(medium)).append(" ×").append((long)amounts.getInt(medium)*batches).append(" mB");
        }
        return label.toString();
    }
}
