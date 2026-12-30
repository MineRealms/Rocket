package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcErrand;
import cn.minerealms.astracivilization.storage.NpcPassage;
import net.minecraft.world.item.Items;
import java.util.*;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

/** Cost only. Inputs are net of protected quantities and existing claims.
 * Rows retain their original index across competing dry runs. A route is
 * never executed against this list, only against freshly checked ports. */
final class FactorySourcing {
    private final Map<String,Trip> travel=new HashMap<>();
    private final List<Offer> offers=new ArrayList<>();
    private final Mob worker;
    private final Function<String,BlockPos> locations;
    private record Trip(double approach,double risk) {}
    private record Offer(String source,ItemStack item,double cost,double risk) {}

    FactorySourcing(Mob worker,Function<String,BlockPos> locations) {
        this.worker=worker;
        this.locations=locations;
    }

    private Trip trip(String key) {
        var at=locations.apply(key);
        if (at==null || !worker.level().hasChunkAt(at)) return new Trip(96,80);
        var origin=worker.blockPosition();
        return new Trip(Math.sqrt(origin.distSqr(at))+NpcPassage.detour(worker,origin,at),
                Math.max(0,NpcErrand.cost(worker,at,NpcErrand.FETCH)));
    }

    private static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> HAZARDS=net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.ITEM,net.minecraft.resources.ResourceLocation.parse("bandfolk:settlement_hazards"));

    private static boolean dangerous(ItemStack item) {
        return item.is(Items.LAVA_BUCKET) || item.is(Items.TNT) || item.is(Items.TNT_MINECART)
                || item.is(Items.END_CRYSTAL) || item.is(Items.FIRE_CHARGE)
                || item.is(HAZARDS);
    }

    double cost(String key,ItemStack item,int free) {
        var t=travel.computeIfAbsent(key,this::trip);
        return t.approach*2+t.risk+40.0/Math.max(1,free)+(dangerous(item)?120:0);
    }

    void record(String key,ItemStack item,int free) {
        double price=cost(key,item,free);
        double risk=travel.get(key).risk+(dangerous(item)?120:0);
        offers.add(new Offer(key.startsWith("@")?"协作者":key,item,price,risk));
    }

    double risk(long[] use) {
        double sum=0;
        for (int i=0;i<use.length;i++) if (use[i]>0) sum+=offers.get(i).risk;
        return sum;
    }

    String materials(long[] use) {
        var seen=new StringJoiner("、");
        for (int i=0;i<use.length && seen.length()<128;i++) {
            if (use[i]==0) continue;
            var offer=offers.get(i);
            seen.add(offer.source+" "+offer.item.getHoverName().getString()+" ×"+use[i]);
        }
        return seen.toString();
    }

    // Test the two largest dependencies independently. A scarce but
    // irreplaceable catalyst must not hide a viable alternative to another
    // ingredient. Also check loss of the entire first depot when it supplied
    // several rows. Every probe uses the original order's search allowance.
    List<int[]> alternatives(long[] use,int[] available) {
        if (offers.size()<2) return List.of();
        int first=-1,next=-1;
        double high=-1,second=-1;
        for (int i=0;i<use.length;i++) {
            if (use[i]<=0 || available[i]<=0) continue;
            var row=offers.get(i);
            double price=row.cost+24.0*Math.min(1.0,(double)use[i]/available[i]);
            if (price>high) {
                next=first;
                second=high;
                first=i;
                high=price;
            } else if (price>second) {
                next=i;
                second=price;
            }
        }
        if (first<0) return List.of();
        var views=new ArrayList<int[]>(3);
        for (int index:new int[]{first,next}) {
            if (index<0) continue;
            int[] copy=available.clone();
            copy[index]=0;
            views.add(copy);
        }
        if (next>=0) {
            String source=offers.get(first).source;
            int affected=0;
            boolean other=false;
            for (int i=0;i<offers.size();i++) {
                if (!source.equals(offers.get(i).source)) other|=available[i]>0;
                else if (use[i]>0) affected++;
            }
            if (other && affected>1 && !source.equals("协作者")) {
                int[] copy=available.clone();
                for (int i=0;i<offers.size();i++) if (source.equals(offers.get(i).source)) copy[i]=0;
                views.add(copy);
            }
        }
        return views;
    }
}
