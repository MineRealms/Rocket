package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcRehearsal;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * A teacher can point out a different specification at another factory.
 * Keep the original receipts intact. Derive a conversion for each station
 * backwards from the sample, never an invented production or delivery.
 */
final class LessonVariant {
    static final String KEY="Variant";
    private static final List<String> GAUGES=List.of("single","double","quadruple","octal","hex");

    static ListTag methods(CompoundTag course) {
        return course.getList(course.contains(KEY)?KEY:"Operations",10);
    }

    private static ObservedLine.Form form(String id,int count) {
        var key=ResourceLocation.tryParse(id);
        return key==null?null:WitnessGT.form(new ItemStack(BuiltInRegistries.ITEM.get(key)),count);
    }

    // Identify GT's actual prefixes, independent of the installed mod's
    // material name, item aliases, and the loader's tag-prefix API package.
    private static int gauge(Object prefix) {
        for (int i=0;i<GAUGES.size();i++) {
            var known=form("gtceu:copper_"+GAUGES.get(i)+"_wire",1);
            if (known!=null && prefix==known.prefix()) return 1<<i;
        }
        return 0;
    }

    // Keep the same role across the whole graph, even when two arms share
    // a press. Two different materials cannot collapse into one by accident.
    private static final class Mapping {
        final Map<String,String> items=new HashMap<>();
        final Map<Object,Object> metals=new IdentityHashMap<>();

        Mapping(String target,String goal) {items.put(target,goal);}
        Mapping(Mapping source) {items.putAll(source.items);metals.putAll(source.metals);}

        int changes() {
            int changed=0;
            for (var metal:metals.entrySet()) if (metal.getKey()!=metal.getValue()) changed++;
            return changed;
        }

        boolean bind(String from,String to,ObservedLine.Form a,ObservedLine.Form b) {
            if (items.containsKey(from) && !to.equals(items.get(from))
                    || !items.containsKey(from) && items.containsValue(to)) return false;
            var previous=metals.get(a.material());
            if (previous==null?metals.containsValue(b.material()):previous!=b.material()) return false;
            items.put(from,to);
            metals.put(a.material(),b.material());
            return true;
        }

        boolean fit(CompoundTag old,CompoundTag next,boolean last) {
            String made=old.getString("Made"),output=next.getString("Made");
            if (!output.equals(items.get(made)) || LessonRecipe.returnsStock(next)
                    || !old.getString("Key").equals(next.getString("Key"))) return false;
            var debit=ObservedLine.debit(old);
            var feed=ObservedLine.debit(next);
            var original=form(made,old.getInt("Amount"));
            var product=form(output,next.getInt("Amount"));
            if (original==null || product==null || debit.isEmpty() || debit.size()!=feed.size()
                    || debit.size()>7 || !bind(made,output,original,product)) return false;
            int left=1,right=1;
            if (original.prefix()!=product.prefix()) {
                if (!last || debit.size()!=1 || (left=gauge(original.prefix()))==0
                        || (right=gauge(product.prefix()))==0) return false;
            }
            var before=new TreeMap<String,ObservedLine.Form>();
            var after=new TreeMap<String,ObservedLine.Form>();
            debit.forEach((id,n)->before.put(id,form(id,n)));
            feed.forEach((id,n)->after.put(id,form(id,n)));
            if (before.containsValue(null) || after.containsValue(null)) return false;
            boolean changed=false;
            // Keep fixed contributors first. For the remaining branches,
            // require a unique form and ratio per unit of finished material.
            for (boolean fixed:new boolean[]{true,false}) for (var id:new TreeSet<>(before.keySet())) {
                var a=before.get(id);
                String match=null;
                for (var entry:after.entrySet()) {
                    var b=entry.getValue();
                    if ((a.material()==b.material())!=fixed || a.prefix()!=b.prefix()
                            || (long)a.count()*product.count()*right!=(long)b.count()*original.count()*left) continue;
                    if (match!=null) return false;
                    match=entry.getKey();
                }
                if (match==null) {
                    if (fixed) continue;
                    return false;
                }
                var b=after.remove(match);
                if (debit.size()==1 && (a.material()!=original.material() || b.material()!=product.material())) return false;
                if (!bind(id,match,a,b)) return false;
                before.remove(id);
                changed|=!fixed;
            }
            return before.isEmpty() && after.isEmpty() && changed==(original.material()!=product.material());
        }
    }

    // A product can have several repeated receipts at the same station.
    // Different origins for one product cannot be guessed from a sample.
    private static List<CompoundTag> graph(CompoundTag course) {
        var trace=course.getList("Operations",10);
        if (trace.isEmpty() || trace.size()>NpcRehearsal.LIMIT) return List.of();
        var byOutput=new LinkedHashMap<String,CompoundTag>();
        for (var raw:trace) {
            var step=(CompoundTag)raw;
            if (LessonRecipe.returnsStock(step)) return List.of();
            var prior=byOutput.putIfAbsent(step.getString("Made"),step);
            if (prior!=null && !NpcRehearsal.sameBatch(prior,step)) return List.of();
        }
        var steps=new ArrayList<>(byOutput.values());
        if (!steps.get(steps.size()-1).getString("Made").equals(course.getString("Target"))) return List.of();
        var depths=new HashMap<String,Integer>();
        for (var step:steps) {
            int depth=1;
            for (var id:step.getCompound("Debit").getAllKeys()) if (byOutput.containsKey(id)) {
                if (!depths.containsKey(id)) return List.of();
                depth=Math.max(depth,depths.get(id)+1);
            }
            if (depth>FactoryFleet.DEPTH) return List.of();
            depths.put(step.getString("Made"),depth);
        }
        return steps;
    }

    // Resolve an entire route before selecting it. GT may offer both copper
    // and annealed copper for brass. Keep demonstrated materials wherever
    // possible, then ask for a demonstration if two complete routes still tie.
    private static final class Search {
        final CrewOrder work;
        final CompoundTag course;
        final List<CompoundTag> path;
        final ListTag steps=new ListTag();
        int budget=256,changes=Integer.MAX_VALUE;
        ListTag best=new ListTag();

        Search(CrewOrder work,CompoundTag course) {
            this.work=work;
            this.course=course;
            this.path=graph(course);
        }

        private CompoundTag dry(String key,String id,String output) {
            var live=WitnessGT.pattern(work.level,work.band,key,id);
            if (live==null) return null;
            var next=new CompoundTag();
            var feed=new CompoundTag();
            for (int j=0;j<live.inputs().size();j++) feed.putInt(live.itemIds().get(j),live.inputs().get(j).count());
            next.put("Debit",feed);
            next.putString("Key",key);
            next.putString("Recipe",id);
            next.putString("Made",output);
            next.putInt("Amount",live.product().count());
            return next;
        }

        void visit(int i,Mapping roles) {
            if (roles.changes()>changes || budget<0) return;
            if (i<0) {
                best=roles.changes()<changes?steps.copy():new ListTag();
                changes=roles.changes();
                return;
            }
            var original=path.get(i);
            String key=original.getString("Key");
            String output=roles.items.get(original.getString("Made"));
            if (output==null) return;
            boolean measured=LessonPorts.recorded(course,key);
            var ids=measured?LessonPorts.producing(work,key,output):WitnessGT.producing(work.level,work.band,key,output);
            for (String id:ids) {
                if (--budget<0) return;
                var next=measured?LessonPorts.variant(work,key,id,output):dry(key,id,output);
                if (next==null || !LessonPorts.sameMedia(course,original,next)) continue;
                var proposal=new Mapping(roles);
                if (!proposal.fit(original,next,i==path.size()-1)) continue;
                steps.add(0,next);
                visit(i-1,proposal);
                steps.remove(0);
            }
        }
    }

    static ListTag propose(CrewOrder w,CompoundTag course,String goal) {
        var search=new Search(w,course);
        search.visit(search.path.size()-1,new Mapping(course.getString("Target"),goal));
        return search.budget<0 || search.best.sizeInBytes()>49152?new ListTag():search.best;
    }

    static boolean valid(CompoundTag course) {
        var path=graph(course);
        var local=methods(course);
        if (!course.contains("Origin") || path.isEmpty() || path.size()!=local.size()) return false;
        var roles=new Mapping(course.getString("Target"),local.getCompound(local.size()-1).getString("Made"));
        for (int i=path.size()-1;i>=0;i--) {
            var next=local.getCompound(i);
            if (!roles.fit(path.get(i),next,i==path.size()-1) || !LessonPorts.sameMedia(course,path.get(i),next)
                    || next.getBoolean("Joined") || next.getBoolean("Linked")) return false;
        }
        return true;
    }

    static boolean changesGauge(CompoundTag course,String station) {
        if (!course.contains(KEY)) return false;
        var local=methods(course);
        if (local.isEmpty()) return false;
        var step=local.getCompound(local.size()-1);
        if (!station.equals(step.getString("Key"))) return false;
        var a=form(course.getString("Target"),1);
        var b=form(step.getString("Made"),1);
        return a!=null && b!=null && a.prefix()!=b.prefix() && gauge(a.prefix())>0 && gauge(b.prefix())>0;
    }
}
