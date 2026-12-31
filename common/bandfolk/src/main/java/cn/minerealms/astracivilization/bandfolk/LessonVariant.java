package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcRehearsal;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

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

    private static boolean fits(CompoundTag old,CompoundTag next,boolean last) {
        if (next==null || LessonRecipe.manual(next) || !old.getString("Key").equals(next.getString("Key"))) return false;
        var debit=ObservedLine.debit(old);
        var feed=ObservedLine.debit(next);
        if (debit.size()!=1 || feed.size()!=1) return false;
        var a=debit.entrySet().iterator().next();
        var b=feed.entrySet().iterator().next();
        var before=form(a.getKey(),a.getValue());
        var after=form(b.getKey(),b.getValue());
        var original=form(old.getString("Made"),old.getInt("Amount"));
        var product=form(next.getString("Made"),next.getInt("Amount"));
        if (before==null || after==null || original==null || product==null || before.prefix()!=after.prefix()
                || before.material()!=original.material() || after.material()!=product.material()) return false;
        int left=1,right=1;
        if (original.prefix()!=product.prefix()) {
            if (!last || (left=gauge(original.prefix()))==0 || (right=gauge(product.prefix()))==0) return false;
        }
        // One double wire replaces two singles. Compare metal per strand,
        // not pieces per cycle. The actual recipe still dictates the batch.
        return (long)before.count()*product.count()*right==(long)after.count()*original.count()*left;
    }

    private static List<CompoundTag> chain(CompoundTag course) {
        var path=new ArrayList<CompoundTag>();
        var stations=new HashSet<String>();
        var trace=course.getList("Operations",10);
        if (trace.size()>NpcRehearsal.LIMIT) return List.of();
        for (var raw:trace) {
            var step=(CompoundTag)raw;
            if (LessonRecipe.manual(step) || step.getCompound("Debit").size()!=1) return List.of();
            if (!path.isEmpty()) {
                var prior=path.get(path.size()-1);
                if (NpcRehearsal.sameBatch(prior,step)) continue;
                if (!step.getCompound("Debit").contains(prior.getString("Made"))) return List.of();
            }
            if (!stations.add(step.getString("Key")) || path.size()>=8) return List.of();
            path.add(step);
        }
        return path;
    }

    static ListTag propose(ServerLevel l,Band b,CompoundTag course,String goal) {
        var path=chain(course);
        var result=new ListTag();
        String output=goal;
        for (int i=path.size()-1;i>=0;i--) {
            var original=path.get(i);
            String key=original.getString("Key");
            CompoundTag candidate=null;
            for (String id:WitnessGT.producing(l,b,key,output)) {
                var live=WitnessGT.pattern(l,b,key,id);
                if (live==null || live.inputs().size()!=1) continue;
                var next=new CompoundTag();
                var feed=new CompoundTag();
                feed.putInt(live.itemIds().get(0),live.inputs().get(0).count());
                next.put("Debit",feed);
                next.putString("Key",key);
                next.putString("Recipe",id);
                next.putString("Made",output);
                next.putInt("Amount",live.product().count());
                if (!fits(original,next,i==path.size()-1)) continue;
                if (candidate!=null) return new ListTag();
                candidate=next;
            }
            if (candidate==null) return new ListTag();
            result.add(0,candidate);
            output=candidate.getCompound("Debit").getAllKeys().iterator().next();
        }
        return result;
    }

    static boolean valid(CompoundTag course) {
        var path=chain(course);
        var local=methods(course);
        if (!course.contains("Origin") || path.isEmpty() || path.size()!=local.size()) return false;
        for (int i=0;i<path.size();i++) {
            var next=local.getCompound(i);
            if (!fits(path.get(i),next,i==path.size()-1) || next.getBoolean("Joined") || next.getBoolean("Linked")
                    || i>0 && !next.getCompound("Debit").contains(local.getCompound(i-1).getString("Made"))) return false;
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
