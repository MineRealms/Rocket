package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.kind.GTRecipe;
import com.gregtechceu.gtceu.common.block.CableBlock;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.registries.BuiltInRegistries;
import static cn.minerealms.astracivilization.bandfolk.LineDesignGT.*;

/** A physical design search. The leaves are player-specified feedstocks, never free materials.
 * Walk backwards over loaded GT recipes, then propagate usable intermediate products forwards.
 * Keep several non-dominated options per product. No inventory or live entity is cached. */
final class ChainDesignGT {
    static final String USAGE="/ia crew 规划 <成品> <件/分钟> <原料1+原料2> [LV至ZPM] [机器上限] [配方EU/t上限]";
    private static final int MAX_NODES=96, MAX_QUOTES=384, MAX_STEPS=8, MAX_CHOICES=4;
    private static final List<Mill> TYPES;
    static {
        var types=new ArrayList<>(MILLS);
        types.addAll(List.of(new Mill("electric_furnace",GTRecipeTypes.FURNACE_RECIPES),
                new Mill("alloy_smelter",GTRecipeTypes.ALLOY_SMELTER_RECIPES),
                new Mill("mixer",GTRecipeTypes.MIXER_RECIPES),
                new Mill("forming_press",GTRecipeTypes.FORMING_PRESS_RECIPES),
                new Mill("packer",GTRecipeTypes.PACKER_RECIPES),
                new Mill("assembler",GTRecipeTypes.ASSEMBLER_RECIPES),
                new Mill("circuit_assembler",GTRecipeTypes.CIRCUIT_ASSEMBLER_RECIPES),
                new Mill("thermal_centrifuge",GTRecipeTypes.THERMAL_CENTRIFUGE_RECIPES)));
        TYPES=List.copyOf(types);
    }

    // One feeder per raw input. A made intermediate is pushed by its upstream machine.
    record Input(Node node,int amount) {
        double cycles() { return node.perMinute/amount; }
    }
    record Node(ItemStack item, Route recipe, Input main, Input extra, int size, int forks,
                long eut, double perMinute, String signature) {
        boolean raw() { return recipe==null; }
        boolean merge() { return extra!=null && !extra.node.raw(); }
        boolean uses(Item kind) {
            return item.is(kind) || !raw() && (main.node.uses(kind) || extra!=null && extra.node.uses(kind));
        }
        int lanes(int rate) { return (int)Math.ceil(rate/perMinute-1e-9); }
        void needs(long amount,Map<Item,Long> stock) {
            if (raw()) { stock.merge(item.getItem(),amount,Long::sum); return; }
            long batches=(amount+recipe.output()-1)/recipe.output();
            main.node.needs(batches*main.amount,stock);
            if (extra!=null) extra.node.needs(batches*extra.amount,stock);
        }
        void explain(ServerPlayer p) {
            if (raw()) return;
            main.node.explain(p);
            if (extra!=null) extra.node.explain(p);
            var text=Component.literal(recipe.machine()+"  ").append(main.node.item.getHoverName()).append(" ×"+main.amount);
            if (extra!=null) text.append(extra.node.raw()?" + 顶部 ":" + 支路 ")
                    .append(extra.node.item.getHoverName()).append(" ×"+extra.amount);
            p.sendSystemMessage(text.append(" → ").append(item.getHoverName()).append(" ×"+recipe.output()
                    +(recipe.circuit()>=0?"，电路 "+recipe.circuit():"")+"，"+recipe.ticks()+"t / "+recipe.eut()+" EU/t")
                    .withStyle(style->style.withHoverEvent(new net.minecraft.network.chat.HoverEvent(
                            net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT,Component.literal(recipe.recipe().toString())))));
        }
    }

    record Design(Node root,int rate,int lanes,long voltage,int amps,int loss,LinePlan plan,String problem,boolean limited) {
        void describe(ServerPlayer p) {
            root.explain(p);
            p.sendSystemMessage(Component.literal("每分钟 "+rate+" 件，"+lanes+" 路，共 "+((long)lanes*root.size)
                    +" 台，稳态上限 "+(long)Math.floor(lanes*root.perMinute+1e-9)+" 件/分钟"));
            if (plan==null) return;
            var needs=new LinkedHashMap<Item,Long>();
            root.needs(rate,needs);
            var list=Component.literal("生产 "+rate+" 件原料预算（整批取整）");
            needs.forEach((item,count)->list.append("  ").append(item.getDescription()).append(" ×"+count));
            p.sendSystemMessage(list);
            p.sendSystemMessage(Component.literal("满载 "+(lanes*root.eut)+" EU/t，不含线损。使用 "+voltage+"V 电源"
                    +"，电缆 "+amps+"A，每格损耗 "+loss+" EU，共 "+plan.cells().size()+" 格"));
            p.sendSystemMessage(Component.literal("每路首端漏斗进料，末端木桶收货。双原料按上方清单分口进料。请预留线损和冷启动时间。"));
            if (limited) p.sendSystemMessage(Component.literal("已达单次搜索上限，本次仅比较了部分方案"));
        }
    }

    private record Edge(ItemStack product,Spec spec) {}
    private record Wire(Block block,int amps,int loss) {}
    private final Set<Item> feed=new LinkedHashSet<>();
    private final Map<Item,List<Node>> known=new LinkedHashMap<>();
    private final List<Edge> edges=new ArrayList<>();
    private final int request;
    private HandEntity lead;
    private final Map<ResourceLocation,Double> experience=new HashMap<>();
    private int scanned;
    private boolean limited;
    private final long voltage;
    private final String tier;
    private final ServerLevel level;
    private ChainDesignGT(ServerLevel level,String tier,int request) {
        this.request=request;
        this.tier=tier;
        this.level=level;
        int idx=GTValues.LV;
        while (idx<=GTValues.ZPM && !tier.equalsIgnoreCase(GTValues.VN[idx])) idx++;
        if (idx>GTValues.ZPM) throw new IllegalArgumentException("电压支持 LV、MV、HV、EV、IV、LuV、ZPM");
        voltage=GTValues.V[idx];
    }

    static Design design(ServerLevel level,ItemStack held,String[] args) {
        return design(level,held,args,null);
    }

    static Design design(ServerLevel level,ItemStack held,String[] args,BandData.Band team) {
        if (args.length<4 || args.length>7) throw new IllegalArgumentException(USAGE);
        var target=product(args[1],held);
        int rate=number(args[2],1);
        var planner=new ChainDesignGT(level,args.length>=5?args[4].toLowerCase(Locale.ROOT):"lv",rate);
        if (team!=null && team.workOrder.hasUUID("First")
                && level.getEntity(team.workOrder.getUUID("First")) instanceof HandEntity lead
                && CrewOrders.eligible(lead,team)) planner.lead=lead;
        String[] names=args[3].split("\\+",-1);
        if (names.length>8) throw new IllegalArgumentException("每次最多指定八种备选原料");
        if (NeoCivilCompat.hasData(target)) throw new IllegalArgumentException("暂不规划含特殊数据的产品");
        for (String name:names) {
            var input=product(name,held);
            if (NeoCivilCompat.hasData(input) || input.is(target.getItem())) throw new IllegalArgumentException("请指定普通原料，不能把成品当作原料");
            planner.feed.add(input.getItem());
            planner.offer(new Node(input,null,null,null,0,0,0,150,id(input)));
        }
        int machines=args.length>=6?number(args[5],0):FactoryFleet.MACHINES;
        int power=args.length>=7?number(args[6],0):Integer.MAX_VALUE;
        return planner.solve(target,Math.min(FactoryFleet.MACHINES,machines),power);
    }

    private static String id(ItemStack item) { return BuiltInRegistries.ITEM.getKey(item.getItem()).toString(); }

    private void discover(ItemStack target) {
        var queue=new ArrayDeque<ItemStack>();
        var seen=new HashSet<Item>(feed);
        // Recycling maps contain hundreds of alternate dust sources. Prioritize
        // intermediates matching the requested stock before spending the search cap on scrap.
        var metals=new HashSet<String>();
        for (var item:feed) metals.add(material(item));
        metals.add(material(target.getItem()));
        seen.add(target.getItem());
        queue.add(target);
        // GT's furnace also takes actual vanilla smelting recipes registered in the GT proxy list.
        var smelting=new HashMap<Item,List<GTRecipe>>();
        for (var recipe:GTRecipeTypes.FURNACE_RECIPES.getProxyRecipes().getOrDefault(RecipeType.SMELTING,List.of())) {
            var out=recipe.value().getOutputContents(ItemRecipeCapability.CAP);
            if (out.size()!=1 || !(out.get(0).content instanceof Ingredient ing)) continue;
            var values=ing.getItems();
            if (values.length==1) smelting.computeIfAbsent(values[0].getItem(),k->new ArrayList<>()).add(recipe.value());
        }
        var types=TYPES.stream().filter(m->BuiltInRegistries.BLOCK.containsKey(
                ResourceLocation.parse("gtceu:"+tier+"_"+m.name()))).toList();
        while (!queue.isEmpty()) {
            var output=queue.removeFirst();
            for (var type:types) {
                var options=ProcessPlanner.candidates(level,type.type(),output);
                if (type.type()==GTRecipeTypes.FURNACE_RECIPES) {
                    options=new ArrayList<>(options);
                    options.addAll(smelting.getOrDefault(output.getItem(),List.of()));
                }
                // Some packs register hundreds of mutually interchangeable smelting
                // and recycling inputs. Never truncate by RecipeManager insertion order:
                // it varies across restarts and can drop the exact ore in the request.
                if (options.size()>32) options=prioritized(options,metals);
                int inspected=0;
                for (var r:options) {
                    if (++inspected>32) { limited=true; break; }
                    if (++scanned>MAX_QUOTES) { limited=true; return; }
                    var spec=inspect(type.name(),r,output,voltage,true);
                    if (spec==null) continue;
                    edges.add(new Edge(output,spec));
                    for (var choices:List.of(spec.primary(),spec.secondary())) for (var variant:choices) {
                        if (NeoCivilCompat.hasData(variant) || seen.contains(variant.getItem())) continue;
                        String material=material(variant.getItem());
                        boolean relevant=metals.contains(material);
                        boolean ingot=id(variant).endsWith("_ingot");
                        if (seen.size()>=(relevant?MAX_NODES:MAX_NODES-16)) { limited=true; continue; }
                        seen.add(variant.getItem());
                        if (relevant && ingot) queue.addFirst(variant.copyWithCount(1));
                        else queue.addLast(variant.copyWithCount(1));
                    }
                }
            }
        }
    }

    private List<GTRecipe> prioritized(List<GTRecipe> candidates,Set<String> metals) {
        var exact=new ArrayList<GTRecipe>();
        var related=new ArrayList<GTRecipe>();
        var other=new ArrayList<GTRecipe>();
        for (var recipe:candidates) {
            int rank=2;
            for (var part:recipe.getInputContents(ItemRecipeCapability.CAP)) {
                if (part.chance==0 || !(part.content instanceof Ingredient ingredient)) continue;
                for (var option:ingredient.getItems()) {
                    if (feed.contains(option.getItem())) { rank=0; break; }
                    if (id(option).endsWith("_ingot") && metals.contains(material(option.getItem()))) rank=1;
                }
                if (rank==0) break;
            }
            (rank==0?exact:rank==1?related:other).add(recipe);
        }
        var result=new ArrayList<GTRecipe>();
        for (var group:List.of(exact,related,other)) {
            group.sort(Comparator.comparing(r->r.id));
            result.addAll(group);
            if (result.size()>=32) break;
        }
        return result;
    }

    private static String material(Item input) {
        String path=BuiltInRegistries.ITEM.getKey(input).getPath();
        if (path.startsWith("raw_")) return path.substring(4);
        if (path.endsWith("_single_wire")) return path.substring(0,path.length()-12);
        int cut=path.lastIndexOf('_');
        return cut<0?path:path.substring(0,cut);
    }

    private boolean offer(Node item) {
        var options=known.computeIfAbsent(item.item.getItem(),key->new ArrayList<>());
        for (var other:options) if (other.signature.equals(item.signature) || dominates(other,item)) return false;
        options.removeIf(other->dominates(item,other));
        options.add(item);
        if (options.size()>MAX_CHOICES) {
            options.sort(preference());
            return options.remove(MAX_CHOICES)!=item;
        }
        return true;
    }

    // The observer's practical familiarity only breaks ties between workable designs.
    private double familiarity(Node n) {
        if (lead==null || n.raw()) return 0;
        return experience.computeIfAbsent(n.recipe.recipe(),k->FieldTeaching.adjustment(lead,k.toString()))
                +familiarity(n.main.node)+(n.extra==null?0:familiarity(n.extra.node));
    }

    private boolean dominates(Node a,Node b) {
        return a.perMinute>=b.perMinute && a.eut<=b.eut && a.size<=b.size && a.forks<=b.forks
                && (a.size<b.size || a.eut<b.eut || familiarity(a)<=familiarity(b));
    }

    private Comparator<Node> preference() {
        return Comparator.comparingLong((Node n)->(long)n.lanes(request)*n.size)
                .thenComparingLong(n->n.lanes(request)*n.eut)
                .thenComparingInt(Node::forks).thenComparingDouble(this::familiarity).thenComparing(Node::signature);
    }

    private List<Input> choices(List<ItemStack> items) {
        var found=new ArrayList<Input>();
        for (var input:items) {
            if (NeoCivilCompat.hasData(input)) continue;
            for (var n:known.getOrDefault(input.getItem(),List.of())) found.add(new Input(n,input.getCount()));
        }
        found.sort(Comparator.comparing(i->i.node,preference()));
        return found.subList(0,Math.min(MAX_CHOICES,found.size()));
    }

    private boolean connect(Edge edge,Input a,Input b) {
        if (b!=null && a.node.raw() && !b.node.raw()) return connect(edge,b,a);
        var target=edge.product.getItem();
        if (a.node.uses(target) || b!=null && (b.node.uses(target) || b.node.item.is(a.node.item.getItem()))) return false;
        int count=1+a.node.size+(b==null?0:b.node.size);
        int forks=a.node.forks+(b==null?0:b.node.forks+(b.node.raw()?0:1));
        if (count>MAX_STEPS || forks>1) return false;
        var r=edge.spec.route();
        // Output push is checked periodically by the machine. Budget at least one transfer interval.
        double cycles=Math.min(1200.0/Math.max(5,r.ticks()),a.cycles());
        if (b!=null) cycles=Math.min(cycles,b.cycles());
        var key=r.recipe()+"("+a.node.signature+(b==null?"":","+b.node.signature)+")";
        return offer(new Node(edge.product,r,a,b,count,forks,r.eut()+a.node.eut+(b==null?0:b.node.eut),
                cycles*r.output(),key));
    }

    private Design solve(ItemStack target,int limit,int power) {
        discover(target);
        for (int i=0;i<MAX_STEPS;i++) {
            boolean changed=false;
            for (var edge:edges) {
                if (feed.contains(edge.product.getItem())) continue;
                var first=choices(edge.spec.primary());
                if (first.isEmpty()) continue;
                var second=choices(edge.spec.secondary());
                for (var a:first) {
                    if (edge.spec.secondary().isEmpty()) changed|=connect(edge,a,null);
                    else for (var b:second) changed|=connect(edge,a,b);
                }
            }
            if (!changed) break;
        }
        var options=known.getOrDefault(target.getItem(),List.of());
        if (options.isEmpty()) {
            var missing=new LinkedHashSet<String>();
            for (var edge:edges) if (edge.product.is(target.getItem())) {
                for (var choices:List.of(edge.spec.primary(),edge.spec.secondary()))
                    if (!choices.isEmpty() && choices(choices).isEmpty() && missing.size()<4) missing.add(id(choices.get(0)));
            }
            com.mojang.logging.LogUtils.getLogger().debug("GT chain unsolved {} edges={} reached={}",id(target),edges.size(),known.keySet());
            throw new IllegalArgumentException((limited?"搜索达到上限。":"")+"未找到匹配原料的固定产出物品链。"
                    +(missing.isEmpty()?"检查电压、机器、流体、副产物和工序数":"可尝试补充中间料 "+String.join("、",missing)));
        }
        var failed=new ArrayList<String>();
        for (var root:options.stream().sorted(preference()).toList()) {
            int lanes=root.lanes(request);
            long total=(long)lanes*root.size;
            if (total>limit || lanes*root.eut>power || lanes>16) {
                failed.add("需 "+lanes+" 路、"+total+" 台、"+(lanes*root.eut)+" EU/t，超出预算或单厂上限");
                continue;
            }
            try {
                var wire=wire((int)total);
                if (wire.amps*voltage<root.eut*lanes) throw new IllegalArgumentException("干线额定容量不足");
                var name=target.getHoverName().getString();
                var plan=FactoryLayout.production(name.substring(0,Math.min(name.length(),40))+" ×"+lanes+" 路联产",
                        tier,root,lanes,wire.block);
                return new Design(root,request,lanes,voltage,wire.amps,wire.loss,plan,"",limited);
            } catch (IllegalArgumentException invalid) { failed.add(invalid.getMessage()); }
        }
        var best=options.stream().min(preference()).orElseThrow();
        return new Design(best,request,best.lanes(request),voltage,0,0,null,
                failed.get(0)+"。请降低目标或拆分工程",limited);
    }

    private Wire wire(int count) {
        int amps=count<=2?2:count<=8?8:16;
        Wire best=null;
        long bestVoltage=Long.MAX_VALUE;
        for (var cable:Wires.CABLES) {
            var rating=cable.createProperties(cable.defaultBlockState(),new ItemStack(cable));
            if (rating.getVoltage()<voltage || rating.getAmperage()<amps || rating.getVoltage()>bestVoltage) continue;
            if (rating.getVoltage()==bestVoltage && best!=null && rating.getAmperage()>=best.amps) continue;
            bestVoltage=rating.getVoltage();
            best=new Wire(cable,rating.getAmperage(),rating.getLossPerBlock());
        }
        if (best==null) throw new IllegalArgumentException("缺少适配的电缆");
        return best;
    }

    private static final class Wires {
        static final List<CableBlock> CABLES=BuiltInRegistries.BLOCK.stream()
                .filter(CableBlock.class::isInstance).map(CableBlock.class::cast)
                .filter(c->BuiltInRegistries.BLOCK.getKey(c).getPath().endsWith("_cable"))
                .sorted(Comparator.comparing(c->BuiltInRegistries.BLOCK.getKey(c))).toList();
    }
}
